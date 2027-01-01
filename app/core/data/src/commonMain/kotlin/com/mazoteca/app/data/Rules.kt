package com.mazoteca.app.data

/** Las mismas reglas de la web: libres, en uso, choques, faltantes y dobles. */
data class Need(val n: String, var q: Int)
data class Use(val deck: Deck, val q: Int)
data class Demand(val k: String, var sum: Int = 0, var max: Int = 0, val by: MutableList<Pair<Deck, Int>> = mutableListOf())
data class DeckStat(val total: Int, val have: Int, val free: Int, val busy: Int, val miss: Int)
data class Lack(val k: String, val lack: Int, val by: List<Pair<Deck, Int>>)
data class Spare(val k: String, val own: Int, val ask: Int, val spare: Int)

/** En los formatos con comandante, el side deck son "posibles cartas": no cuentan ni apartan copias (igual que en la web). */
fun Deck.isMaybe(c: DeckCard) = c.s == "S" && f.hasLead

fun needOf(d: Deck): LinkedHashMap<String, Need> {
    val m = LinkedHashMap<String, Need>()
    for (c in d.cards) { if (d.isMaybe(c)) continue; val k = keyOf(c.n); val o = m[k]; if (o != null) o.q += c.q else m[k] = Need(c.n, c.q) }
    return m
}

class Index(val store: Store) {
    val own = HashMap<String, Int>()
    val name = HashMap<String, String>()
    val used = HashMap<String, MutableList<Use>>()
    val prints = LinkedHashMap<String, MutableList<Pair<String, Card>>>()
    val needs = HashMap<String, LinkedHashMap<String, Need>>()
    val decks: List<Deck>

    init {
        for ((id, c) in store.cards) {
            val k = keyOf(c.n)
            own[k] = (own[k] ?: 0) + c.q; name[k] = c.n
            prints.getOrPut(k) { mutableListOf() }.add(id to c)
        }
        decks = store.decks.values.sortedWith(compareByDescending<Deck> { it.built }.thenBy { it.name.lowercase() })
        for (d in decks) {
            val nd = needOf(d); needs[d.id] = nd
            for ((k, v) in nd) if (k !in name) name[k] = v.n
            if (d.built) for ((k, v) in d.alloc) used.getOrPut(k) { mutableListOf() }.add(Use(d, v))
        }
    }

    fun inUse(k: String) = used[k]?.sumOf { it.q } ?: 0
    fun free(k: String) = (own[k] ?: 0) - inUse(k)
    fun nameOf(k: String) = name[k] ?: k

    fun stat(d: Deck): DeckStat {
        var total = 0; var have = 0; var free = 0; var busy = 0; var miss = 0
        for ((k, v) in needs[d.id] ?: needOf(d)) {
            total += v.q
            val h = if (d.built) d.alloc[k] ?: 0 else 0
            have += h
            val r = v.q - h
            val f = minOf(r, maxOf(0, free(k))); free += f
            val o = minOf(r - f, maxOf(0, inUse(k) - h)); busy += o
            miss += r - f - o
        }
        return DeckStat(total, have, free, busy, miss)
    }

    fun demand(ids: Set<String>? = null): List<Demand> {
        val m = LinkedHashMap<String, Demand>()
        for (d in decks) if (ids == null || d.id in ids) for ((k, v) in needs[d.id]!!) {
            val o = m.getOrPut(k) { Demand(k) }
            o.sum += v.q; o.max = maxOf(o.max, v.q); o.by.add(d to v.q)
        }
        return m.values.toList()
    }

    fun clashes(ids: Set<String>? = null) = demand(ids).filter { val o = own[it.k] ?: 0; it.by.size > 1 && o > 0 && it.sum > o }
        .sortedWith(compareByDescending<Demand> { it.sum - (own[it.k] ?: 0) }.thenBy { it.k })

    fun missing(all: Boolean) = demand().map { Lack(it.k, (if (all) it.sum else it.max) - (own[it.k] ?: 0), it.by) }
        .filter { it.lack > 0 }.sortedWith(compareByDescending<Lack> { it.by.size }.thenBy { it.k })

    fun doubles(): List<Spare> {
        val dm = demand().associate { it.k to it.sum }
        return own.filter { (k, o) -> o > 1 && k !in BASIC }.map { (k, o) -> Spare(k, o, dm[k] ?: 0, maxOf(0, o - maxOf(1, dm[k] ?: 0))) }
            .sortedWith(compareByDescending<Spare> { it.spare }.thenByDescending { it.own }.thenBy { it.k })
    }

