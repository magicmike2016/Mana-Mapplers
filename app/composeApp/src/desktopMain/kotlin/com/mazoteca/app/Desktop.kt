package com.mazoteca.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect

/** En las pruebas hace de botón atrás de Android: responde el último que se registró. */
object DesktopBack { val all = mutableListOf<() -> Unit>(); fun press(): Boolean = all.lastOrNull()?.let { it(); true } ?: false }
@Composable actual fun PlatformBack(enabled: Boolean, onBack: () -> Unit) {
    val f by androidx.compose.runtime.rememberUpdatedState(onBack)
    if (enabled) androidx.compose.runtime.DisposableEffect(Unit) { val h = { f() }; DesktopBack.all += h; onDispose { DesktopBack.all -= h } }
}

@Composable actual fun OnResume(f: () -> Unit) = LaunchedEffect(Unit) { f() }
