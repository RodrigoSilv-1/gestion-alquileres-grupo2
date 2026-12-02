package com.example.gestionalquileres.data.repository

import com.example.gestionalquileres.data.local.dao.ReciboDao
import com.example.gestionalquileres.data.local.entity.ReciboEntity
import com.example.gestionalquileres.data.network.NetworkMonitor
import com.example.gestionalquileres.data.remote.ActualizarEstadoRequest
import com.example.gestionalquileres.data.remote.ApiService
import com.example.gestionalquileres.data.remote.ReciboDto
import com.example.gestionalquileres.data.remote.safeApiCall
import com.example.gestionalquileres.data.sync.SyncManager
import com.example.gestionalquileres.domain.model.AppResult
import com.example.gestionalquileres.domain.model.CursorPagina
import com.example.gestionalquileres.domain.model.EstadoPago
import com.example.gestionalquileres.domain.model.FiltroRecibos
import com.example.gestionalquileres.domain.model.Pagina
import com.example.gestionalquileres.domain.model.Recibo
import com.example.gestionalquileres.domain.repository.ReciboRepository
import com.example.gestionalquileres.notificaciones.IdsNotificacion
import com.example.gestionalquileres.notificaciones.NotificacionHelper
import java.util.UUID
import javax.inject.Inject

