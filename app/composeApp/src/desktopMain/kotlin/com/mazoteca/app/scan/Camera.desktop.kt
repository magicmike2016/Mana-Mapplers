package com.mazoteca.app.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay

/** Cámara de mentira para las pruebas: "lee" lo que se ponga en [lines], con posiciones de 0 a 1 dentro de la carta. */
object FakeCamera { @Volatile var lines: List<OcrLine> = emptyList(); @Volatile var quad: Quad? = null; @Volatile var state = CamState.On }

@Composable
actual fun CameraReader(modifier: Modifier, torch: Boolean, active: Boolean, eye: Eye, onState: (CamState) -> Unit, onQuad: (Quad?) -> Unit, onReading: (Reading) -> Unit) {
    val cb by rememberUpdatedState(onReading); val on by rememberUpdatedState(active); val see by rememberUpdatedState(eye); val out by rememberUpdatedState(onQuad)
    LaunchedEffect(Unit) { onState(FakeCamera.state); while (FakeCamera.state == CamState.On) { delay(80); if (on) { val l = FakeCamera.lines; out(FakeCamera.quad.takeIf { l.isNotEmpty() }); val zs = see.zones(l.isNotEmpty()); cb(see.read(l.filter { i -> zs.any { i.y + i.h / 2 in it.t..it.b } }, l.isNotEmpty())) } } }
    Box(modifier.background(Color(0xFF26343A)))
}

actual fun openAppSettings() {}
