package com.mazoteca.app

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import com.mazoteca.app.data.httpClient

@Composable actual fun PlatformBack(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)

fun mapLang(l: String, tag: String): String = when {
    l == "zh" -> if (Regex("TW|HK|Hant", RegexOption.IGNORE_CASE).containsMatchIn(tag)) "zht" else "zhs"
    l in setOf("en", "es", "ja", "fr", "de", "it", "pt", "ko", "ru") -> l
    else -> "es"
}