    /** El grupo más grande de decks que pueden estar armados a la vez sin choques. */
    fun bestCombo(): List<String> {
        val ds = decks.take(16)
        val cl = clashes(ds.map { it.id }.toSet())
        val left = cl.map { own[it.k] ?: 0 }.toIntArray()
        val w = ds.map { d -> cl.map { c -> minOf(c.by.firstOrNull { it.first.id == d.id }?.second ?: 0, own[c.k] ?: 0) } }
        var best = listOf<String>()
        val cur = ArrayList<String>()
        fun go(i: Int) {
            if (cur.size + ds.size - i <= best.size) return
            if (i == ds.size) { best = cur.toList(); return }
            if (w[i].withIndex().all { (j, x) -> x <= left[j] }) {
                w[i].forEachIndexed { j, x -> left[j] -= x }; cur.add(ds[i].id); go(i + 1); cur.removeAt(cur.size - 1)
                w[i].forEachIndexed { j, x -> left[j] += x }
            }
            go(i + 1)
        }
        go(0)
        return best
    }
}

/* ---------- cambios: siempre devuelven una Store nueva ---------- */

fun Store.addCard(c: Card): Store = addCards(listOf(c))

/** Agrega muchas de una vez: las reglas de los decks se revisan al final y no carta por carta. */
fun Store.addCards(l: List<Card>): Store { val m = LinkedHashMap(cards); for (c in l) m.put(c); return copy(cards = m).reconcile() }

private fun MutableMap<String, Card>.put(c: Card) {
    val id = cardId(c)
    val ex = (c.lang != null && c.lang != "en") || (c.cond != null && c.cond != "NM")
    val cur = this[id]
    val nc = if (cur != null) cur.copy(q = cur.q + c.q) else c.copy(s = c.s.uppercase(), lang = if (ex) c.lang ?: "en" else null, cond = if (ex) c.cond ?: "NM" else null)
    this[id] = nc
}

fun Store.setQty(id: String, q: Int): Store {
    val c = cards[id] ?: return this
    return (if (q <= 0) copy(cards = cards - id) else copy(cards = cards + (id to c.copy(q = q)))).reconcile()
}

fun Store.removeCards(ids: Collection<String>) = copy(cards = cards - ids.toSet()).reconcile()

fun Store.replaceCard(id: String, c: Card): Store = copy(cards = cards - id).addCard(c)

/** Nadie usa más copias de las que existen ni de las que pide su lista. */
fun Store.reconcile(): Store {
    var ds = decks.mapValues { (_, d0) ->
        val cmds = d0.cards.filter { it.s == "C" }
        val d = if (cmds.size > 2) d0.copy(cards = d0.cards.map { if (it.s == "C" && it !== cmds[0]) it.copy(s = "") else it }) else d0
        if (!d.built) d.copy(alloc = emptyMap()) else {
            val nd = needOf(d)
            d.copy(alloc = d.alloc.mapValues { (k, v) -> minOf(v, nd[k]?.q ?: 0) }.filterValues { it > 0 })
        }
    }
    val x = Index(copy(decks = ds))
    val alloc = ds.mapValues { it.value.alloc.toMutableMap() }
    for ((k, us) in x.used) {
        var over = x.inUse(k) - (x.own[k] ?: 0)
        for (u in us.reversed()) {
            if (over <= 0) break
            val m = alloc[u.deck.id]!!
            val t = minOf(over, m[k] ?: 0)
            m[k] = (m[k] ?: 0) - t; if ((m[k] ?: 0) <= 0) m.remove(k)
            over -= t
        }
    }
    ds = ds.mapValues { (id, d) -> d.copy(alloc = alloc[id]!!.toMap()) }
    return copy(decks = ds)
}

/** Arma un deck tomando solo copias libres. */
fun Store.build(id: String): Store {
    val d0 = decks[id] ?: return this
    var s = copy(decks = decks + (id to d0.copy(built = true)))
    val x = Index(s)
    val d = s.decks[id]!!
    val a = d.alloc.toMutableMap()
    for ((k, v) in x.needs[id]!!) {
        val h = a[k] ?: 0
        val t = minOf(v.q - h, x.free(k))
        if (t > 0) a[k] = h + t
    }
    s = s.copy(decks = s.decks + (id to d.copy(alloc = a)))
    return s
}

