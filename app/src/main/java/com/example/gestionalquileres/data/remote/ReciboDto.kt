package com.example.gestionalquileres.data.remote

/*
 * De qué va este archivo:
 * Define el DTO (Data Transfer Object) de recibo para serializar y deserializar el JSON
 * que viaja entre la app y la tabla "recibos" en Supabase a través de Retrofit/Gson.
 *
 * Cómo se relaciona con otros archivos:
 * - ApiService: usa `ReciboDto` como cuerpo en `@POST("recibos")` y como respuesta en `@GET`/`@POST`.
 * - ReciboRepositoryImpl: convierte `ReciboDto` al modelo de dominio `Recibo` mediante `aDomain()`,
 *   y construye `ReciboDto` a partir de `Recibo` antes de enviarlo al servidor.
 * - ReciboEntity y Recibo: el DTO es exclusivo de red; la BD local usa `ReciboEntity` y la UI/ViewModel usan `Recibo`.
 */

import com.google.gson.annotations.SerializedName

data class ReciboDto(
    @SerializedName("id") val idRecibo: String? = null, // Mapea la clave primaria "id" del JSON de Supabase a `idRecibo`; es nullable porque al crear un recibo nuevo aún no existe.
    @SerializedName("nombreInquilino") val nombreInquilino: String = "",
    @SerializedName("dniInquilino") val dniInquilino: String = "",
    @SerializedName("direccionInmueble") val direccionInmueble: String = "",
    @SerializedName("distritoInmueble") val distritoInmueble: String = "",
    @SerializedName("nombreUnidad") val nombreUnidad: String = "",
    @SerializedName("numeroUnico") val numeroUnico: String? = null, // Nullable por si el backend asigna o devuelve vacío el correlativo al crear.
    @SerializedName("idContrato") val idContrato: String? = null, // Nullable para permitir enviar null cuando no hay contrato asociado o el campo está vacío.
    @SerializedName("fechaEmision") val fechaEmision: String = "",
    @SerializedName("rentaBase") val rentaBase: Double = 0.0,
    @SerializedName("montoIgv") val montoIgv: Double = 0.0,
    @SerializedName("agua") val agua: Double = 0.0,
    @SerializedName("luz") val luz: Double = 0.0,
    @SerializedName("mantenimiento") val mantenimiento: Double = 0.0,
    @SerializedName("montoTotal") val montoTotal: Double = 0.0,
    @SerializedName("estadoPago") val estadoPago: String = "Pendiente" // Valor por defecto inicial del recibo cuando no viene especificado en el JSON.
)