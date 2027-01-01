package com.mazoteca.app.data

import androidx.compose.runtime.*
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.*

/** Lo que las reglas y el análisis necesitan saber de una carta. Igual que sfInfo() de la web. */
@Serializable data class Info(
    val n: String, val ci: String = "", val l: Boolean = false, /** m maná, d robo, r removal, w borra mesa */ val r: String = "", val cmc: Double = 0.0,
    val ok: Boolean = false, val cmd: Boolean = false, /** turno extra */ val x: Boolean = false, val cr: Boolean = false, val lg: String = "",
    val bas: Boolean = false, val bg: Boolean = false, val doc: Boolean = false, val pt: String = "", val many: Int = 1, val ty: String = "", val miss: Boolean = false, val t: Long = 0,
    /** costo */ val mc: String = "", /** maná que da al girarse, "cantidad:colores" */ val pm: String = "", /** entra girada */ val et: Boolean = false,
    /** renglón de tipo */ val tl: String = "", /** colores de la carta */ val co: String = "", /** legalidad por formato, ver packLegal */ val lf: String = "", /** temas, ver themesIn */ val th: String = "",
    /** cuenta como todos los tipos de criatura */ val ch: Boolean = false, /** cartas que roba al jugarla */ val dn: Int = 0, /** sigue robando cada turno */ val dr: Boolean = false, /** tierras que pone en la mesa */ val fl: Int = 0,
) {
    val themes by lazy { if (th.isEmpty()) emptyList() else th.split(' ') }
    /** Subtipos: Goblin, Warrior, Equipment, Aura… */
    val kinds: List<String> by lazy { tl.split(" // ").flatMap { it.substringAfter(" — ", "").split(' ') }.filter { it.isNotEmpty() }.distinct() }
}

private val WIPE = Regex("destroy all|exile all (creatures|nonland|other)|(all|each) creatures? gets? -|return all (nonland|creatures)")
private val REMOVE = Regex("(destroy|exile) target|counter target|deals? (\\d+|x) damage to (any target|target creature|target planeswalker)|return target (nonland|creature|artifact|enchantment)[^.]* to (its|their) owner's hand|target creature gets -\\d+/-\\d+")
private val RAMP = Regex("add \\{|add (one|two|three) mana|search your library for (a|an|up to \\w+) (basic )?(land|forest|plains|island|swamp|mountain)|create (a|two|three|x) treasure")
private val DRAW = Regex("draw (a|two|three|four|x|that many) cards?|draws? cards equal|investigate")

