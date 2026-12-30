package com.mazoteca.app.scan

import android.content.Context
import android.os.Build
import android.os.PowerManager
import com.mazoteca.app.data.AndroidCtx

actual fun heat(): Int { if (Build.VERSION.SDK_INT < 29) return 0
    val s = (AndroidCtx.app.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.currentThermalStatus ?: return 0
    return when { s >= PowerManager.THERMAL_STATUS_SEVERE -> 2; s >= PowerManager.THERMAL_STATUS_MODERATE -> 1; else -> 0 } }
