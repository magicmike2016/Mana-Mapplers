package com.mazoteca.app.data

import androidx.compose.runtime.*
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

object GoogleConfig {
    /** ID de cliente de iOS, de Google Cloud (es público). Vacío: el botón de Google avisa que falta configurarlo. */
    const val IOS_CLIENT_ID = "9211625238-e5junmabnbpkan59fqvh0bivjssa84bt.apps.googleusercontent.com"
    const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
}

class AuthError(msg: String, val canceled: Boolean = false) : Exception(msg)

/** Inicio de sesión con Google de cada plataforma. La contraseña nunca pasa por la app. */
expect object GoogleAuth {
    /** Permiso para guardar en la carpeta privada de Drive. Sin [interactive] no muestra ventanas: regresa null si hay que volver a entrar. */
    suspend fun token(http: HttpClient, interactive: Boolean, email: String?): String?
    suspend fun forget(token: String?)
    suspend fun signOut()
}

/** local: solo en este teléfono. google: además se guarda en su Drive. */
@Serializable data class Account(val kind: String, val id: String = "", val email: String = "") {
    val google get() = kind == "google"
    val file get() = if (google) "mazoteca-g-$id.json" else "mazoteca.json"
}
/** base: última versión de Drive igual a la de aquí. dirty: hay cambios que Drive no tiene. */
@Serializable data class SyncMeta(val base: String? = null, val dirty: Boolean = false)
data class Conflict(val remote: Store, val rev: String, val time: String)
data class Remote(val id: String, val rev: String, val time: String)

fun Store.isEmpty() = cards.isEmpty() && decks.isEmpty()
fun Store.sameAs(o: Store) = cards.mapValues { it.value.copy(lang = it.value.lang ?: "en", cond = it.value.cond ?: "NM") } == o.cards.mapValues { it.value.copy(lang = it.value.lang ?: "en", cond = it.value.cond ?: "NM") } && decks == o.decks

/** El archivo mazoteca.json en la carpeta privada de la app en Drive; el mismo que usa la web. */
class Drive(private val http: HttpClient, private val token: String) {
    private val base = "https://www.googleapis.com/"
    private fun ok(r: HttpResponse): HttpResponse = when { r.status.value == 401 -> throw AuthError("auth"); r.status.value == 403 -> throw AuthError(tr("Google no permitió usar Drive. Tus cambios siguen aquí.")); !r.status.isSuccess() -> throw Exception("HTTP ${r.status.value}"); else -> r }
    private suspend fun get(path: String) = ok(http.get(base + path) { bearerAuth(token) }).bodyAsText()
    suspend fun who(): Pair<String, String> = json.parseToJsonElement(get("drive/v3/about?fields=user(permissionId,emailAddress)")).jsonObject["user"]!!.jsonObject.let { it["permissionId"]!!.jsonPrimitive.content to (it["emailAddress"]?.jsonPrimitive?.content ?: "") }
    suspend fun find(): Remote? {
        val q = "name='mazoteca.json' and trashed=false".encodeURLParameter()
        val f = json.parseToJsonElement(get("drive/v3/files?spaces=appDataFolder&q=$q&orderBy=${"modifiedTime desc".encodeURLParameter()}&pageSize=1&fields=files(id,modifiedTime,appProperties)")).jsonObject["files"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
        val t = f["modifiedTime"]?.jsonPrimitive?.content ?: ""
        return Remote(f["id"]!!.jsonPrimitive.content, (f["appProperties"] as? JsonObject)?.get("rev")?.jsonPrimitive?.content ?: t, t)
    }
    suspend fun read(r: Remote): Store { val t = get("drive/v3/files/${r.id.encodeURLPathPart()}?alt=media"); return runCatching { json.decodeFromString(Store.serializer(), t) }.getOrNull()?.takeIf { it.app == "mazoteca" } ?: throw AuthError(tr("El archivo de Drive no se pudo leer. No se cambió nada.")) }
    suspend fun write(r: Remote?, data: String, rev: String) {
        val m = buildJsonObject { put("name", "mazoteca.json"); put("mimeType", "application/json"); putJsonObject("appProperties") { put("rev", rev) }; if (r == null) putJsonArray("parents") { add("appDataFolder") } }
        val b = "mz" + newId()
        val h = "Content-Type: application/json; charset=UTF-8\r\n\r\n"
        ok(http.request(base + "upload/drive/v3/files${r?.let { "/" + it.id.encodeURLPathPart() } ?: ""}?uploadType=multipart&fields=id") {
            method = if (r == null) HttpMethod.Post else HttpMethod.Patch; bearerAuth(token)
            setBody(io.ktor.http.content.ByteArrayContent("--$b\r\n$h$m\r\n--$b\r\n$h$data\r\n--$b--".encodeToByteArray(), ContentType.parse("multipart/related; boundary=$b")))
        })
    }
}

/** Cuenta activa y sincronización con Drive. La copia de trabajo siempre está en el teléfono. */
class Sync(private val scope: CoroutineScope, private val http: HttpClient, private val app: AppState) {
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var needLogin by mutableStateOf(false); private set
    var conflict by mutableStateOf<Conflict?>(null); private set
    var meta by mutableStateOf(readMeta()); private set
    private val lock = Mutex(); private var timer: Job? = null; private var gen = 0; private var again = false

