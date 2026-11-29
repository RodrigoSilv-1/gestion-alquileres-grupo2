package com.example.gestionalquileres.domain.model

import java.text.Normalizer

object AsistenteLocalEngine {

    val preguntasSugeridas = listOf(
        "¿Cómo se evalúa la solvencia?",
        "¿Cómo funciona el escaneo de DNI?",
        "¿Qué pasa si un DNI estaba dado de baja?",
        "¿Cómo dar de baja a un inquilino?"
    )

    fun responder(consulta: String): String {
        val limpia = normalizar(consulta)
        if (limpia.isBlank()) {
            return "Escribe una consulta o toca una de las preguntas sugeridas para ayudarte con la gestión de alquileres."
        }

        return when {
            contieneAlguna(limpia, "solvencia", "sueldo", "renta", "doble", "alcanza", "ingresos") ->
                "Para evaluar la solvencia, el sueldo mensual del inquilino debe ser al menos el doble de la renta acordada. Puedes revisar el sueldo registrado en el formulario antes de confirmar el contrato."

            contieneAlguna(limpia, "dni", "camara", "ocr", "escanear", "foto", "edad", "sexo") ->
                "En el formulario de nuevo inquilino, usa 'Escanear DNI con cámara' para capturar el documento. La app extrae el número de DNI, nombres y apellidos, sexo y calcula la edad automáticamente; siempre puedes revisar y editar cualquier campo antes de guardar."

            contieneAlguna(limpia, "baja", "historial", "reactivar", "inactivo", "antiguo") ->
                "Si ingresas o escaneas el DNI de un inquilino que ya fue dado de baja antes, el sistema te mostrará una alerta para reactivar su expediente y actualizar sus datos en lugar de duplicar el registro."

            contieneAlguna(limpia, "dar de baja", "eliminar", "retirar", "sacar") ->
                "Desde el listado de inquilinos puedes seleccionar la opción de dar de baja y confirmar en el cuadro de diálogo. El expediente queda en el historial como inactivo."

            contieneAlguna(limpia, "recibo", "pdf", "pago", "cobro", "alquiler") ->
                "Los recibos y movimientos se gestionan desde el módulo correspondiente de la app; asegúrate de tener los datos del inquilino y el monto de renta actualizados."

            contieneAlguna(limpia, "ayuda", "hola", "que haces", "funciones", "menu") ->
                "Soy tu asistente local de gestión de alquileres. Puedo orientarte sobre:\n" +
                        "• Evaluación de solvencia\n" +
                        "• Escaneo de DNI con cámara (OCR)\n" +
                        "• Reactivación o baja de inquilinos\n" +
                        "• Flujo general de registro"

            else ->
                "No encontré una regla exacta para \"$consulta\". Prueba con palabras como 'solvencia', 'DNI', 'reactivar', 'baja' o usa una de las sugerencias rápidas."
        }
    }

    private fun contieneAlguna(texto: String, vararg claves: String): Boolean =
        claves.any { clave -> texto.contains(clave) }

    private fun normalizar(texto: String): String {
        val sinTildes = Normalizer.normalize(texto.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return sinTildes.replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}