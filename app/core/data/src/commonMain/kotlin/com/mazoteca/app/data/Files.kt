package com.mazoteca.app.data

/** Archivos de la app en el teléfono (carpeta privada de la app). */
expect object Files {
    fun read(name: String): String?
    fun write(name: String, text: String)
    fun readBytes(name: String): ByteArray?
    fun writeBytes(name: String, b: ByteArray)
}

expect fun nowMs(): Long
/** Diferencia de la hora local con la universal en ese momento. */
expect fun zoneOffsetMs(at: Long): Long

/** Compartir texto con el menú del sistema (WhatsApp, correo, etc.). */
expect fun shareText(title: String, text: String)

/** Guardar un archivo (CSV o TXT) con el menú del sistema. */
expect fun shareFile(fileName: String, mime: String, text: String)

/** Abre el selector de archivos del teléfono y regresa el texto, o null si se canceló. */
expect fun pickTextFile(onText: (String?) -> Unit)