class ReciboRepositoryImpl @Inject constructor(
    private val apiService: ApiService,
    private val reciboDao: ReciboDao,
    private val networkMonitor: NetworkMonitor,
    private val syncManager: SyncManager,
    private val notificacionHelper: NotificacionHelper
) : ReciboRepository {

    private data class CursorReciboId(val ultimoId: String) : CursorPagina // Cursor basado en el último ID para paginar de forma estable sin depender de índices cambiantes.

    override suspend fun generarYGuardarRecibo(reciboParcial: Recibo): AppResult<Recibo> {
        return safeApiCall { // Captura excepciones de red, BD o mapeo y las devuelve como AppResult.Error.
            val idGenerado = reciboParcial.idRecibo.ifBlank { UUID.randomUUID().toString() } // Genera un UUID local por adelantado para identificar el recibo incluso offline o antes de recibir ID del backend.
            val online = networkMonitor.isCurrentlyOnline() // Evalúa conectividad en el momento para decidir ruta online o encolado offline.

            val numeroGenerado = reciboParcial.numeroUnico.ifBlank {
                if (online) {
                    val recibosExistentes = runCatching { apiService.obtenerRecibos() }.getOrDefault(emptyList()) // Si falla consultar existentes en red, cae a lista vacía sin abortar la creación.
                    val maxNumero = recibosExistentes.mapNotNull { dto ->
                        dto.numeroUnico?.removePrefix("REC-")?.toIntOrNull() // Limpia el prefijo "REC-" y convierte el correlativo a entero ignorando formatos no numéricos.
                    }.maxOrNull() ?: 0
                    val siguiente = maxOf(recibosExistentes.size, maxNumero) + 1 // Toma el mayor entre cantidad de registros y máximo correlativo para reducir colisiones de numeración.
                    "REC-${siguiente.toString().padStart(5, '0')}" // Formatea el correlativo a 5 dígitos con ceros a la izquierda (ej. REC-00007).
                } else {
                    val locales = reciboDao.obtenerTodos()
                    val maxLocal = locales.mapNotNull { entity ->
                        entity.numeroUnico.removePrefix("REC-").toIntOrNull() // Calcula el correlativo usando la caché local de Room cuando no hay internet.
                    }.maxOrNull() ?: 0
                    val siguiente = maxOf(locales.size, maxLocal) + 1
                    "REC-${siguiente.toString().padStart(5, '0')}"
                }
            }

            if (online) {
                val dtoAEnviar = ReciboDto(
                    idRecibo = null, // Envía null para que el backend genere su ID definitivo al insertar.
                    nombreInquilino = reciboParcial.nombreInquilino,
                    dniInquilino = reciboParcial.dniInquilino,
                    direccionInmueble = reciboParcial.direccionInmueble,
                    distritoInmueble = reciboParcial.distritoInmueble,
                    nombreUnidad = reciboParcial.nombreUnidad,
                    numeroUnico = numeroGenerado,
                    idContrato = reciboParcial.idContrato.ifBlank { null }, // Convierte string vacío en null para evitar enviar llaves foráneas vacías al servidor.
                    fechaEmision = reciboParcial.fechaEmision,
                    rentaBase = reciboParcial.rentaBase,
                    montoIgv = reciboParcial.montoIgv,
                    agua = reciboParcial.agua,
                    luz = reciboParcial.luz,
                    mantenimiento = reciboParcial.mantenimiento,
                    montoTotal = reciboParcial.montoTotal,
                    estadoPago = reciboParcial.estadoPago
                )

                val dtoCreado = apiService.generarRecibo(dtoAEnviar).first() // Toma el primer elemento del arreglo/lista devuelto por la API.
                val dominioCreado = dtoCreado.aDomain().copy(
                    idRecibo = dtoCreado.idRecibo?.takeIf { it.isNotBlank() } ?: idGenerado, // Conserva el ID oficial del servidor si existe; si no, mantiene el UUID generado.
                    numeroUnico = dtoCreado.numeroUnico?.takeIf { it.isNotBlank() } ?: numeroGenerado // Respeta el número asignado por el servidor o el calculado localmente.
                )
                reciboDao.upsert(dominioCreado.toEntity(syncStatus = "SYNCED")) // Persiste en Room marcado como "SYNCED" porque ya quedó confirmado en el servidor.
                dominioCreado
            } else {
                val reciboOffline = reciboParcial.copy(
                    idRecibo = idGenerado,
                    numeroUnico = numeroGenerado
                )
                val entityOffline = reciboOffline.toEntity(syncStatus = "PENDING_CREATE") // Marca la entidad como pendiente de creación para diferenciarla de datos ya sincronizados.
                reciboDao.upsert(entityOffline) // Guarda el recibo en Room para que sea visible de inmediato en modo offline.
                syncManager.encolarOperacion( // Encola la operación CREATE en SyncManager para enviarla cuando se recupere la red.
                    entityType = "RECIBO",
                    operationType = "CREATE",
                    entityId = idGenerado,
                    payload = entityOffline
                )
                reciboOffline
            }
        }
    }

    override suspend fun obtenerTodosLosRecibos(): AppResult<List<Recibo>> {
        return safeApiCall {
            if (networkMonitor.isCurrentlyOnline()) {//comprueba si tiene conexion a internet
                runCatching { syncManager.sincronizarTodo() } // Intenta subir primero operaciones pendientes locales (CREATE/UPDATE) antes de traer datos frescos.
                val remotos = apiService.obtenerRecibos()
                // Recorre los DTOs remotos (con su índice idx) y los convierte a entidades de Room.
                val entidades = remotos.mapIndexedNotNull { idx, dto ->
                    // Usa idRecibo, si no numeroUnico, y si faltan ambos, un ID de respaldo con el índice.
                    val id = dto.idRecibo?.takeIf { it.isNotBlank() }
                        ?: dto.numeroUnico?.takeIf { it.isNotBlank() }
                        ?: "recibo_remoto_$idx"

                    // Pasa DTO -> dominio -> entidad Room y lo marca como sincronizado ("SYNCED").
                    dto.aDomain().copy(idRecibo = id).toEntity(syncStatus = "SYNCED")
                }
                reciboDao.upsertAll(entidades) // Inserta o actualiza en bloque los recibos remotos en la base local.
                val idsRemotos = entidades.map { it.idRecibo }
                if (idsRemotos.isNotEmpty()) {
                    reciboDao.eliminarObsoletosSincronizados(idsRemotos) // Elimina solo registros ya sincronizados que no están en el servidor, protegiendo pendientes locales.
                }
            }
            reciboDao.obtenerTodos().map { it.toDomain() } // Lee siempre desde Room como fuente única de verdad (estrategia offline-first).
        }
    }

    override suspend fun obtenerPagina(
        filtro: FiltroRecibos,
        limite: Int,
        despues: CursorPagina?
    ): AppResult<Pagina<Recibo>> {//va devolver una pagina con objetos recibos
        return safeApiCall {//se conecta con la api externa donde se guardan los datos capturando
            val todos = when (val res = obtenerTodosLosRecibos()) {// Dentro del 'when',se llama a 'obtenerTodosLosRecibos()' y se guarda en 'res'.
                is AppResult.Exito -> res.valor // Obtiene la lista base sincronizada/local
                is AppResult.Error -> throw res.excepcion // Relanza la excepción para que safeApiCall la encierre en AppResult.Error.
            }

            val numeroBuscado = filtro.numero?.trim()?.takeIf { it.isNotEmpty() }
            val filtrados = if (numeroBuscado != null) {
                todos.filter { recibo ->
                    recibo.numeroUnico.equals(numeroBuscado, ignoreCase = true) // Busca por número exacto ignorando mayúsculas/minúsculas y omitiendo otros filtros.
                }
            } else {
                todos.filter { recibo ->
                    val coincideContrato = filtro.idContrato.isNullOrBlank() ||
                            recibo.idContrato == filtro.idContrato

                    val coincideEstado = filtro.estado == null ||
                            recibo.estadoPago.equals(filtro.estado.valor, ignoreCase = true) ||
                            recibo.estadoPago.equals(filtro.estado.name, ignoreCase = true) // Acepta tanto el valor legible como el nombre del enum EstadoPago.

                    val fechaRecibo = recibo.fechaEmision.take(10) // Normaliza a YYYY-MM-DD para comparar fechas sin importar hora o zona horaria.
                    val desdeFiltro = filtro.desde?.trim()?.takeIf { it.isNotEmpty() }
                    val hastaFiltro = filtro.hasta?.trim()?.takeIf { it.isNotEmpty() }

                    val coincideDesde = desdeFiltro == null ||
                            (fechaRecibo.length == 10 && fechaRecibo >= desdeFiltro) // Comparación lexicográfica válida en formato ISO YYYY-MM-DD.

                    val coincideHasta = hastaFiltro == null ||
                            (fechaRecibo.length == 10 && fechaRecibo <= hastaFiltro)

                    coincideContrato && coincideEstado && coincideDesde && coincideHasta // Exige cumplir simultáneamente todos los filtros activos.
                }
            }

            val ordenados = filtrados.sortedByDescending { it.idRecibo } // Ordena de forma descendente para priorizar los registros más recientes/altos.
            val cursorId = (despues as? CursorReciboId)?.ultimoId // Extrae de forma segura el ID del cursor si se está pidiendo una página siguiente.
            val inicioIndex = if (cursorId != null) {
                val idx = ordenados.indexOfFirst { it.idRecibo == cursorId }
                if (idx >= 0) idx + 1 else 0 // Comienza justo después del último ID cargado; si ya no existe, reinicia desde el inicio.
            } else {
                0
            }

            val tamano = limite.coerceAtLeast(1) // Garantiza un tamaño de página mínimo de 1 elemento.
            val rebanada = if (inicioIndex < ordenados.size) {
                ordenados.drop(inicioIndex).take(tamano + 1) // Toma `tamano + 1` ítems: el elemento adicional indica si existe una siguiente página.
            } else {
                emptyList()
            }

            val hayMas = rebanada.size > tamano // Determina si hay más recibos después de la página actual.
            val itemsPagina = if (hayMas) rebanada.take(tamano) else rebanada // Recorta la lista al tamaño exacto de la página.
            val siguienteCursor = if (hayMas && itemsPagina.isNotEmpty()) {
                CursorReciboId(ultimoId = itemsPagina.last().idRecibo) // Genera el cursor con el último ID de esta página para la próxima consulta.
            } else {
                null // Indica que no hay más páginas disponibles.
            }

            Pagina(
                items = itemsPagina,
                siguiente = siguienteCursor
            )
        }
    }

    override suspend fun actualizarEstadoPago(
        idRecibo: String,
        nuevoEstado: String
    ): AppResult<Unit> {
        val esValido = nuevoEstado.equals(EstadoPago.PENDIENTE.valor, ignoreCase = true) ||
                nuevoEstado.equals(EstadoPago.PAGADO.valor, ignoreCase = true) ||
                nuevoEstado.equals("COBRADO", ignoreCase = true) // Valida estados permitidos incluyendo alias ("COBRADO").

        if (!esValido) {
            return AppResult.Error(IllegalArgumentException("El estado del recibo no es válido."))
        }

        if (idRecibo.isBlank()) {
            return AppResult.Error(Exception("El ID del recibo es obligatorio."))
        }

        return safeApiCall {
            if (networkMonitor.isCurrentlyOnline()) {
                apiService.actualizarEstadoPago(
                    idFiltro = "eq.$idRecibo", // Aplica el filtro de igualdad esperado por el endpoint REST.
                    body = ActualizarEstadoRequest(nuevoEstado)
                )
                val actual = reciboDao.obtenerPorId(idRecibo)
                if (actual != null) {
                    reciboDao.upsert(actual.copy(estadoPago = nuevoEstado, syncStatus = "SYNCED")) // Sincroniza el nuevo estado en Room como "SYNCED".
                }
            } else {
                val actual = reciboDao.obtenerPorId(idRecibo)
                    ?: throw IllegalStateException("No se encontró el recibo local para actualizar offline.") // Evita encolar un update huérfano si el registro no existe en Room.
                val actualizadoEntity = actual.copy(
                    estadoPago = nuevoEstado,
                    syncStatus = "PENDING_UPDATE" // Marca la actualización como pendiente para sincronizar cuando haya conexión.
                )
                reciboDao.upsert(actualizadoEntity)
                syncManager.encolarOperacion( // Encola la operación UPDATE en SyncManager para su envío posterior.
                    entityType = "RECIBO",
                    operationType = "UPDATE",
                    entityId = idRecibo,
                    payload = actualizadoEntity
                )
            }

            // Si el recibo quedó pagado, ya no hace falta su aviso en la barra de notificaciones.
            if (EstadoPago.desde(nuevoEstado) == EstadoPago.PAGADO) {
                notificacionHelper.cancelar(IdsNotificacion.deRecibo(idRecibo))
            }
        }
    }

    // Mapea el DTO de red al modelo de dominio normalizando campos anulables a valores por defecto seguros.
    private fun ReciboDto.aDomain(): Recibo {
        return Recibo(
            idRecibo = idRecibo ?: "",
            nombreInquilino = nombreInquilino,
            dniInquilino = dniInquilino,
            direccionInmueble = direccionInmueble,
            distritoInmueble = distritoInmueble,
            nombreUnidad = nombreUnidad,
            numeroUnico = numeroUnico ?: "",
            idContrato = idContrato ?: "",
            fechaEmision = fechaEmision,
            rentaBase = rentaBase,
            montoIgv = montoIgv,
            agua = agua,
            luz = luz,
            mantenimiento = mantenimiento,
            montoTotal = montoTotal,
            estadoPago = estadoPago
        )
    }

    // Convierte la entidad persistida en Room hacia el modelo de dominio usado por ViewModel y UI.
    private fun ReciboEntity.toDomain(): Recibo {
        return Recibo(
            idRecibo = idRecibo,
            nombreInquilino = nombreInquilino,
            dniInquilino = dniInquilino,
            direccionInmueble = direccionInmueble,
            distritoInmueble = distritoInmueble,
            nombreUnidad = nombreUnidad,
            numeroUnico = numeroUnico,
            idContrato = idContrato,
            fechaEmision = fechaEmision,
            rentaBase = rentaBase,
            montoIgv = montoIgv,
            agua = agua,
            luz = luz,
            mantenimiento = mantenimiento,
            montoTotal = montoTotal,
            estadoPago = estadoPago
        )
    }

    // Transforma el modelo de dominio a entidad de Room adjuntando el estado de sincronización ("SYNCED", "PENDING_CREATE", "PENDING_UPDATE").
    private fun Recibo.toEntity(syncStatus: String): ReciboEntity {
        return ReciboEntity(
            idRecibo = idRecibo,
            nombreInquilino = nombreInquilino,
            dniInquilino = dniInquilino,
            direccionInmueble = direccionInmueble,
            distritoInmueble = distritoInmueble,
            nombreUnidad = nombreUnidad,
            numeroUnico = numeroUnico,
            idContrato = idContrato,
            fechaEmision = fechaEmision,
            rentaBase = rentaBase,
            montoIgv = montoIgv,
            agua = agua,
            luz = luz,
            mantenimiento = mantenimiento,
            montoTotal = montoTotal,
            estadoPago = estadoPago,
            syncStatus = syncStatus
        )
    }
}