    private fun mf(a: Account) = "drive-${a.id}.json"
    private fun readMeta(): SyncMeta = app.account?.takeIf { it.google }?.let { a -> Files.read(mf(a))?.let { runCatching { json.decodeFromString(SyncMeta.serializer(), it) }.getOrNull() } } ?: SyncMeta()
    private fun put(m: SyncMeta) { meta = m; app.account?.takeIf { it.google }?.let { Files.write(mf(it), json.encodeToString(SyncMeta.serializer(), m)) } }

    val status: String get() = when {
        app.account?.google != true -> tr("Solo en este teléfono")
        conflict != null -> tr("Hay dos colecciones distintas")
        error != null -> error!!
        needLogin -> tr("Vuelve a entrar con Google para seguir guardando en tu Drive")
        busy -> tr("Guardando en Google Drive…")
        meta.dirty -> tr("Cambios por subir a Google Drive")
        else -> tr("Guardado en tu Google Drive")
    }

    fun touched() { if (app.account?.google != true) return; gen++; put(meta.copy(dirty = true)); soon(2500) }
    fun soon(ms: Long = 0) { if (app.account?.google != true) return; timer?.cancel(); timer = scope.launch { delay(ms); run() } }

    /** Entrar con Google. Lo que ya estaba en el teléfono se lleva a la cuenta; si Drive ya tenía algo distinto, se pregunta. */
    fun login(onError: (String) -> Unit) = scope.launch {
        busy = true; error = null
        try {
            val t = GoogleAuth.token(http, true, app.account?.takeIf { it.google }?.email) ?: throw AuthError(tr("No se pudo entrar con Google."))
            val (id, mail) = Drive(http, t).who()
            val cur = app.account
            if (cur?.google == true && cur.id != id) { GoogleAuth.signOut(); needLogin = true; throw AuthError(tr("Entraste con otra cuenta. Usa {0}, o cierra sesión primero.", cur.email)) }
            if (cur?.google != true) {
                val here = app.store; val acc = Account("google", id, mail)
                app.open(acc); meta = readMeta()
                if (app.store.isEmpty() && !here.isEmpty()) { app.adopt(here); put(meta.copy(dirty = true))
                    // ya vive en la cuenta: se guarda copia y se vacía la local, para que otra persona no la herede
                    Files.write("respaldo-local.json", app.exportJson()); Files.write("mazoteca.json", "") }
            }
            needLogin = false; busy = false; soon()
        } catch (e: CancellationException) { throw e } catch (e: Exception) { if (!(e is AuthError && e.canceled)) onError(if (e is AuthError && e.message != "auth") e.message!! else tr("No se pudo conectar con Google. Revisa tu internet.")) }
        busy = false
    }

    fun local() { app.open(Account("local")); meta = SyncMeta(); error = null; conflict = null; needLogin = false }
    /** Cierra sesión; los datos de la cuenta siguen en Drive y en este teléfono para cuando vuelva a entrar. */
    fun logout() = scope.launch { timer?.cancel(); runCatching { GoogleAuth.signOut() }; app.open(null); meta = SyncMeta(); error = null; conflict = null; needLogin = false }

    fun resolve(useDrive: Boolean) {
        val c = conflict ?: return
        Files.write("respaldo-anterior.json", json.encodeToString(Store.serializer(), if (useDrive) app.store else c.remote))
        conflict = null
        if (useDrive) { app.adopt(c.remote); put(SyncMeta(c.rev, false)) } else put(SyncMeta(c.rev, true))
        soon()
    }

    private suspend fun run() {
        if (app.account?.google != true || conflict != null) return
        if (!lock.tryLock()) { again = true; return }
        busy = true; error = null
        val acc = app.account!!; var tok: String? = null
        try {
            for (tryN in 0..1) try {
                tok = GoogleAuth.token(http, false, acc.email); if (tok == null) { needLogin = true; return }
                needLogin = false; once(Drive(http, tok), acc); break
            } catch (e: AuthError) { if (e.message != "auth") throw e; GoogleAuth.forget(tok); if (tryN == 1) needLogin = true }
        } catch (e: CancellationException) { throw e } catch (e: AuthError) { error = e.message } catch (e: Exception) { error = tr("No se pudo conectar con Drive. Tus cambios siguen aquí.") }
        finally { busy = false; lock.unlock(); if (again) { again = false; soon(1500) } }
    }

    private suspend fun once(d: Drive, acc: Account) {
        val (id, mail) = d.who()
        if (id != acc.id) { GoogleAuth.signOut(); needLogin = true; throw AuthError(tr("Entraste con otra cuenta de Google. Vuelve a entrar con {0}.", acc.email)) }
        if (mail != acc.email && mail.isNotEmpty()) app.rename(mail)
        val f = d.find()
        if (f != null && f.rev != meta.base) {
            val g0 = gen; val r = d.read(f)
            if (app.account != acc && app.account?.id != acc.id) return
            when {
                r.sameAs(app.store) -> put(SyncMeta(f.rev, false))
                g0 == gen && ((app.store.isEmpty() && meta.base == null) || (meta.base != null && !meta.dirty)) -> { app.adopt(r); put(SyncMeta(f.rev, false)) }
                else -> conflict = Conflict(r, f.rev, f.time)
            }
        } else if (f == null || meta.dirty) {
            val g0 = gen; val rev = newId()
            d.write(f, app.exportJson(), rev)
            put(SyncMeta(rev, gen != g0)); if (gen != g0) again = true
        }
    }
}
