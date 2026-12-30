package com.mazoteca.app.data

/** Para pruebas: responde lo que diga [ok]. */
actual object DeviceLock { var ok = true; var asked = 0; actual fun available() = true; actual val kind = "huella"; actual suspend fun unlock(reason: String): Boolean { asked++; return ok } }
