package com.mazoteca.app.data

import kotlinx.serialization.json.*
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/* ---------- cambios de varias cartas a la vez ---------- */

/** Agrega varias cartas a un deck. Si está armado, las que estén libres entran directo. */
fun Store.addAll(id: String, add: List<DeckCard>): Store {
    val d = decks[id] ?: return this
    val m = LinkedHashMap<String, DeckCard>()
    for (c in d.cards + add) { val k = keyOf(c.n) + "|" + c.s; m[k] = m[k]?.let { it.copy(q = it.q + c.q) } ?: c }
    var nd = d.copy(cards = m.values.toList())
    if (d.built) {
        val x = Index(this); val need = needOf(nd); val al = nd.alloc.toMutableMap(); val taken = HashMap<String, Int>()
        for (c in add) { if (nd.isMaybe(c)) continue; val k = keyOf(c.n); val t = minOf(c.q, x.free(k) - (taken[k] ?: 0), (need[k]?.q ?: 0) - (al[k] ?: 0)); if (t > 0) { taken[k] = (taken[k] ?: 0) + t; al[k] = (al[k] ?: 0) + t } }
        nd = nd.copy(alloc = al)
    }
    return copy(decks = decks + (id to nd)).reconcile()
}
fun Deck.picked(sel: Set<String>) = cards.filter { keyOf(it.n) + "|" + it.s in sel }
fun Store.dropAll(id: String, sel: Set<String>): Store { val d = decks[id] ?: return this; return copy(decks = decks + (id to d.copy(cards = d.cards.filter { keyOf(it.n) + "|" + it.s !in sel }))).reconcile() }
fun Store.moveAll(from: String, to: String, sel: Set<String>, sec: String): Store { val cs = decks[from]?.picked(sel) ?: return this; return dropAll(from, sel).addAll(to, cs.map { it.copy(s = sec) }) }

/** La que sale se queda en posibles cartas. */
fun Store.swap(id: String, out: String, inName: String): Store {
    val d = decks[id] ?: return this; val o = d.cards.firstOrNull { keyOf(it.n) == out && it.s == "" } ?: return this
    return moveInDeck(id, o.n, "", "S", 1).takeFromDeck(id, inName, 1, "S").addToDeck(id, inName, 1, "")
}

/** Cambia [q] copias de una carta por otra. Con comandante, la que sale se queda en posibles cartas. */
fun Store.replaceIn(id: String, out: String, inName: String, q: Int): Store {
    val d = decks[id] ?: return this; val o = d.cards.firstOrNull { keyOf(it.n) == out && it.s == "" } ?: return this; val n = minOf(q, o.q)
    return (if (d.f.hasLead && out !in BASIC) moveInDeck(id, o.n, "", "S", n) else takeFromDeck(id, o.n, n, "")).takeFromDeck(id, inName, n, "S").addToDeck(id, inName, n, "")
}
/** Los decks donde está una carta, máximo [max] para que la lista no crezca sin fin. */
fun deckNames(l: List<Use>, max: Int = 3) = l.take(max).joinToString { it.deck.name } + if (l.size > max) tr(" y {0} más", l.size - max) else ""

