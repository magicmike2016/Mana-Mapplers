package com.mazoteca.app.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.File
import java.text.Normalizer

actual fun normalizeNfd(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)
object DesktopDir { var dir = File(System.getProperty("java.io.tmpdir"), "mazoteca-desktop").apply { mkdirs() } }
actual object Files {
    actual fun read(name: String): String? = File(DesktopDir.dir, name).takeIf { it.exists() }?.readText()
    actual fun write(name: String, text: String) { File(DesktopDir.dir, name).writeText(text) }
    actual fun readBytes(name: String): ByteArray? = File(DesktopDir.dir, name).takeIf { it.exists() }?.readBytes()
    actual fun writeBytes(name: String, b: ByteArray) { File(DesktopDir.dir, name).writeBytes(b) }
}
actual fun nowMs(): Long = System.currentTimeMillis()
actual fun zoneOffsetMs(at: Long): Long = java.util.TimeZone.getDefault().getOffset(at).toLong()
actual fun shareText(title: String, text: String) { println("COMPARTIR $title\n$text") }
actual fun shareFile(fileName: String, mime: String, text: String) { File(DesktopDir.dir, fileName).writeText(text) }
/** Las pruebas ponen aquí un Scryfall de mentira. */
object DesktopHttp { var client: HttpClient? = null }
actual fun httpClient(): HttpClient = DesktopHttp.client ?: HttpClient(OkHttp)

actual fun deflate(b: ByteArray): ByteArray { val d = java.util.zip.Deflater(9, true); d.setInput(b); d.finish(); val o = java.io.ByteArrayOutputStream(); val t = ByteArray(8192); while (!d.finished()) o.write(t, 0, d.deflate(t)); d.end(); return o.toByteArray() }
actual fun inflate(b: ByteArray, max: Int): ByteArray? = try {
    val i = java.util.zip.Inflater(true); i.setInput(b + 0); val o = java.io.ByteArrayOutputStream(); val t = ByteArray(8192)
    while (!i.finished() && o.size() <= max) { val n = i.inflate(t); if (n == 0 && (i.needsInput() || i.needsDictionary())) break; o.write(t, 0, n) }
    val ok = i.finished() && o.size() <= max; i.end(); if (ok) o.toByteArray() else null
} catch (e: Exception) { null }
/** Las pruebas ponen aquí el archivo "elegido". */
object DesktopPick { var text: String? = null }
actual fun pickTextFile(onText: (String?) -> Unit) = onText(DesktopPick.text)
