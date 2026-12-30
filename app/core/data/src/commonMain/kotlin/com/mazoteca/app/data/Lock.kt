package com.mazoteca.app.data

import androidx.compose.runtime.*

/** Pide la cara, la huella o el código del teléfono. Lo resuelve el sistema: la app nunca ve esos datos. */
expect object DeviceLock {
    /** El teléfono tiene alguna forma de bloqueo configurada. */
    fun available(): Boolean
    /** "Face ID", "huella"…, como se llama en este teléfono. */
    val kind: String
    suspend fun unlock(reason: String): Boolean
}

/** Bloqueo de la app. Se pide al abrir y al volver después de [AWAY]. */
class AppLock {
    var on by mutableStateOf(Files.read("candado.txt") == "1"); private set
    var locked by mutableStateOf(on); private set
    /** La app no está al frente: se tapa para que no se vea en la lista de apps recientes. */
    var covered by mutableStateOf(false); private set
    private var leftAt = 0L; private var asking = false

    fun away() { if (on) covered = true }
    fun stopped() { if (on && !asking && leftAt == 0L) leftAt = nowMs() }
    fun back() { covered = false; if (on && leftAt > 0 && nowMs() - leftAt > AWAY) locked = true; leftAt = 0 }
    suspend fun open() { if (asking || !locked) return; asking = true; try { if (!DeviceLock.available() || DeviceLock.unlock(tr("Abrir Mazoteca"))) locked = false } finally { asking = false; leftAt = 0 } }
    /** Para activarlo o quitarlo también hay que identificarse. */
    suspend fun switch(v: Boolean): Boolean { if (asking) return false; asking = true; try { if (!DeviceLock.unlock(if (v) tr("Activar el bloqueo") else tr("Quitar el bloqueo"))) return false; on = v; locked = false; covered = false; Files.write("candado.txt", if (v) "1" else "0"); return true } finally { asking = false; leftAt = 0 } }
    companion object { const val AWAY = 60_000L }
}
