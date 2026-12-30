package com.mazoteca.app.ui

import platform.Foundation.NSLocale
import platform.Foundation.preferredLanguages

actual fun deviceLang(): String {
    val tag = (NSLocale.preferredLanguages.firstOrNull() as? String) ?: "es"
    val l = tag.substringBefore('-').lowercase()
    return when {
        l == "zh" -> if (tag.contains("Hant") || tag.contains("TW") || tag.contains("HK")) "zht" else "zhs"
        l in setOf("en", "es", "ja", "fr", "de", "it", "pt", "ko", "ru") -> l
        else -> "es"
    }
}
