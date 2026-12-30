package com.mazoteca.app.ui

import com.mazoteca.app.mapLang
import java.util.Locale

actual fun deviceLang(): String = Locale.getDefault().let { mapLang(it.language, it.toLanguageTag()) }
