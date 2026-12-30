package com.mazoteca.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Idioma principal del teléfono: "es", "en", "pt"… */
expect fun phoneLang(): String

/**
 * Idioma de la app. Los textos se escriben en español y [tr] busca su traducción en [EN]. Para otro idioma basta otra lista igual.
 * Es estado de Compose: al cambiarlo, las pantallas se vuelven a dibujar.
 */
object Lang {
    /** "": el del teléfono. */
    var pick by mutableStateOf(Files.read("idioma.txt").orEmpty().trim().takeIf { it == "es" || it == "en" } ?: ""); private set
    val code: String get() = pick.ifEmpty { if (phoneLang() == "es") "es" else "en" }
    val en get() = code == "en"
    fun choose(v: String) { pick = v; Files.write("idioma.txt", v) }
}

/** Texto en el idioma de la app. Las partes que cambian van como {0}, {1}… */
fun tr(es: String, vararg a: Any?): String {
    val t = if (Lang.en) EN[es] ?: es else es; if (a.isEmpty() || '{' !in t) return t
    val o = StringBuilder(t.length + 16 * a.size); var i = 0
    while (i < t.length) { val c = t[i]; if (c == '{' && i + 2 < t.length && t[i + 2] == '}' && t[i + 1] in '0'..'9') { val n = t[i + 1] - '0'; if (n < a.size) o.append(a[n]); i += 3 } else { o.append(c); i++ } }
    return o.toString()
}

/** Para las pruebas: si el texto tiene traducción. */
fun hasEnglish(es: String) = es in EN
