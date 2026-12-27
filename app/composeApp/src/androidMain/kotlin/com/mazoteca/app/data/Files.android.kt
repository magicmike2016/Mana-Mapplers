package com.mazoteca.app.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

object AndroidCtx { lateinit var app: Context; var activity: android.app.Activity? = null }

actual object Files {
    actual fun read(name: String): String? = try { File(AndroidCtx.app.filesDir, name).takeIf { it.exists() }?.readText() } catch (e: Exception) { null }
    actual fun write(name: String, text: String) {
        val f = File(AndroidCtx.app.filesDir, name); val tmp = File(AndroidCtx.app.filesDir, "$name.tmp")
        tmp.writeText(text); if (!tmp.renameTo(f)) { f.writeText(text); tmp.delete() }
    }
    actual fun readBytes(name: String): ByteArray? = try { File(AndroidCtx.app.filesDir, name).takeIf { it.exists() }?.readBytes() } catch (e: Exception) { null }
    actual fun writeBytes(name: String, b: ByteArray) { val f = File(AndroidCtx.app.filesDir, name); val tmp = File(AndroidCtx.app.filesDir, "$name.tmp"); tmp.writeBytes(b); if (!tmp.renameTo(f)) { f.writeBytes(b); tmp.delete() } }
}

actual fun nowMs(): Long = System.currentTimeMillis()
actual fun zoneOffsetMs(at: Long): Long = java.util.TimeZone.getDefault().getOffset(at).toLong()

actual fun shareText(title: String, text: String) {
    val a = AndroidCtx.activity ?: return
    val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, title); putExtra(Intent.EXTRA_TEXT, text) }
    a.startActivity(Intent.createChooser(i, title))
}

actual fun shareFile(fileName: String, mime: String, text: String) {
    val a = AndroidCtx.activity ?: return
    val dir = File(a.cacheDir, "export").apply { mkdirs() }
    val f = File(dir, fileName); f.writeText(text)
    val uri = FileProvider.getUriForFile(a, a.packageName + ".files", f)
    val i = Intent(Intent.ACTION_SEND).apply { type = mime; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    a.startActivity(Intent.createChooser(i, fileName))
}

actual fun deflate(b: ByteArray): ByteArray { val d = java.util.zip.Deflater(9, true); d.setInput(b); d.finish(); val o = java.io.ByteArrayOutputStream(); val t = ByteArray(8192); while (!d.finished()) o.write(t, 0, d.deflate(t)); d.end(); return o.toByteArray() }
actual fun inflate(b: ByteArray, max: Int): ByteArray? = try {
    val i = java.util.zip.Inflater(true); i.setInput(b + 0); val o = java.io.ByteArrayOutputStream(); val t = ByteArray(8192)
    while (!i.finished() && o.size() <= max) { val n = i.inflate(t); if (n == 0 && (i.needsInput() || i.needsDictionary())) break; o.write(t, 0, n) }
    val ok = i.finished() && o.size() <= max; i.end(); if (ok) o.toByteArray() else null
} catch (e: Exception) { null }

/** MainActivity abre el selector de archivos y regresa aquí el texto. */
object PickBridge { var launch: (() -> Unit)? = null; var wait: ((String?) -> Unit)? = null }
actual fun pickTextFile(onText: (String?) -> Unit) { PickBridge.wait = onText; PickBridge.launch?.invoke() ?: onText(null) }
