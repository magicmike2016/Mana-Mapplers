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
actual fun CameraReader(modifier: Modifier, torch: Boolean, guide: Guide, active: Boolean, zones: () -> List<Zone>, onState: (CamState) -> Unit, read: (List<OcrLine>) -> Reading, onReading: (Reading) -> Unit) {
    val cb by rememberUpdatedState(onReading); val rd by rememberUpdatedState(read); val on by rememberUpdatedState(active); val plan by rememberUpdatedState(zones)
    LaunchedEffect(Unit) { onState(FakeCamera.state); while (FakeCamera.state == CamState.On) { delay(READ_GAP_MS); if (on) { val zs = plan(); cb(rd(FakeCamera.lines.filter { l -> zs.any { l.y + l.h / 2 in it.t..it.b } })) } } }
    Box(modifier.background(Color(0xFF26343A)))
}

actual fun openAppSettings() {}
