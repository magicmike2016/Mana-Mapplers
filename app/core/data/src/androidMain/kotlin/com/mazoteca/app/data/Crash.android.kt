package com.mazoteca.app.data

import android.os.Build

actual fun deviceInfo(): String = "Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}"
actual fun onCrash(save: (Throwable) -> Unit) { val old = Thread.getDefaultUncaughtExceptionHandler(); Thread.setDefaultUncaughtExceptionHandler { t, e -> save(e); old?.uncaughtException(t, e) } }
