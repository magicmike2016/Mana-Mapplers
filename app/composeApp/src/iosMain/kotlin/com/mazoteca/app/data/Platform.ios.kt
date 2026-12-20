package com.mazoteca.app.data

import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCanonicalMapping

@Suppress("CAST_NEVER_SUCCEEDS")
actual fun normalizeNfd(s: String): String = (s as NSString).decomposedStringWithCanonicalMapping
