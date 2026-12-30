package com.mazoteca.app.scan

import androidx.compose.runtime.*
import com.mazoteca.app.data.*
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.*
import io.ktor.http.isSuccess
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable

/** Datos de una versión de la librería. [seen]: cuándo se revisó por última vez si había otra más nueva. */
@Serializable data class LibInfo(val format: Int = 0, val date: String = "", val size: Int = 0, val raw: Int = 0, val cards: Int = 0, val prints: Int = 0, val seen: Long = 0)

/** Descarga la librería, la guarda y cada semana revisa si hay una nueva. */
class LibraryStore(private val scope: CoroutineScope, private val http: HttpClient) {
    var lib by mutableStateOf<Library?>(null); private set
    var info by mutableStateOf(Files.read("libreria.json")?.let { runCatching { json.decodeFromString(LibInfo.serializer(), it) }.getOrNull() }); private set
    var busy by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    private var opening: Deferred<Unit>? = null

    /** La abre si ya está en el teléfono. Si no está o ya tiene una semana, la descarga aparte sin hacer esperar. */
    suspend fun ready() {
        if (lib == null) { val o = opening ?: scope.async { val i = info; if (i != null) { val l = withContext(Dispatchers.Default) { Files.readBytes("libreria.bin")?.let { Library.open(it, i.raw) } }; if (l == null) info = null else lib = l } }.also { opening = it }; o.await(); opening = null }
        check()
    }
    fun check(force: Boolean = false) {
        val i = info; if (busy || (!force && i != null && nowMs() - i.seen < WEEK)) return
        busy = true; failed = false
        scope.launch {
            try {
                val l = withContext(Dispatchers.Default) {
                    val r = http.get(URL + "manifest.json"); if (!r.status.isSuccess()) error("${r.status.value}")
                    val m = json.decodeFromString(LibInfo.serializer(), r.bodyAsText()).copy(seen = nowMs()); if (m.format != 1) return@withContext null // para una versión más nueva de la app
                    if (i != null && i.date == m.date && i.raw == m.raw) { save(m); return@withContext null }
                    val f = http.get(URL + "libreria.bin"); if (!f.status.isSuccess()) error("${f.status.value}")
                    val b = f.readRawBytes(); val l = Library.open(b, m.raw) ?: error("incompleta")
                    Files.writeBytes("libreria.bin", b); save(m); l
                }
                if (l != null) lib = l
            } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true } finally { busy = false }
        }
    }
    private fun save(m: LibInfo) { info = m; Files.write("libreria.json", json.encodeToString(LibInfo.serializer(), m)) }
    companion object { const val WEEK = 7 * 86_400_000L; const val URL = "https://raw.githubusercontent.com/magicmike2016/Mana-Mapplers/libreria/" }
}

/** Cartas y dibujos guardados en el teléfono. */
val AppState.library: LibraryStore get() = part("library") { LibraryStore(scope, http) }
