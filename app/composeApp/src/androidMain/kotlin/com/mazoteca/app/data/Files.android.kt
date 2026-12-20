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
}

actual fun nowMs(): Long = System.currentTimeMillis()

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
