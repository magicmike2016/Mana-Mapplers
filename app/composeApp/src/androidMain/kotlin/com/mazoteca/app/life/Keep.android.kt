package com.mazoteca.app.life

import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.mazoteca.app.data.AndroidCtx

@Composable
actual fun KeepScreenOn() {
    DisposableEffect(Unit) {
        val w = AndroidCtx.activity?.window
        w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}
