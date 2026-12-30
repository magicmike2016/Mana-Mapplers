package com.mazoteca.app.data

/** Las pruebas corren en español salvo que digan otra cosa. */
object DesktopLang { var code = "es" }
actual fun phoneLang(): String = DesktopLang.code