fun infoOf(c: SfCard): Info {
    val k = keyOf(c.name); val type = (c.type_line ?: c.card_faces?.firstOrNull()?.type_line ?: "").split(" // ")[0]
    val raw = (listOf(c.oracle_text) + c.card_faces.orEmpty().map { it.oracle_text }).filterNotNull().filter { it.isNotEmpty() }
    val t = raw.joinToString(" ").lowercase(); val o = raw.joinToString("\n")
    fun has(w: String) = Regex("\\b$w\\b").containsMatchIn(type)
    val land = has("Land"); var r = ""
    if (!land) {
        if (WIPE.containsMatchIn(t)) r += "w" else if (REMOVE.containsMatchIn(t)) r += "r"
        if (RAMP.containsMatchIn(t)) r += "m"
        if (DRAW.containsMatchIn(t)) r += "d"
    }
    val pt = Regex("Partner with ([^\\n(]+)").find(o)?.let { "with:" + it.groupValues[1].trim() } ?: when {
        Regex("\\bPartner\\b").containsMatchIn(o) -> "partner"
        o.contains("Friends forever", true) -> "friends"
        o.contains("Choose a Background", true) -> "chooser"
        o.contains("Doctor's companion", true) -> "companion"
        else -> ""
    }
    val many = if ("a deck can have any number of cards named" in t) 999 else Regex("a deck can have up to (\\w+) cards named").find(t)?.let { m -> when (val w = m.groupValues[1]) { "seven" -> 7; "nine" -> 9; else -> w.toIntOrNull() ?: 1 } } ?: 1
    val lg = c.legalities["commander"] ?: ""; val front = c.oracle_text ?: c.card_faces?.firstOrNull()?.oracle_text ?: ""
    return Info(c.name, c.color_identity.joinToString(""), land, r, c.cmc, lg == "legal" || k in UNBAN, "Legendary" in type && "Creature" in type || "can be your commander" in t,
        "extra turn" in t, "Creature" in type, lg, has("Basic"), has("Background"), "Time Lord Doctor" in type, pt, many, mainType(type), t = nowMs(),
        mc = c.mana_cost ?: c.card_faces?.firstOrNull()?.mana_cost ?: "", pm = manaOf(front), et = entersTapped(front),
        tl = c.type_line ?: c.card_faces?.firstOrNull()?.type_line ?: "", co = if (land) c.color_identity.joinToString("") else (c.colors ?: c.card_faces.orEmpty().flatMap { it.colors.orEmpty() }.distinct()).let { l -> "WUBRG".filter { it.toString() in l } },
        lf = packLegal(c.legalities), th = themesIn(c.name, o), ch = "changeling" in t || "is every creature type" in t, dn = if (land) 0 else drawsNow(front), dr = !land && drawsAlways(front), fl = if (land) 0 else fetches(front))
}
private val DRAWN = Regex("draws? (a|one|two|three|four|five|six|seven) (additional )?cards?"); private val NUM = listOf("zero", "one", "two", "three", "four", "five", "six", "seven")
private fun lines(o: String) = o.lowercase().replace(Regex("\\([^)]*\\)"), "").split('\n', '.')
/** Cartas que da en cuanto se juega. Robar y descartar lo mismo no cuenta. */
fun drawsNow(oracle: String): Int = lines(oracle).filter { l -> !Regex("^\\W*(whenever|at the beginning)|:").containsMatchIn(l) && "discard" !in l && "opponent draws" !in l }.sumOf { l -> DRAWN.find(l)?.groupValues?.get(1)?.let { if (it == "a") 1 else NUM.indexOf(it) } ?: 0 }.coerceAtMost(7)
/** Motores: cada turno o cada vez que pasa algo. */
fun drawsAlways(oracle: String) = lines(oracle).any { l -> Regex("^\\W*(whenever|at the beginning)").containsMatchIn(l) && ("you draw" in l || Regex(", (you may )?(pay [^,]*, )?draw").containsMatchIn(l)) && !Regex("^\\W*whenever you draw").containsMatchIn(l) }
fun fetches(oracle: String): Int { val t = oracle.lowercase(); val m = Regex("search your library for ([^.]*)(land|forest|plains|island|swamp|mountain)[^\\n]*onto the battlefield").find(t) ?: return 0; return if ("two" in m.groupValues[1] && "them onto the battlefield" in m.value) 2 else 1 }

@Serializable data class ProfileCard(val k: String, val n: String, val p: Double = 0.0)
@Serializable data class Profile(val decks: Int = 0, val cards: List<ProfileCard> = emptyList(), val err: Boolean = false)
@Serializable data class TopRow(val commander: String, val decks: Int = 0, val decks_total: Int = 0, val win_rate: Double? = null, val has_commander: Boolean? = false, val best_deck: String? = null, val best_free: Int? = 0)
@Serializable data class DataStatus(val decks: Int? = 0, val from: String? = null, val to: String? = null)
@Serializable data class CmdName(val name: String, val decks: Int = 0)
@Serializable data class TopCard(val n: String, val q: Int = 1, val s: String = "")
@Serializable data class TopDeck(val id: String = "", val commander: String = "", val event: String? = null, val date: String? = null, val url: String? = null, val wins: Int? = 0, val losses: Int? = 0, val draws: Int? = 0, val cards: List<TopCard> = emptyList())
/** Mazo oficial de Wizards, del mismo archivo que usa la web. */
@Serializable data class PreDeck(val n: String, val s: String = "", val d: String = "", val u: String = "", val m: List<String> = emptyList(), val c: List<String> = emptyList()) {
    val cards by lazy { m.map { DeckCard(it, 1, "C") } + c.map { x -> x.indexOf(' ').let { i -> DeckCard(x.substring(i + 1), x.substring(0, i).toIntOrNull() ?: 1) } } }
    val need by lazy { needOf(Deck("", n, cards = cards)) }
    val txt by lazy { keyOf("$n $s") }
}

