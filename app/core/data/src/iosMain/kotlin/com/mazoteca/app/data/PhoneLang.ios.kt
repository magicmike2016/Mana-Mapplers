package com.mazoteca.app.data

import platform.Foundation.NSLocale
import platform.Foundation.preferredLanguages

actual fun phoneLang(): String = (NSLocale.preferredLanguages.firstOrNull() as? String)?.substringBefore('-')?.lowercase() ?: "en"
