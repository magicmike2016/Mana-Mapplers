package com.mazoteca.app.data

import android.accounts.Account as OsAccount
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.*
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import io.ktor.client.HttpClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** MainActivity abre la ventana de Google y regresa aquí la respuesta. */
object AuthBridge {
    var launch: ((IntentSender) -> Unit)? = null
    private var wait: CompletableDeferred<Intent?>? = null
    suspend fun ask(i: IntentSender): Intent? {
        val go = launch ?: throw AuthError(tr("No se pudo abrir la ventana de Google."))
        wait?.complete(null); val w = CompletableDeferred<Intent?>(); wait = w; go(i); return w.await()
    }
    fun done(d: Intent?) { wait?.complete(d); wait = null }
}

private suspend fun <T> Task<T>.get(): T = suspendCancellableCoroutine { c -> addOnCompleteListener { t -> if (t.isSuccessful) c.resume(t.result) else c.resumeWithException(t.exception ?: Exception("Google")) } }

actual object GoogleAuth {
    actual suspend fun token(http: HttpClient, interactive: Boolean, email: String?): String? {
        val client = Identity.getAuthorizationClient(AndroidCtx.activity ?: AndroidCtx.app)
        val req = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(GoogleConfig.SCOPE))).apply {
            if (!email.isNullOrEmpty()) setAccount(OsAccount(email, "com.google")) else if (interactive) setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT)
        }.build()
        try {
            var r = client.authorize(req).get()
            if (r.hasResolution()) {
                if (!interactive) return null
                val d = AuthBridge.ask(r.pendingIntent!!.intentSender) ?: throw AuthError("Cancelado", canceled = true)
                r = client.getAuthorizationResultFromIntent(d)
            }
            if (GoogleConfig.SCOPE !in r.grantedScopes) throw AuthError(tr("Falta el permiso para guardar en tu Drive. Entra de nuevo y márcalo."))
            return r.accessToken
        } catch (e: ApiException) {
            when (e.statusCode) {
                CommonStatusCodes.CANCELED -> throw AuthError("Cancelado", canceled = true)
                CommonStatusCodes.NETWORK_ERROR -> throw AuthError(tr("No hay conexión con Google. Revisa tu internet."))
                CommonStatusCodes.DEVELOPER_ERROR -> throw AuthError(tr("Google todavía no reconoce esta app: falta registrarla en Google Cloud."))
                CommonStatusCodes.API_NOT_CONNECTED, CommonStatusCodes.SERVICE_VERSION_UPDATE_REQUIRED -> throw AuthError(tr("Este teléfono necesita los servicios de Google Play actualizados."))
                else -> throw AuthError(tr("Google no permitió entrar (código {0}).", e.statusCode))
            }
        }
    }
    actual suspend fun forget(token: String?) { if (token != null) runCatching { Identity.getAuthorizationClient(AndroidCtx.app).clearToken(ClearTokenRequest.builder().setToken(token).build()).get() } }
    actual suspend fun signOut() { runCatching { Identity.getSignInClient(AndroidCtx.app).signOut().get() } }
}
