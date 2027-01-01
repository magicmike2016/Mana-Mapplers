package com.mazoteca.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** Versión de la app. Debe ser igual a versionName en composeApp/build.gradle.kts; una prueba lo revisa. */
const val APP_VERSION = "0.13.0"

/** "Android 15 · Google Pixel 8", sin nada que identifique a la persona. */
expect fun deviceInfo(): String
/** Llama a [save] si la app se va a cerrar por un error, y después deja que se cierre. */
expect fun onCrash(save: (Throwable) -> Unit)

/** Todo lo que lleva un reporte. No lleva cuenta, correo, nombre, colección ni decks. */
@Serializable data class CrashReport(val version: String, val device: String, val screen: String, val trace: String)

/**
 * Reportes de fallas. Si la app se cierra por un error, lo anota en el teléfono; al volver a abrirla pregunta si se puede enviar.
 * Sin permiso no sale nada del teléfono.
 */
object Crashes {
    enum class Choice { Ask, Always, Never }
    var choice by mutableStateOf(when (Files.read("reportes.txt")?.trim()) { "1" -> Choice.Always; "0" -> Choice.Never; else -> Choice.Ask }); private set
    var pending by mutableStateOf<CrashReport?>(null); private set
    /** Nombre de la pantalla abierta, para saber dónde falló. */
    var screen = ""

    fun choose(c: Choice) { choice = c; Files.write("reportes.txt", when (c) { Choice.Always -> "1"; Choice.Never -> "0"; Choice.Ask -> "" }); if (c == Choice.Never) drop() }
    fun drop() { pending = null; Files.write("falla.json", "") }

    /** Al abrir la app: carga la falla anterior, si hubo, y vigila las nuevas. */
    fun start() {
        pending = if (choice == Choice.Never) null else Files.read("falla.json")?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString(CrashReport.serializer(), it) }.getOrNull() }
        onCrash { t -> runCatching { if (choice != Choice.Never) Files.write("falla.json", json.encodeToString(CrashReport.serializer(), report(t))) } }
    }
    fun report(t: Throwable) = CrashReport(APP_VERSION, deviceInfo(), screen.take(40), clean(t.stackTraceToString()))

    /** El mensaje de un error puede traer lo que la persona escribió: se quitan textos entre comillas, enlaces, correos y rutas. */
    fun clean(t: String): String = t.replace(Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+"), "<correo>").replace(Regex("https?://\\S+"), "<enlace>").replace(Regex("\"[^\"\\n]*\"|“[^”\\n]*”|'[^'\\n]{2,}'"), "<texto>")
        .replace(Regex("(/(data|var|private|Users|home|storage))/\\S+"), "<ruta>").lines().filter { it.isNotBlank() }.take(45).joinToString("\n") { it.trim().take(220) }.take(5000)

    suspend fun send(http: HttpClient): Boolean {
        val r = pending ?: return false
        val ok = runCatching { http.post("https://piffxdjmhhhxnmwxdole.supabase.co/rest/v1/rpc/report_crash") { header("apikey", SUPABASE_KEY); contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("p_version", r.version); put("p_device", r.device); put("p_screen", r.screen); put("p_trace", r.trace) }.toString()) }.status }.getOrNull() ?: return false
        // si el servidor no lo acepta (por ejemplo, está lleno) no se insiste
        if (ok.isSuccess() || ok.value in 400..499) drop()
        return ok.isSuccess()
    }
}
