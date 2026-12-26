package com.mazoteca.app.scan

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

enum class CamState { Asking, Denied, NoCamera, On }

/** Respiro entre lecturas. Cada una lee solo unas franjas, así que no hace falta más. */
const val READ_GAP_MS = 50L

/**
 * Vista de la cámara que va leyendo texto en el teléfono (ML Kit en Android, Vision en iPhone). La imagen no se guarda ni se envía.
 * [zones] dice qué franjas leer en cada cuadro. [read] corre fuera del hilo de la pantalla; [onReading] ya en él. Con [active] en falso solo se ve la imagen, sin leer.
 */
@Composable
expect fun CameraReader(modifier: Modifier, torch: Boolean, guide: Guide, active: Boolean, zones: () -> List<Zone>, onState: (CamState) -> Unit, read: (List<OcrLine>) -> Reading, onReading: (Reading) -> Unit)

/** Abre los ajustes de la app para dar permiso de cámara. */
expect fun openAppSettings()
