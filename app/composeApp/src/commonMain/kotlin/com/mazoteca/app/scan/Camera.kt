package com.mazoteca.app.scan

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

enum class CamState { Asking, Denied, NoCamera, On }

/** Vista de la cámara que va leyendo texto en el teléfono (ML Kit en Android, Vision en iPhone). La imagen no se guarda ni se envía. */
@Composable
expect fun CameraReader(modifier: Modifier, torch: Boolean, onState: (CamState) -> Unit, onLines: (List<OcrLine>) -> Unit)

/** Abre los ajustes de la app para dar permiso de cámara. */
expect fun openAppSettings()
