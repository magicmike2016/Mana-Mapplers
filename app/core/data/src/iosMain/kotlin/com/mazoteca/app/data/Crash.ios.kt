package com.mazoteca.app.data

import platform.UIKit.UIDevice
import kotlin.experimental.ExperimentalNativeApi

actual fun deviceInfo(): String = "iOS ${UIDevice.currentDevice.systemVersion} · ${UIDevice.currentDevice.model}"
@OptIn(ExperimentalNativeApi::class)
actual fun onCrash(save: (Throwable) -> Unit) { setUnhandledExceptionHook { e -> save(e); terminateWithUnhandledException(e) } }
