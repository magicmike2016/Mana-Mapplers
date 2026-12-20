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
}
actual fun nowMs(): Long = System.currentTimeMillis()
actual fun shareText(title: String, text: String) { println("COMPARTIR $title\n$text") }
actual fun shareFile(fileName: String, mime: String, text: String) { File(DesktopDir.dir, fileName).writeText(text) }
actual fun httpClient(): HttpClient = HttpClient(OkHttp)
