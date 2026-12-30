package com.mazoteca.app.scan

import platform.Foundation.*

actual fun heat(): Int = when (NSProcessInfo.processInfo.thermalState) { NSProcessInfoThermalState.NSProcessInfoThermalStateCritical -> 2; NSProcessInfoThermalState.NSProcessInfoThermalStateSerious -> 1; else -> 0 }
