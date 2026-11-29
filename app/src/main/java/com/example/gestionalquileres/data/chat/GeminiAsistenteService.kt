package com.example.gestionalquileres.data.chat

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class GeminiAsistenteService(
    private val apiKey: String,
    private val modelo: String = "gemini-2.5-flash"
) {
    private val systemPrompt = """
        Eres el asistente virtual de una aplicación Android de gestión de alquileres.
        Responde en español de forma clara, breve y práctica.
        Ayuda con: registro, edición, baja y reactivación de inquilinos; escaneo de DNI con OCR;
        evaluación de solvencia (regla general: sueldo mensual al menos el doble de la renta);
        y gestión de alquileres o recibos. Si algo depende de datos no proporcionados, indícalo sin inventar.
    """.trimIndent()

    suspend fun generarRespuesta(mensajeUsuario: String): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Falta configurar la API key de Gemini."))
        }

        var connection: HttpURLConnection? = null
        try {
            val endpoint = URL(
                "https://generativelanguage.googleapis.com/v1beta/models/$modelo:generateContent?key=$apiKey"
            )
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            val payload = JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemPrompt))
                    )
                )
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", mensajeUsuario))
                            )
                    )
                )
            }

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val codigo = connection.responseCode
            val stream = if (codigo in 200..299) connection.inputStream else connection.errorStream
            val respuestaTexto = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }

            if (codigo !in 200..299) {
                return@withContext Result.failure(RuntimeException("Error HTTP $codigo: $respuestaTexto"))
            }

            val textoExtraido = extraerTextoGemini(respuestaTexto)
            if (textoExtraido.isNullOrBlank()) {
                Result.failure(RuntimeException("Gemini no devolvió contenido de texto."))
            } else {
                Result.success(textoExtraido.trim())
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    private fun extraerTextoGemini(jsonCrudo: String): String? {
        val raiz = JSONObject(jsonCrudo)
        val candidates = raiz.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        val content = candidates.getJSONObject(0).optJSONObject("content") ?: return null
        val parts = content.optJSONArray("parts") ?: return null
        if (parts.length() == 0) return null
        return parts.getJSONObject(0).optString("text", null)
    }
}