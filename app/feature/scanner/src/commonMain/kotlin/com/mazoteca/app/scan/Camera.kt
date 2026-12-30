package com.mazoteca.app.scan

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

enum class CamState { Asking, Denied, NoCamera, On }

/**
 * Cámara abierta que sigue el contorno de la carta y lee su texto en el teléfono (ML Kit en Android, Vision en iPhone). La imagen no se guarda ni se envía.
 * [eye] corre en el hilo de la cámara; [onQuad] y [onReading], en el de la pantalla. Con [active] en falso solo se ve la imagen.
 */
@Composable
expect fun CameraReader(modifier: Modifier, torch: Boolean, active: Boolean, eye: Eye, onState: (CamState) -> Unit, onQuad: (Quad?) -> Unit, onReading: (Reading) -> Unit)

/** Abre los ajustes de la app para dar permiso de cámara. */
expect fun openAppSettings()