@Serializable data class SbName(val name: String = "")
@Serializable data class SbUse(val card: SbName? = null)
@Serializable data class SbFeature(val feature: SbName? = null)
@Serializable data class SbVariant(val id: String? = null, val uses: List<SbUse> = emptyList(), val produces: List<SbFeature> = emptyList())
@Serializable data class SbCombo(val combo: SbVariant? = null, val relevant: Boolean = false, val borderlineRelevant: Boolean = false, val definitelyTwoCard: Boolean = false, val arguablyTwoCard: Boolean = false) {
    val names get() = combo?.uses.orEmpty().mapNotNull { it.card?.name?.ifEmpty { null } }
}
@Serializable data class SbResult(val bracketTag: String? = null, val combos: List<SbCombo> = emptyList())

/** Una colección con sus decks de Commander y especiales, por ejemplo Marvel con todo lo suyo. */
data class Universe(val root: String, val name: String, val date: String, val codes: List<String>)
private val NOSET = setOf("token", "memorabilia", "minigame", "promo", "box", "vanguard", "treasure_chest", "alchemy")

/** Agrupa las ediciones donde salió una carta por su colección principal, de la más vieja a la más nueva. Igual que uniOf() de la web. */
fun universesOf(all: List<SfSet>, printed: List<String>): List<Universe> {
    val by = all.associateBy { it.code }
    fun root(c0: String): String { var c = c0; val seen = HashSet<String>(); while (seen.add(c)) { val p = by[c]?.parent_set_code ?: break; if (p !in by) break; c = p }; return c }
    return printed.map { root(it) }.distinct().filter { it in by && it != "plst" }
        .map { r -> Universe(r, by[r]!!.name, by[r]!!.released_at ?: "", all.filter { root(it.code) == r && !it.digital && it.set_type !in NOSET }.map { it.code }) }
        .filter { it.codes.isNotEmpty() }.sortedBy { it.date }
}

const val WEB = "https://magicmike2016.github.io/Mana-Mapplers/"

/** Datos de cartas (Scryfall), decks de torneo (servidor propio), mazos oficiales y combos (Commander Spellbook). */
class Oracle(private val http: HttpClient, private val sf: Scryfall) {
    private val ser = MapSerializer(String.serializer(), Info.serializer())
    // lo guardado por versiones anteriores sirve mientras se actualiza
    var info by mutableStateOf<Map<String, Info>>(Files.read("cartas-3.json")?.let { runCatching { json.decodeFromString(ser, it) }.getOrNull() } ?: Files.read("cartas-2.json")?.let { runCatching { json.decodeFromString(ser, it) }.getOrNull() }?.mapValues { it.value.copy(t = 0) } ?: emptyMap()); private set
    private val lock = Mutex(); private val preLock = Mutex()
    private var pre: List<PreDeck>? = null
    private val pop = HashMap<String, List<String>>(); private val sb = HashMap<String, SbResult>()

    private suspend fun keep(m: Map<String, Info>, write: Boolean = true) { if (m.isNotEmpty()) info = info + m; if (!write) return; val s = info; withContext(Dispatchers.Default) { Files.write("cartas-3.json", json.encodeToString(ser, s)); if (Files.read("cartas-2.json").isNullOrEmpty().not()) Files.write("cartas-2.json", "") } }

    /** Carga las cartas que falten, de 75 en 75. */
    suspend fun load(names: Collection<String>, onProgress: (Int, Int) -> Unit = { _, _ -> }) = lock.withLock {
        val old = nowMs() - 30 * 86_400_000L
        val need = names.filter { it.isNotBlank() }.distinctBy { keyOf(it) }.filter { n -> info[keyOf(n)].let { it == null || it.t < old } }
        var done = 0; var batch = 0
        for (b in need.chunked(75)) {
            val got = try { sf.collection(b.map { buildJsonObject { put("name", it.split(" // ")[0]) } }) } catch (e: ScryfallError) { if (b.all { keyOf(it) in info }) continue else throw e }
            // una respuesta vacía no quiere decir que las cartas no existan
            if (got.data.isEmpty() && got.not_found.isEmpty()) { done += b.size; continue }
            val m = HashMap<String, Info>()
            for (c in got.data) m[keyOf(c.name)] = infoOf(c)
            for (n in b) if (keyOf(n) !in m) m[keyOf(n)] = Info(n, miss = true, t = nowMs() - 29 * 86_400_000L)
            done += b.size; batch++
            // escribir el archivo completo cuesta: se hace cada cinco grupos y al final
            keep(m, batch % 5 == 0 || done >= need.size); onProgress(done, need.size)
        }
    }

