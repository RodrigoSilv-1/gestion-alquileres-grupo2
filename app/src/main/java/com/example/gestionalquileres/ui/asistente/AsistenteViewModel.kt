package com.example.gestionalquileres.ui.asistente

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gestionalquileres.data.chat.GeminiAsistenteService
import com.example.gestionalquileres.domain.model.AsistenteLocalEngine
import com.example.gestionalquileres.domain.model.MensajeAsistente
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AsistenteUiState(
    val mensajes: List<MensajeAsistente> = listOf(
        MensajeAsistente(
            id = 1L,
            texto = "¡Hola! Soy tu asistente con IA para gestión de alquileres. Escríbeme una consulta o elige una sugerencia.",
            esUsuario = false
        )
    ),
    val entrada: String = "",
    val cargando: Boolean = false,
    val sugerencias: List<String> = AsistenteLocalEngine.preguntasSugeridas
)

class AsistenteViewModel(
    private val geminiService: GeminiAsistenteService = GeminiAsistenteService(apiKey = "")
) : ViewModel() {

    private val _uiState = MutableStateFlow(AsistenteUiState())
    val uiState: StateFlow<AsistenteUiState> = _uiState.asStateFlow()

    private var siguienteId = 2L

    fun actualizarEntrada(texto: String) {
        _uiState.update { it.copy(entrada = texto) }
    }

    fun enviarMensaje(textoPersonalizado: String? = null) {
        val textoAEnviar = (textoPersonalizado ?: _uiState.value.entrada).trim()
        if (textoAEnviar.isEmpty() || _uiState.value.cargando) return

        val idUsuario = siguienteId++
        _uiState.update { estado ->
            estado.copy(
                mensajes = estado.mensajes + MensajeAsistente(
                    id = idUsuario,
                    texto = textoAEnviar,
                    esUsuario = true
                ),
                entrada = if (textoPersonalizado == null) "" else estado.entrada,
                cargando = true
            )
        }

        viewModelScope.launch {
            val respuesta = geminiService.generarRespuesta(textoAEnviar)
                .getOrElse { AsistenteLocalEngine.responder(textoAEnviar) }

            val idBot = siguienteId++
            _uiState.update { estado ->
                estado.copy(
                    mensajes = estado.mensajes + MensajeAsistente(
                        id = idBot,
                        texto = respuesta,
                        esUsuario = false
                    ),
                    cargando = false
                )
            }
        }
    }
}