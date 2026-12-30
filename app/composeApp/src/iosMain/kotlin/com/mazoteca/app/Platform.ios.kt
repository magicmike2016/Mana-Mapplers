package com.mazoteca.app

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

@Composable actual fun PlatformBack(enabled: Boolean, onBack: () -> Unit) { /* en iPhone se regresa con el botón ← de cada pantalla */ }

@Composable actual fun OnResume(f: () -> Unit) = LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { f() }


@Composable actual fun OnLeave(pause: () -> Unit, stop: () -> Unit) { LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { pause() }; LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stop() } }
