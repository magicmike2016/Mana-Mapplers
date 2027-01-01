package com.mazoteca.app.data

import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.*

@Serializable data class SfPrices(val usd: String? = null, val usd_foil: String? = null, val usd_etched: String? = null)
@Serializable data class SfImages(val small: String? = null, val normal: String? = null, val art_crop: String? = null)
@Serializable data class SfFace(
    val name: String = "", val mana_cost: String? = null, val type_line: String? = null, val oracle_text: String? = null, val image_uris: SfImages? = null,
    val printed_name: String? = null, val printed_type_line: String? = null, val printed_text: String? = null, val colors: List<String>? = null,
)
@Serializable data class SfCard(
    val name: String = "", val set: String = "", val set_name: String = "", val collector_number: String = "",
    val released_at: String? = null, val finishes: List<String> = emptyList(), val prices: SfPrices = SfPrices(),
    val image_uris: SfImages? = null, val card_faces: List<SfFace>? = null, val type_line: String? = null,
    val oracle_text: String? = null, val color_identity: List<String> = emptyList(), val cmc: Double = 0.0,
    val legalities: Map<String, String> = emptyMap(), val lang: String = "en",
    val printed_name: String? = null, val flavor_name: String? = null, val printed_type_line: String? = null, val printed_text: String? = null,
    val artist: String? = null, val mana_cost: String? = null, val colors: List<String>? = null,
) {
    fun img(size: String = "normal"): String? {
        val i = image_uris ?: card_faces?.firstOrNull()?.image_uris
        val u = when (size) { "small" -> i?.small; "art" -> i?.art_crop; else -> i?.normal }
        return u?.takeIf { it.startsWith("https://") && it.contains(".scryfall.io/") }
    }
    fun text(): String = if (card_faces != null && oracle_text == null)
        card_faces.joinToString("\n\n") { listOfNotNull(it.name, it.type_line, it.oracle_text).joinToString("\n") }
    else listOfNotNull(type_line, oracle_text).joinToString("\n")
    fun printedText(): String = if (card_faces != null && printed_text == null)
        card_faces.joinToString("\n\n") { listOfNotNull(it.printed_name, it.printed_type_line, it.printed_text).joinToString("\n") }
    else listOfNotNull(printed_type_line, printed_text).joinToString("\n")
}
@Serializable data class SfList(val data: List<SfCard> = emptyList(), val has_more: Boolean = false, val next_page: String? = null, val not_found: List<JsonObject> = emptyList())

@Serializable data class SfSet(val code: String = "", val name: String = "", val parent_set_code: String? = null, val released_at: String? = null, val set_type: String = "", val digital: Boolean = false)
@Serializable data class SfSets(val data: List<SfSet> = emptyList())

/** Sin acentos: Android (OkHttp) rechaza la petición completa si un encabezado los trae. */
private const val SF_AGENT = "Mazoteca/0.5 (+https://github.com/magicmike2016/Mana-Mapplers)"

class ScryfallError(msg: String) : Exception(msg)

/** Scryfall: una sola fila de peticiones, con pausa entre ellas y reintentos si está saturado. */
class Scryfall(private val http: HttpClient) {
    private val base = "https://api.scryfall.com/"
    private val lock = Mutex()
    private var last = 0L
    private var lastHeavy = 0L

    /** Mientras el escáner pide algo, lo demás (precios, tipos) espera su turno. */
    private var rush = 0
    private suspend fun call(url: String, heavy: Boolean, body: String? = null, first: Boolean = false): HttpResponse? {
        if (first) { rush++; try { return ask(url, heavy, body) } finally { rush-- } }
        var n = 0; while (rush > 0 && n++ < 60) delay(100)
        return ask(url, heavy, body)
    }
    private suspend fun ask(url: String, heavy: Boolean, body: String?): HttpResponse? {
        var err: Exception = ScryfallError(tr("No se pudo conectar con Scryfall."))
        repeat(3) { a ->
            lock.withLock {
                val wait = maxOf(last + 110, if (heavy) lastHeavy + 520 else 0) - nowMs()
                if (wait > 0) delay(wait)
                last = nowMs(); if (heavy) lastHeavy = last
            }
            try {
                val r = if (body != null) http.post(url) { contentType(ContentType.Application.Json); setBody(body); hdr() } else http.get(url) { hdr() }
                if (r.status.value == 404) return null
                if (r.status.value == 429 || r.status.value >= 500) {
                    err = ScryfallError(if (r.status.value == 429) tr("Scryfall pidió esperar un momento.") else tr("Scryfall respondió {0}.", r.status.value))
                    val ra = r.headers["Retry-After"]?.toLongOrNull() ?: 0
                    if (a < 2) delay(maxOf(ra * 1000, 1500L * (a + 1)).coerceAtMost(10_000))
                    return@repeat
                }
                if (!r.status.isSuccess()) throw ScryfallError(tr("Scryfall respondió {0}.", r.status.value))
                return r
            } catch (e: ScryfallError) { throw e } catch (e: Exception) {
                err = ScryfallError(tr("No se pudo conectar con Scryfall."))
                if (a < 2) delay(1500L * (a + 1))
            }
        }
        throw err
    }
    private fun HttpRequestBuilder.hdr() { header(HttpHeaders.Accept, "application/json"); header(HttpHeaders.UserAgent, SF_AGENT) }

