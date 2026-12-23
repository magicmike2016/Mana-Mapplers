package com.mazoteca.app.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay

/** Cámara de mentira para las pruebas: "lee" lo que se ponga en [lines]. */
object FakeCamera { @Volatile var lines: List<OcrLine> = emptyList(); @Volatile var state = CamState.On }

@Composable
actual fun CameraReader(modifier: Modifier, torch: Boolean, onState: (CamState) -> Unit, onLines: (List<OcrLine>) -> Unit) {
    val cb by rememberUpdatedState(onLines)
    LaunchedEffect(Unit) { onState(FakeCamera.state); while (FakeCamera.state == CamState.On) { delay(80); cb(FakeCamera.lines) } }
    Box(modifier.background(Color(0xFF26343A)))
}

actual fun openAppSettings() {}