    private suspend fun rpc(name: String, body: JsonObject = JsonObject(emptyMap())): String {
        val r = http.post("https://piffxdjmhhhxnmwxdole.supabase.co/rest/v1/rpc/$name") { header("apikey", SUPABASE_KEY); contentType(ContentType.Application.Json); setBody(body.toString()) }
        if (!r.status.isSuccess()) throw Exception("HTTP ${r.status.value}")
        return r.bodyAsText()
    }
    private suspend fun <T> rpc(name: String, s: KSerializer<T>, body: JsonObject = JsonObject(emptyMap())): T = json.decodeFromString(s, rpc(name, body))

    suspend fun profile(ck: String): Profile = try { rpc("commander_profile", Profile.serializer(), buildJsonObject { put("p_commander", ck) }) } catch (e: CancellationException) { throw e } catch (e: Exception) { Profile(err = true) }
    suspend fun commanders(): List<CmdName> = rpc("commander_list", ListSerializer(CmdName.serializer()))
    suspend fun top(free: List<String>, card: String? = null, limit: Int = 15): List<TopRow> = rpc("top_commanders", ListSerializer(TopRow.serializer()), buildJsonObject { putJsonArray("p_free") { free.forEach { add(it) } }; card?.let { put("p_card", it) }; put("p_limit", limit) })
    suspend fun status(): DataStatus = rpc("data_status", DataStatus.serializer())
    suspend fun deck(id: String): TopDeck = rpc("get_deck", TopDeck.serializer(), buildJsonObject { put("p_id", id) })

    /** Una búsqueda cuyo resultado se guarda para esta sesión: la lista de cartas, de la más jugada a la menos. */
    private suspend fun find(q: String): List<String> {
        pop[q]?.let { return it }
        val l = try { sf.search(q, "&order=edhrec&unique=cards") } catch (e: ScryfallError) { null } ?: return emptyList()
        keep(l.data.map { keyOf(it.name) to infoOf(it) }.filter { (k, _) -> info[k].let { it == null || it.tl.isEmpty() } }.toMap())
        return l.data.map { keyOf(it.name) }.also { pop[q] = it }
    }
    private fun id(ci: String) = ci.lowercase().ifEmpty { "c" }
    private fun cap(usd: Double?) = usd?.let { " usd<=" + ((it * 100).toInt() / 100.0) } ?: ""
    private fun leg(f: Fmt) = if (f.key.isEmpty()) "" else " f:${f.key}"
    /** Cartas más jugadas en esos colores, de la más popular a la menos. Con [max], solo las que cuestan eso o menos. */
    suspend fun popular(ci: String, f: Fmt = COMMANDER, max: Double? = null): List<String> = find("id<=${id(ci)}${leg(f)} -t:basic game:paper" + cap(max))
    /** Cartas que van con esos temas. */
    suspend fun themed(ci: String, themes: List<String>, f: Fmt = COMMANDER, max: Double? = null): List<String> = themes.take(2).flatMap { t -> themeQuery(t).let { q -> if (q.isEmpty()) emptyList() else find("id<=${id(ci)}${leg(f)} -t:basic game:paper $q" + cap(max)) } }.distinct()
    /** Tierras que dan dos o más de esos colores. */
    suspend fun duals(ci: String, f: Fmt = COMMANDER, max: Double? = null): List<String> {
        if (ci.length < 2) return emptyList(); val c = ci.lowercase(); val pairs = c.indices.flatMap { i -> (i + 1 until c.length).map { j -> "id=${c[i]}${c[j]}" } } + (if (c.length > 2) listOf("id=$c") else emptyList())
        return find("t:land -t:basic (${pairs.joinToString(" or ")} or o:\"any color\") id<=$c${leg(f)} game:paper" + cap(max))
    }
    /** Comandantes que tratan de ese tema. */
    suspend fun leaders(theme: String, onCards: (List<SfCard>) -> Unit = {}): List<String> {
        val q = "is:commander f:commander game:paper " + themeQuery(theme); pop[q]?.let { return it }
        val l = sf.search(q, "&order=edhrec&unique=cards") ?: return emptyList(); onCards(l.data)
        keep(l.data.map { keyOf(it.name) to infoOf(it) }.filter { (k, _) -> info[k].let { it == null || it.tl.isEmpty() } }.toMap())
        return l.data.map { keyOf(it.name) }.also { pop[q] = it }
    }