fun Store.unbuild(id: String): Store {
    val d = decks[id] ?: return this
    return copy(decks = decks + (id to d.copy(built = false, alloc = emptyMap())))
}

/** Agrega copias a la lista de un deck. Si está armado y la carta está libre, entra directo. */
fun Store.addToDeck(id: String, name: String, q: Int, sec: String = ""): Store {
    val d = decks[id] ?: return this
    val k = keyOf(name)
    val i = d.cards.indexOfFirst { keyOf(it.n) == k && it.s == sec }
    val cards = if (i >= 0) d.cards.mapIndexed { j, c -> if (j == i) c.copy(q = c.q + q) else c } else d.cards + DeckCard(name, q, sec)
    val nd = d.copy(cards = cards)
    var s = copy(decks = decks + (id to nd))
    if (d.built && !nd.isMaybe(DeckCard(name, 1, sec))) {
        val t = minOf(q, Index(s).free(k))
        if (t > 0) s = s.copy(decks = s.decks + (id to nd.copy(alloc = nd.alloc + (k to (nd.alloc[k] ?: 0) + t))))
    }
    return s.reconcile()
}

fun Store.takeFromDeck(id: String, name: String, q: Int, sec: String = ""): Store {
    val d = decks[id] ?: return this
    val k = keyOf(name)
    return copy(decks = decks + (id to d.copy(cards = d.cards.mapNotNull { c -> if (keyOf(c.n) == k && c.s == sec) c.copy(q = c.q - q).takeIf { it.q > 0 } else c }))).reconcile()
}

/** Pasa copias de una sección a otra: "" deck, "S" posibles o side, "C" comandante. */
fun Store.moveInDeck(id: String, name: String, from: String, to: String, q: Int): Store {
    val d = decks[id] ?: return this
    val k = keyOf(name)
    val n = minOf(q, d.cards.firstOrNull { keyOf(it.n) == k && it.s == from }?.q ?: return this)
    var s = this
    // caben 2 comandantes (Partner, Background); si ya hay 2, el anterior regresa al deck
    if (to == "C") d.cards.filter { it.s == "C" }.let { cs -> if (cs.size >= 2) s = s.moveInDeck(id, cs[0].n, "C", "", cs[0].q) }
    val cards = s.decks[id]!!.cards.mapNotNull { c -> if (keyOf(c.n) == k && c.s == from) c.copy(q = c.q - n).takeIf { it.q > 0 } else c }
    return s.copy(decks = s.decks + (id to s.decks[id]!!.copy(cards = cards))).addToDeck(id, name, n, to)
}

/** Pone una carta como comandante; si ya está en el deck, la mueve en vez de duplicarla. */
fun Store.setCommander(id: String, name: String): Store {
    val d = decks[id] ?: return this
    val k = keyOf(name)
    if (d.cards.any { keyOf(it.n) == k && it.s == "C" }) return this
    val from = d.cards.firstOrNull { keyOf(it.n) == k }
    if (from != null) return moveInDeck(id, name, from.s, "C", 1)
    val cs = d.cards.filter { it.s == "C" }
    return (if (cs.size >= 2) moveInDeck(id, cs[0].n, "C", "", cs[0].q) else this).addToDeck(id, name, 1, "C")
}

fun Store.putDeck(d: Deck) = copy(decks = decks + (d.id to d)).reconcile()
fun Store.deleteDeck(id: String) = copy(decks = decks - id)

/* ---------- importar listas de texto (ManaBox, Moxfield, Archidekt) ---------- */

data class Parsed(val name: String, val cards: List<ParsedCard>)
data class ParsedCard(val n: String, var q: Int, val sec: String, val set: String, val num: String, val f: String)

private val HEADERS = Regex("^(about|deck|mainboard|main|commanders?|comandante|companion|sideboard|maybeboard|considering|tokens?|(average )?decklist|creatures?|instants?|sorcer(y|ies)|artifacts?|enchantments?|planeswalkers?|battles?|lands?)$")

