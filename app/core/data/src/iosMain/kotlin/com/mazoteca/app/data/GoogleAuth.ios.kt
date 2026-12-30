package com.mazoteca.app.data

import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import platform.AuthenticationServices.*
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreFoundation.*
import platform.Foundation.*
import platform.Security.*
import platform.UIKit.*
import platform.darwin.NSObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Entrar con Google en la ventana segura del sistema (ASWebAuthenticationSession) con PKCE; no usa ningún secreto.
 * El permiso para renovar la sesión se guarda en el Llavero del iPhone.
 */
@OptIn(ExperimentalForeignApi::class)
actual object GoogleAuth {
    private const val ENDPOINT = "https://oauth2.googleapis.com/token"
    private val scheme get() = "com.googleusercontent.apps." + GoogleConfig.IOS_CLIENT_ID.removeSuffix(".apps.googleusercontent.com")
    private var access: String? = null
    private var until = 0L
    private var session: ASWebAuthenticationSession? = null
    private val anchor = Anchor()

    actual suspend fun token(http: HttpClient, interactive: Boolean, email: String?): String? {
        if (GoogleConfig.IOS_CLIENT_ID.isEmpty()) { if (!interactive) return null; throw AuthError(tr("Falta registrar la app de iPhone en Google Cloud. Mientras, puedes usarla sin cuenta.")) }
        access?.takeIf { nowMs() < until && !interactive }?.let { return it }
        if (!interactive) {
            val rt = Keychain.get() ?: return null
            val (st, j) = post(http, "grant_type" to "refresh_token", "refresh_token" to rt)
            if (st == 400 || st == 401) { Keychain.set(null); return null }
            return keep(j) ?: throw Exception("HTTP $st")
        }
        val verifier = random(48); val state = random(16)
        val url = URLBuilder("https://accounts.google.com/o/oauth2/v2/auth").apply {
            parameters.append("client_id", GoogleConfig.IOS_CLIENT_ID); parameters.append("redirect_uri", "$scheme:/oauth"); parameters.append("response_type", "code")
            parameters.append("scope", GoogleConfig.SCOPE); parameters.append("code_challenge", sha256(verifier)); parameters.append("code_challenge_method", "S256"); parameters.append("state", state)
            if (!email.isNullOrEmpty()) parameters.append("login_hint", email) else parameters.append("prompt", "select_account")
        }.buildString()
        val back = web(url)
        val q = NSURLComponents(string = back).queryItems.orEmpty().filterIsInstance<NSURLQueryItem>().associate { it.name to it.value }
        if (q["error"] == "access_denied") throw AuthError("Cancelado", canceled = true)
        val code = q["code"]?.takeIf { q["state"] == state } ?: throw AuthError(tr("Google no terminó de abrir la sesión. Intenta otra vez."))
        val (_, j) = post(http, "grant_type" to "authorization_code", "code" to code, "code_verifier" to verifier, "redirect_uri" to "$scheme:/oauth")
        if (GoogleConfig.SCOPE !in (j["scope"]?.jsonPrimitive?.contentOrNull ?: GoogleConfig.SCOPE)) throw AuthError(tr("Falta el permiso para guardar en tu Drive. Entra de nuevo y márcalo."))
        j["refresh_token"]?.jsonPrimitive?.contentOrNull?.let { Keychain.set(it) }
        return keep(j) ?: throw AuthError(tr("Google no permitió entrar. Intenta otra vez."))
    }
    actual suspend fun forget(token: String?) { access = null; until = 0 }
    actual suspend fun signOut() { access = null; until = 0; Keychain.set(null) }

    private fun keep(j: JsonObject): String? { val t = j["access_token"]?.jsonPrimitive?.contentOrNull ?: return null; access = t; until = nowMs() + ((j["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600) - 60) * 1000; return t }
    private suspend fun post(http: HttpClient, vararg p: Pair<String, String>): Pair<Int, JsonObject> {
        val r = http.post(ENDPOINT) { setBody(FormDataContent(Parameters.build { append("client_id", GoogleConfig.IOS_CLIENT_ID); p.forEach { append(it.first, it.second) } })) }
        return r.status.value to (runCatching { json.parseToJsonElement(r.bodyAsText()).jsonObject }.getOrNull() ?: JsonObject(emptyMap()))
    }

    private suspend fun web(url: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c ->
            val s = ASWebAuthenticationSession(uRL = NSURL.URLWithString(url)!!, callbackURLScheme = scheme) { back, e ->
                session = null
                val b = back?.absoluteString
                if (b != null) c.resume(b)
                else c.resumeWithException(if (e?.code == ASWebAuthenticationSessionErrorCodeCanceledLogin) AuthError("Cancelado", canceled = true) else AuthError(tr("No se pudo abrir la ventana de Google.")))
            }
            s.presentationContextProvider = anchor; session = s
            c.invokeOnCancellation { s.cancel() }
            if (!s.start() && c.isActive) c.resumeWithException(AuthError(tr("No se pudo abrir la ventana de Google.")))
        }
    }

    private class Anchor : NSObject(), ASWebAuthenticationPresentationContextProvidingProtocol {
        override fun presentationAnchorForWebAuthenticationSession(session: ASWebAuthenticationSession): ASPresentationAnchor =
            UIApplication.sharedApplication.windows.filterIsInstance<UIWindow>().let { w -> w.firstOrNull { it.isKeyWindow() } ?: w.firstOrNull() } ?: UIWindow()
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun b64(b: ByteArray) = Base64.UrlSafe.encode(b).trimEnd('=')
    private fun random(n: Int): String { val b = ByteArray(n); b.usePinned { check(SecRandomCopyBytes(kSecRandomDefault, n.convert(), it.addressOf(0)) == errSecSuccess) }; return b64(b) }
    private fun sha256(s: String): String {
        val i = s.encodeToByteArray(); val o = UByteArray(CC_SHA256_DIGEST_LENGTH)
        i.usePinned { a -> o.usePinned { b -> CC_SHA256(a.addressOf(0), i.size.convert(), b.addressOf(0)) } }
        return b64(o.asByteArray())
    }
}

/** Una sola clave en el Llavero, solo en este iPhone. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private object Keychain {
    private fun <T> query(vararg extra: Pair<CFStringRef?, CFTypeRef?>, f: (CFDictionaryRef?) -> T): T {
        val d = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        val svc = CFBridgingRetain("com.mazoteca.google"); val acc = CFBridgingRetain("refresh")
        CFDictionarySetValue(d, kSecClass, kSecClassGenericPassword); CFDictionarySetValue(d, kSecAttrService, svc); CFDictionarySetValue(d, kSecAttrAccount, acc)
        extra.forEach { CFDictionarySetValue(d, it.first, it.second) }
        try { return f(d) } finally { CFRelease(d); CFRelease(svc); CFRelease(acc) }
    }
    fun get(): String? = memScoped {
        val out = alloc<CFTypeRefVar>()
        val st = query(kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne) { SecItemCopyMatching(it, out.ptr) }
        if (st != errSecSuccess) null else (CFBridgingRelease(out.value) as? NSData)?.let { NSString.create(it, NSUTF8StringEncoding) as String? }
    }
    fun set(v: String?) {
        query { SecItemDelete(it) }
        if (v == null) return
        val data = CFBridgingRetain((v as NSString).dataUsingEncoding(NSUTF8StringEncoding))
        query(kSecValueData to data, kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly) { SecItemAdd(it, null) }
        CFRelease(data)
    }
}
