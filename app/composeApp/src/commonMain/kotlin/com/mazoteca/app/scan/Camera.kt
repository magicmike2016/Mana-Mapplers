package com.mazoteca.app.scan

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

enum class CamState { Asking, Denied, NoCamera, On }

/** Pausa mínima entre lecturas. Leer cada cuadro satura el teléfono y traba la imagen. */
const val READ_GAP_MS = 180L

/**
 * Vista de la cámara que va leyendo texto en el teléfono (ML Kit en Android, Vision en iPhone). La imagen no se guarda ni se envía.
 * [read] corre fuera del hilo de la pantalla; [onReading] ya en él. Con [active] en falso solo se ve la imagen, sin leer.
 */
@Composable
expect fun CameraReader(modifier: Modifier, torch: Boolean, guide: Guide, active: Boolean, onState: (CamState) -> Unit, read: (List<OcrLine>) -> Reading, onReading: (Reading) -> Unit)

/** Abre los ajustes de la app para dar permiso de cámara. */
expect fun openAppSettings()
