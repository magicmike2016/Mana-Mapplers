package com.mazoteca.app.data

/** Las pruebas lanzan la falla a mano. */
object DesktopCrash { var save: (Throwable) -> Unit = {} }
actual fun deviceInfo(): String = "Pruebas"
actual fun onCrash(save: (Throwable) -> Unit) { DesktopCrash.save = save }
