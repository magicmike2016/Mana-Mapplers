package com.mazoteca.app.data

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** En Android 10 y anteriores se usa la pantalla de bloqueo del sistema; MainActivity regresa aquí el resultado. */
object KeyguardBridge { var launch: ((Intent) -> Unit)? = null; var wait: ((Boolean) -> Unit)? = null; fun done(ok: Boolean) { val w = wait; wait = null; w?.invoke(ok) } }

actual object DeviceLock {
    private val guard get() = AndroidCtx.app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    actual fun available() = guard.isDeviceSecure
    actual val kind = tr("huella, rostro o código")
    actual suspend fun unlock(reason: String): Boolean {
        val a = AndroidCtx.activity ?: return false; if (!available()) return false
        return suspendCancellableCoroutine { c ->
            fun end(ok: Boolean) { if (c.isActive) c.resume(ok) }
            if (Build.VERSION.SDK_INT >= 30) {
                val stop = CancellationSignal(); c.invokeOnCancellation { stop.cancel() }
                BiometricPrompt.Builder(a).setTitle("Mazoteca").setSubtitle(reason).setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL).build()
                    .authenticate(stop, a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) = end(true)
                        override fun onAuthenticationError(code: Int, msg: CharSequence?) = end(false)
                    })
            } else {
                @Suppress("DEPRECATION") val i = guard.createConfirmDeviceCredentialIntent("Mazoteca", reason); val go = KeyguardBridge.launch
                if (i == null || go == null) end(false) else { KeyguardBridge.wait = ::end; go(i) }
            }
        }
    }
}
