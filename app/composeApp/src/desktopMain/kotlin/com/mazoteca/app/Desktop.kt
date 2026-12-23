package com.mazoteca.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

@Composable actual fun PlatformBack(enabled: Boolean, onBack: () -> Unit) {}

@Composable actual fun OnResume(f: () -> Unit) = LaunchedEffect(Unit) { f() }
