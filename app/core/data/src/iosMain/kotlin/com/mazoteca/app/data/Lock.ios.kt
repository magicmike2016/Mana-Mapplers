package com.mazoteca.app.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.LocalAuthentication.*
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.resume

@OptIn(ExperimentalForeignApi::class)
actual object DeviceLock {
    actual fun available() = LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, null)
    actual val kind: String get() { val c = LAContext(); c.canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, null); return when (c.biometryType) { LABiometryTypeFaceID -> "Face ID"; LABiometryTypeTouchID -> "Touch ID"; else -> tr("código") } }
    /** Si la cara o la huella fallan, el sistema ofrece el código del iPhone. */
    actual suspend fun unlock(reason: String): Boolean = suspendCancellableCoroutine { k ->
        LAContext().evaluatePolicy(LAPolicyDeviceOwnerAuthentication, localizedReason = reason) { ok, _ -> dispatch_async(dispatch_get_main_queue()) { if (k.isActive) k.resume(ok) } }
    }
}