/** Lo que un deck tendría que tomar de otros decks armados, y lo que no hay. */
data class Take(val k: String, val from: Deck, val q: Int)
data class BuildPlan(val ready: Int, val total: Int, val take: List<Take>, val miss: List<Pair<String, Int>>)
fun Index.plan(d: Deck): BuildPlan {
    var ok = 0; var total = 0; val take = mutableListOf<Take>(); val miss = mutableListOf<Pair<String, Int>>()
    for ((k, v) in needs[d.id].orEmpty()) {
        total += v.q; val h = if (d.built) d.alloc[k] ?: 0 else 0; var r = v.q - h; val f = minOf(r, maxOf(0, free(k))); ok += h + f; r -= f
        for (u in used[k].orEmpty()) { if (r <= 0) break; if (u.deck.id == d.id) continue; val t = minOf(r, u.q); take += Take(k, u.deck, t); r -= t }
        if (r > 0) miss += k to r
    }
    return BuildPlan(ok, total, take, miss)
}
fun Store.release(take: List<Take>): Store {
    val ds = decks.toMutableMap()
    for (t in take) { val d = ds[t.from.id] ?: continue; val left = (d.alloc[t.k] ?: 0) - t.q; ds[t.from.id] = d.copy(alloc = if (left > 0) d.alloc + (t.k to left) else d.alloc - t.k) }
    return copy(decks = ds)
}
/** Ya tengo estas cartas: las suma a la colección y, si el deck está armado, las mete. [l] es nombre y copias. */
fun Store.haveCards(id: String, l: List<Pair<String, Int>>): Store {
    val s = addCards(l.map { (n, q) -> Card(n, q = q) }); val d = s.decks[id] ?: return s; if (!d.built) return s
    val x = Index(s); val al = d.alloc.toMutableMap()
    for ((n, q) in l) { val k = keyOf(n); val t = minOf(q, x.free(k), (x.needs[id]?.get(k)?.q ?: 0) - (al[k] ?: 0)); if (t > 0) al[k] = (al[k] ?: 0) + t }
    return s.copy(decks = s.decks + (id to d.copy(alloc = al)))
}
/** Mete una copia al deck: libre, o la trae de otro deck. */
fun Store.putCard(id: String, k: String, source: String? = null): Store {
    val x = Index(this); val from = if (source == null && x.free(k) > 0) null else x.used[k].orEmpty().filter { it.deck.id != id }.let { l -> l.firstOrNull { it.deck.id == source } ?: l.firstOrNull() }?.deck ?: return this
    val s = if (from != null) release(listOf(Take(k, from, 1))) else this; val d = s.decks[id] ?: return this
    return s.copy(decks = s.decks + (id to d.copy(alloc = d.alloc + (k to (d.alloc[k] ?: 0) + 1)))).reconcile()
}
fun Store.renameCard(k: String, name: String): Store { val old = cards.filterValues { keyOf(it.n) == k }; return copy(cards = cards - old.keys).addCards(old.values.map { it.copy(n = name) }) }
fun Store.addProposal(p: Proposal, id: String) = putDeck(p.deck(id, decks.size % DECK_COLORS.size))

/* ---------- CSV de ManaBox, Moxfield o Archidekt ---------- */
data class Csv(val cards: List<Card>, val decks: Map<String, List<DeckCard>>, val lists: Int)

fun looksCsv(t: String) = t.trimStart('\uFEFF', ' ', '\n').lineSequence().first().lowercase().let { h -> h.startsWith("sep=") || (h.count { it == ',' || it == ';' || it == '\t' } >= 2 && Regex("\\b(name|card)\\b").containsMatchIn(h)) }

fun parseCsv(text: String): Csv {
    val t = text.removePrefix("\uFEFF").replace(Regex("^sep=.\\r?\\n", RegexOption.IGNORE_CASE), "")
    val head = t.lineSequence().first(); val sep = listOf(',', ';', '\t').maxBy { s -> head.count { it == s } }
    val rows = mutableListOf<List<String>>(); var row = mutableListOf<String>(); val c = StringBuilder(); var q = false; var i = 0
    fun cell() { row.add(c.toString().removeSuffix("\r")); c.clear() }
    while (i < t.length) { val h = t[i]
        if (q) { if (h == '"') { if (t.getOrNull(i + 1) == '"') { c.append('"'); i++ } else q = false } else c.append(h) }
        else if (h == '"' && c.isEmpty()) q = true else if (h == sep) cell() else if (h == '\n') { cell(); rows += row; row = mutableListOf() } else c.append(h)
        i++ }
    if (c.isNotEmpty() || row.isNotEmpty()) { cell(); rows += row }
    val hs = rows.firstOrNull().orEmpty().map { it.trim().lowercase() }; fun at(vararg n: String) = n.map { hs.indexOf(it) }.firstOrNull { it >= 0 } ?: -1
    val iN = at("name", "card name", "card"); val iQ = at("quantity", "count", "qty", "amount"); val iS = at("set code", "edition code", "set", "edition"); val iSn = at("set name", "edition name"); val iC = at("collector number", "card number")
    val iF = at("foil", "finish", "printing"); val iB = at("binder name"); val iT = at("binder type"); val iL = at("language"); val iK = at("condition")
    if (iN < 0) throw Exception(tr("No encontré la columna del nombre (Name). Revisa que sea la exportación CSV de tu colección."))
    val cards = mutableListOf<Card>(); val decks = LinkedHashMap<String, MutableList<DeckCard>>(); var lists = 0
    for (r in rows.drop(1)) { fun g(k: Int) = r.getOrNull(k)?.trim() ?: ""
        val n = g(iN); val qy = if (iQ < 0) 1 else g(iQ).toIntOrNull() ?: 1; if (n.isEmpty() || qy <= 0) continue
        val type = g(iT).lowercase(); if (type == "list") { lists += qy; continue }
        val f = g(iF).lowercase(); val lang = g(iL).lowercase().replace("zh_cn", "zhs").replace("zh_tw", "zht").takeIf { l -> LANGS.any { it.first == l } }
        val cond = when (g(iK).lowercase().replace('_', ' ')) { "mint", "near mint", "nm" -> "NM"; "excellent", "good", "light played", "lightly played", "lp" -> "LP"; "played", "moderately played", "mp" -> "MP"; "heavily played", "hp" -> "HP"; "poor", "damaged", "dmg" -> "DMG"; else -> null }
        cards += Card(n, g(iS).uppercase(), g(iSn), g(iC), if ("etched" in f) "etched" else if (f in setOf("foil", "true", "yes", "1")) "foil" else "", qy, lang, cond)
        if (type == "deck") decks.getOrPut(g(iB).ifEmpty { tr("Deck sin nombre") }) { mutableListOf() } += DeckCard(n, qy) }
    return Csv(cards, decks, lists)
}

