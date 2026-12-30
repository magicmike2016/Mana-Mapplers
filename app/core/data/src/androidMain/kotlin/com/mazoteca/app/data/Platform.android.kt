package com.mazoteca.app.data

import java.text.Normalizer

actual fun normalizeNfd(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)
