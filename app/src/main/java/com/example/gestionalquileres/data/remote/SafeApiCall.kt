package com.example.gestionalquileres.data.remote

import com.example.gestionalquileres.domain.model.AppResult
import retrofit2.HttpException
import java.io.IOException

inline fun <T> safeApiCall(
    // 'apiCall: () -> T' es la función o bloque de código (ej. llamada a Retrofit) que se va a ejecutar y devolverá un valor de tipo T.
    apiCall: () -> T
    // Devuelve un 'AppResult<T>', que representará el éxito o el fallo de forma controlada.
): AppResult<T> {
    return try {
        // Ejecuta 'apiCall()'. Si todo sale bien sin lanzar excepciones, envuelve el resultado en 'AppResult.Exito'.
        AppResult.Exito(apiCall())
    } catch (e: HttpException) {
        // Se ejecuta si el servidor respondió con un código de error HTTP (por ejemplo, 400, 401, 404 o 500).
        // Intenta leer el cuerpo del error enviado por el servidor (si existe).
        val cuerpoError = e.response()?.errorBody()?.string()
        // Registra el código HTTP y el cuerpo del error en el Logcat de Android para depuración.
        android.util.Log.e("API_ERROR", "HTTP ${e.code()}: $cuerpoError", e)
        // Construye un mensaje descriptivo incluyendo el código de estado HTTP y el detalle del servidor.
        val mensaje = "Error del servidor (${e.code()}): $cuerpoError"
        // Devuelve 'AppResult.Error' con una excepción que conserva el mensaje armado y la excepción original ('e').
        AppResult.Error(Exception(mensaje, e))
    } catch (e: IOException) {
        // Se ejecuta ante problemas de entrada/salida o red (sin internet, conexión caída, tiempo de espera agotado).
        // Registra el error de red en Logcat.
        android.util.Log.e("API_ERROR", "Error de red: ${e.message}", e)
        // Devuelve 'AppResult.Error' con un mensaje amigable indicando que revise su conexión a internet.
        AppResult.Error(Exception("Error de red. Verifica tu conexión a internet.", e))
    } catch (e: Exception) {
        // Captura cualquier otra excepción no contemplada arriba (por ejemplo, error al parsear JSON o fallo interno).
        // Registra el error inesperado en Logcat.
        android.util.Log.e("API_ERROR", "Error inesperado: ${e.message}", e)
        // Devuelve 'AppResult.Error' encapsulando la excepción original.
        AppResult.Error(e)
    }
}