/** Suma o reemplaza la colección. Los decks de ManaBox se crean armados si no existe uno con ese nombre. */
fun Store.importCsv(c: Csv, replace: Boolean, withDecks: Boolean): Store {
    val m = LinkedHashMap(if (replace) emptyMap() else cards)
    for (k in c.cards) { val ex = (k.lang ?: "en") != "en" || (k.cond ?: "NM") != "NM"; val z = k.copy(lang = if (ex) k.lang ?: "en" else null, cond = if (ex) k.cond ?: "NM" else null); val id = cardId(z); m[id] = m[id]?.let { it.copy(q = it.q + z.q) } ?: z }
    var s = copy(cards = m).reconcile()
    if (withDecks) for ((n, cs) in c.decks) if (s.decks.values.none { it.name.equals(n, true) }) { val id = newId(); s = s.addProposal(Proposal(n.take(80), cs, ""), id).build(id) }
    return s
}

/* ---------- compartir por enlace: la lista va comprimida dentro del enlace, sin servidor ---------- */
expect fun deflate(b: ByteArray): ByteArray
/** null si no se puede leer o pasa de [max] bytes. */
expect fun inflate(b: ByteArray, max: Int = 200_000): ByteArray?

@OptIn(ExperimentalEncodingApi::class) private val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)
@OptIn(ExperimentalEncodingApi::class)
fun shareLink(d: Deck): String {
    val j = buildJsonObject { put("v", 1); put("n", d.name); put("f", d.fmt); putJsonArray("c") { d.cards.forEach { c -> addJsonArray { add(c.q); add(c.n); if (c.s.isNotEmpty()) add(c.s) } } } }.toString()
    return WEB + "#d=z" + b64.encode(deflate(j.encodeToByteArray())).trimEnd('=')
}
@OptIn(ExperimentalEncodingApi::class)
fun readShare(link: String): Proposal? = runCatching {
    val t = Regex("#d=([zj])([A-Za-z0-9_-]+)").find(link) ?: return null
    val raw = b64.decode(t.groupValues[2]); val j = json.parseToJsonElement((if (t.groupValues[1] == "z") inflate(raw)!! else raw).decodeToString()).jsonObject
    val cards = j["c"]!!.jsonArray.take(500).mapNotNull { e -> (e as? JsonArray)?.let { a -> DeckCard(a[1].jsonPrimitive.content.take(150), (a[0].jsonPrimitive.intOrNull ?: 1).coerceIn(1, 99), a.getOrNull(2)?.jsonPrimitive?.content?.takeIf { it == "C" || it == "S" } ?: "") } }
    if (cards.isEmpty()) return null
    val fmt = j["f"]?.jsonPrimitive?.content?.takeIf { it in FORMATS } ?: "Commander"
    Proposal((j["n"]?.jsonPrimitive?.content ?: tr("Deck compartido")).take(80), cards, tr("Deck compartido contigo. Revisa qué cartas tienes y guárdalo si te gusta."), fmt = fmt)
}.getOrNull()