    private suspend fun list(url: String, first: Boolean = false): SfList? = call(url, true, first = first)?.let { json.decodeFromString(SfList.serializer(), it.bodyAsText()) }

    suspend fun named(name: String): SfCard? = call(base + "cards/named?exact=" + name.split(" // ")[0].encodeURLParameter(), true)?.let { json.decodeFromString(SfCard.serializer(), it.bodyAsText()) }
    suspend fun fuzzy(name: String): SfCard? = call(base + "cards/named?fuzzy=" + name.encodeURLParameter(), true)?.let { json.decodeFromString(SfCard.serializer(), it.bodyAsText()) }
    suspend fun print(set: String, num: String, lang: String? = null): SfCard? = call(base + "cards/${set.lowercase().encodeURLPathPart()}/${num.encodeURLPathPart()}" + (lang?.let { "/$it" } ?: ""), false, first = true)?.let { json.decodeFromString(SfCard.serializer(), it.bodyAsText()) }

    suspend fun autocomplete(q: String): List<String> {
        val r = call(base + "cards/autocomplete?q=" + q.encodeURLParameter(), false) ?: return emptyList()
        return json.parseToJsonElement(r.bodyAsText()).jsonObject["data"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
    }

    /** Los nombres de todas las cartas, para reconocerlas en el teléfono. */
    suspend fun cardNames(): List<String> = call(base + "catalog/card-names", false)?.let { json.parseToJsonElement(it.bodyAsText()).jsonObject["data"]?.jsonArray?.map { n -> n.jsonPrimitive.content } } ?: emptyList()

    suspend fun search(q: String, extra: String = ""): SfList? = list(base + "cards/search?q=" + q.encodeURLParameter() + extra)

    /** Todas las ediciones en papel de una carta, de la más nueva a la más vieja. */
    suspend fun prints(name: String, first: Boolean = false, onPage: (List<SfCard>) -> Unit) {
        var page = list(base + "cards/search?unique=prints&order=released&q=" + "!\"${name.split(" // ")[0]}\" game:paper".encodeURLParameter(), first) ?: return
        onPage(page.data)
        var n = 0
        while (page.has_more && n++ < 10) {
            val nx = page.next_page ?: break
            if (!nx.startsWith(base)) break
            page = list(nx) ?: break
            onPage(page.data)
        }
    }

    /** Una búsqueda completa, página por página. */
    suspend fun searchAll(q: String, extra: String, pages: Int): List<SfCard> {
        var page = search(q, extra) ?: return emptyList(); val out = page.data.toMutableList(); var n = 1
        while (page.has_more && n++ < pages) { val nx = page.next_page ?: break; if (!nx.startsWith(base)) break; page = list(nx) ?: break; out += page.data }
        return out
    }

    /** Todas las cartas de una colección, en orden de número. */
    suspend fun set(code: String, onPage: (List<SfCard>) -> Unit) {
        var page = list(base + "cards/search?unique=prints&order=set&dir=asc&q=" + "e:${code.lowercase()} game:paper".encodeURLParameter()) ?: return
        onPage(page.data); var n = 0
        while (page.has_more && n++ < 12) { val nx = page.next_page ?: break; if (!nx.startsWith(base)) break; page = list(nx) ?: break; onPage(page.data) }
    }

    /** Hasta 75 cartas por petición, por edición y número o por nombre. */
    suspend fun collection(ids: List<JsonObject>): SfList {
        val all = mutableListOf<SfCard>(); val nf = mutableListOf<JsonObject>()
        for (b in ids.chunked(75)) {
            val body = buildJsonObject { put("identifiers", JsonArray(b)) }.toString()
            val r = call(base + "cards/collection", true, body) ?: continue
            val l = json.decodeFromString(SfList.serializer(), r.bodyAsText())
            all += l.data; nf += l.not_found
        }
        return SfList(all, not_found = nf)
    }

    private var setList: List<SfSet>? = null
    /** Todas las ediciones; se consultan una vez por sesión. */
    suspend fun sets(): List<SfSet> = setList ?: (call(base + "sets", true)?.let { json.decodeFromString(SfSets.serializer(), it.bodyAsText()).data } ?: emptyList()).also { if (it.isNotEmpty()) setList = it }

    /** Códigos de todas las ediciones, para corregir lo que lee la cámara. */
    suspend fun setCodes(): List<String> = sets().map { it.code.uppercase() }

    suspend fun usdToMxn(): Double? = try {
        val r = http.get("https://api.frankfurter.dev/v1/latest?from=USD&to=MXN") { header(HttpHeaders.Accept, "application/json") }
        json.parseToJsonElement(r.bodyAsText()).jsonObject["rates"]?.jsonObject?.get("MXN")?.jsonPrimitive?.doubleOrNull
    } catch (e: Exception) { null }
}