    /** Colecciones donde salió un comandante. */
    suspend fun universes(name: String): List<Universe> { val all = sf.sets(); val l = ArrayList<String>(); sf.prints(name) { p -> l += p.map { it.set } }; return universesOf(all, l) }

    /** Cartas de una colección que caben en esos colores, de la más jugada a la menos. */
    suspend fun pool(u: Universe, ci: String): List<String> {
        val l = sf.searchAll("(${u.codes.joinToString(" or ") { "e:$it" }}) id<=${ci.lowercase().ifEmpty { "c" }} f:commander -t:basic game:paper", "&order=edhrec&unique=cards", 8)
        keep(l.map { keyOf(it.name) to infoOf(it) }.filter { (k, _) -> info[k].let { it == null || it.miss || it.tl.isEmpty() } }.toMap())
        return l.map { keyOf(it.name) }.distinct()
    }

    /** Mazos oficiales: se bajan de la web una vez y se renuevan cada semana. */
    suspend fun precons(): List<PreDeck> = preLock.withLock {
        pre?.let { return it }
        val s = ListSerializer(PreDeck.serializer()); val saved = Files.read("oficiales.json"); val fresh = (Files.read("oficiales-t.txt")?.toLongOrNull() ?: 0) > nowMs() - 7 * 86_400_000L
        val local = suspend { withContext(Dispatchers.Default) { saved?.let { runCatching { json.decodeFromString(s, it) }.getOrNull() } } }
        if (fresh) local()?.let { pre = it; return it }
        val got = try { val r = http.get(WEB + "commander-decks.json"); if (!r.status.isSuccess()) null else r.bodyAsText().let { t -> withContext(Dispatchers.Default) { json.decodeFromString(s, t) }.also { Files.write("oficiales.json", t); Files.write("oficiales-t.txt", nowMs().toString()) } } }
            catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        (got ?: local() ?: throw Exception(tr("No se pudieron cargar los mazos oficiales."))).also { pre = it }
    }
    suspend fun preconsOrNone() = try { precons() } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }

    suspend fun combos(d: Deck): SbResult {
        fun l(cs: List<DeckCard>) = buildJsonArray { cs.forEach { add(buildJsonObject { put("card", it.n.split(" // ")[0]); put("quantity", it.q) }) } }
        val m = d.main(); val body = buildJsonObject { put("commanders", l(m.filter { it.s == "C" })); put("main", l(m.filter { it.s != "C" })) }.toString()
        sb[body]?.let { return it }
        val r = try { http.post("https://backend.commanderspellbook.com/estimate-bracket") { contentType(ContentType.Application.Json); header(HttpHeaders.Accept, "application/json"); setBody(body) } }
            catch (e: CancellationException) { throw e } catch (e: Exception) { throw Exception(tr("No se pudo conectar con Commander Spellbook.")) }
        if (!r.status.isSuccess()) throw Exception(tr("Commander Spellbook respondió {0}.", r.status.value))
        return json.decodeFromString(SbResult.serializer(), r.bodyAsText()).also { sb[body] = it }
    }
}

/** Las cartas que cuentan: sin las "posibles" de Commander. */
fun Deck.main() = cards.filter { !isMaybe(it) }

/** Llave pública de Supabase: solo permite llamar las funciones abiertas a cualquiera. */
internal const val SUPABASE_KEY = "sb_publishable_3qxsewtMv1lzyLNkqdhyVw_qxAIpT6Q"