fun parseList(text: String, all: Boolean = false): Parsed {
    val out = LinkedHashMap<String, ParsedCard>()
    var sec = ""; var skip = false; var about = false; var name = ""; var pend = 0
    for (raw in text.split(Regex("\\r?\\n"))) {
        var l = raw.trim().replace(Regex("^[-•·]\\s+"), "")
        if (l.isEmpty()) { if (sec == "C") sec = ""; continue }
        val h = l.replace(Regex("^(//|#)\\s*"), "").replace(Regex("[:\\s]*(\\(\\d+\\))?:?$"), "").lowercase()
        if (HEADERS.matches(h)) {
            about = h == "about"; skip = !all && Regex("^token").containsMatchIn(h)
            sec = if (Regex("^com(mander|andante)").containsMatchIn(h)) "C" else if (Regex("^(sideboard|maybe|consider)").containsMatchIn(h)) "S" else ""
            continue
        }
        if (about) { Regex("^name\\s+(.+)", RegexOption.IGNORE_CASE).find(l)?.let { name = it.groupValues[1] }; continue }
        if (l.startsWith("//") || l.startsWith("#") || skip) continue
        if (Regex("^\\d+x?$", RegexOption.IGNORE_CASE).matches(l)) { pend = l.filter { it.isDigit() }.toInt(); continue }
        if (pend > 0) { if (!l[0].isDigit()) l = "$pend $l"; pend = 0 }
        var s = sec
        if (Regex("^SB:\\s*", RegexOption.IGNORE_CASE).containsMatchIn(l)) { s = "S"; l = l.replace(Regex("^SB:\\s*", RegexOption.IGNORE_CASE), "") }
        Regex("^(\\D.*?)\\s+x\\s?(\\d+)$", RegexOption.IGNORE_CASE).find(l)?.let { l = it.groupValues[2] + " " + it.groupValues[1] }
        val m = Regex("^(\\d+)\\s*x?\\s+(.+)$", RegexOption.IGNORE_CASE).find(l)
        var n = m?.groupValues?.get(2) ?: l
        var set = ""; var num = ""
        val f = when { Regex("\\*F\\*", RegexOption.IGNORE_CASE).containsMatchIn(n) -> "foil"; Regex("\\*E\\*", RegexOption.IGNORE_CASE).containsMatchIn(n) -> "etched"; else -> "" }
        n = n.replace(Regex("\\s*\\*[A-Z]+\\*", RegexOption.IGNORE_CASE), "").replace(Regex("\\s+[\\[^#].*$"), "")
        Regex("^(.*?)\\s+\\(([A-Za-z0-9_]{2,8})\\)\\s*(\\S+)?\\s*$").find(n)?.let { n = it.groupValues[1]; set = it.groupValues[2]; num = it.groupValues[3] }
        n = n.trim()
        val qy = m?.groupValues?.get(1)?.toIntOrNull()?.coerceAtMost(9999) ?: 1
        if (n.isEmpty() || qy <= 0) continue
        val id = keyOf(n) + if (all) listOf("", set.uppercase(), num, f).joinToString("|") else s
        val o = out[id]
        if (o != null) o.q += qy else out[id] = ParsedCard(n, qy, s, set, num, f)
    }
    val cards = out.values.toList()
    // Si se marcaron más de 2 comandantes (faltaba la línea "Deck"), solo el primero lo es.
    val cmds = cards.filter { it.sec == "C" }
    return Parsed(name, if (cmds.size > 2) cards.map { if (it.sec == "C" && it !== cmds[0]) it.copy(sec = "") else it } else cards)
}

fun deckText(d: Deck): String {
    val cmd = d.cards.filter { it.s == "C" }; val main = d.cards.filter { it.s == "" }; val side = d.cards.filter { it.s == "S" }
    val b = StringBuilder()
    if (cmd.isNotEmpty()) { b.append("Commander\n"); cmd.forEach { b.append("${it.q} ${it.n}\n") }; b.append("\nDeck\n") }
    main.forEach { b.append("${it.q} ${it.n}\n") }
    if (side.isNotEmpty()) { b.append("\nSideboard\n"); side.forEach { b.append("${it.q} ${it.n}\n") } }
    return b.toString().trimEnd()
}

fun deckCsv(d: Deck, x: Index): String {
    fun q(v: String) = if (v.any { it == ',' || it == '"' || it == '\n' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
    val rows = mutableListOf(listOf("Count", "Name", "Edition", "Collector Number", "Foil", "Board"))
    for (c in d.cards) {
        val p = x.prints[keyOf(c.n)]?.firstOrNull()?.second
        rows += listOf(c.q.toString(), c.n, p?.s?.lowercase() ?: "", p?.c ?: "", if (p?.f?.isNotEmpty() == true) "foil" else "", when (c.s) { "C" -> "commander"; "S" -> "sideboard"; else -> "main" })
    }
    return rows.joinToString("\r\n") { r -> r.joinToString(",") { q(it) } } + "\r\n"
}
