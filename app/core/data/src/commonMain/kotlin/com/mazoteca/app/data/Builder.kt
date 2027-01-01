package com.mazoteca.app.data

import kotlin.math.roundToInt

/* Arma mazos combinando lo que tienes con lo que conviene, sin pasarse del presupuesto. */

private val BASE = linkedMapOf('W' to "Plains", 'U' to "Island", 'B' to "Swamp", 'R' to "Mountain", 'G' to "Forest")
private val CORE = listOf("Sol Ring", "Arcane Signet")
/** Qué tanto pesa el precio al elegir. Se prueban todos y se queda el mazo con mejores cartas que quepa en el presupuesto. */
private val THRIFT = listOf(0.0, .02, .05, .1, .2, .4, .8, 1.6)

/** [max] en dólares: null sin límite, 0 solo cartas libres. [price] da el precio en dólares de una carta. */
class Purse(val budget: Budget, val max: Double?, val price: (String) -> Double?) {
    val own get() = max == 0.0
    /** Lo más que se paga por una sola carta, y por una sola tierra, para que una no se coma todo. */
    val perCard get() = max?.let { it * .2 } ?: Double.MAX_VALUE
    val perLand get() = max?.let { it * .04 } ?: Double.MAX_VALUE
}
fun cheapFor(max: Double?) = max?.takeIf { it > 0 }?.let { it / 40 }

private fun basicsFor(ci: String, n: Int, weight: (Char) -> Int): List<DeckCard> {
    if (n <= 0) return emptyList(); val cols = ci.filter { it in BASE }.toList(); if (cols.isEmpty()) return listOf(DeckCard("Wastes", n))
    val wt = cols.map { 1 + weight(it) }; val q = wt.map { (n.toDouble() * it / wt.sum()).toInt() }.toMutableList()
    var i = 0; while (q.sum() < n) { q[i % q.size]++; i++ }
    return cols.mapIndexedNotNull { j, ch -> if (q[j] > 0) DeckCard(BASE[ch]!!, q[j]) else null }
}
/** Lo que costarían las tierras básicas que no tienes. */
private fun basicsCost(x: Index, l: List<DeckCard>, p: Purse) = l.sumOf { c -> keyOf(c.n).let { k -> maxOf(0, c.q - (x.own[k] ?: 0)) * (p.price(k) ?: 0.0) } }
private fun colorsOf(i: Info, ci: String) = if (i.pm.isEmpty()) 0 else i.pm.substringAfter(':').let { m -> if ('*' in m) ci.length else ci.count { it in m } }

/* ---------- con comandante ---------- */

private class Plan(val pick: LinkedHashMap<String, Info>, val must: Set<String>, val gc: Int, val lands: Int, val basics: List<DeckCard>, val spent: Double, val value: Double)

/** Con [only] usa solo esas cartas (las de una colección, [uname]) y tierras básicas. */
fun buildDeck(br: Int, x: Index, f: Fit, only: Set<String>? = null, uname: String = "", purse: Purse = Purse(Budget.Free, null) { null }): Proposal {
    val info = f.info; val c = f.c; val fm = f.fmt; val lim = purse.max; val rules = fm === COMMANDER
    val gcMax = if (rules) listOf(0, 0, 3, 6, 99)[br - 1] else 99; val fastMax = if (rules) listOf(0, 0, 0, 3, 99)[br - 1] else 99
    val oath = fm.lead == Lead.Oath; val room = fm.size - if (oath) 2 else 1
    val landT = if (fm.size == 100) listOf(37, 37, 36, 35, 33)[br - 1] else fm.lands; val spellT = room - landT
    val needs = needFor(fm); if (rules) needs['w'] = if (br == 5) 1 else 3; val wants = needs.toList()
    val ncol = c.ci.length; val capL = minOf(landT - ncol * 3, listOf(14, 8, 16, 25, 29, 31)[ncol.coerceIn(0, 5)] * landT / 37).coerceAtLeast(0)
    fun cost(k: String) = if ((x.own[k] ?: 0) > 0) 0.0 else purse.price(k)
    fun ok(k: String) = f.legal(k) && !(rules && br <= 4 && k in LAND_WIPE) && (only == null || k in only) && (!purse.own || x.free(k) > 0) &&
        (lim == null || lim == 0.0 || cost(k).let { it != null && it <= if (info[k]!!.l) purse.perLand else purse.perCard })
    val sc = HashMap<String, Double>()
    fun score(k: String) = sc.getOrPut(k) { val i = info[k]!!; f.score(k) + (if (i.cr) .2 else 0.0) - i.cmc * .05 + (if (x.free(k) > 0) .45 else if ((x.own[k] ?: 0) > 0) .1 else 0.0) +
        if (i.l) maxOf(0, colorsOf(i, c.ci) - 1) * .5 - (if (i.et) .15 else 0.0) else 0.0 }
    val pool = (x.freeKeys() + f.pct.keys + f.official + f.classic + f.pop + f.themed + f.duals + CORE.map { keyOf(it) } + "command tower").distinct().filter(::ok)
    val lead = cost(f.ck)?.takeIf { lim != null && !purse.own } ?: 0.0
    val reserve = if (lim == null || purse.own) 0.0 else basicsCost(x, basicsFor(c.ci, landT - capL / 2) { 1 }, purse) * 1.3

    fun plan(thrift: Double): Plan {
        var gc = 0; var fast = 0; var xt = 0; var spells = 0; var landN = 0; var big = 0; var spent = lead + reserve; var value = 0.0; val roles = HashMap<Char, Int>()
        val pick = LinkedHashMap<String, Info>(); val must = LinkedHashSet<String>()
        fun take(k: String, force: Boolean = false): Boolean {
            if (k in pick || !ok(k)) return false
            val i = info[k]!!; val g = rules && k in GAME_CHANGERS; val q = rules && k in FAST; val p = cost(k) ?: 0.0
            if (lim != null && p > 0 && spent + p > lim) return false
            if (g && (gc >= gcMax || q && fast >= fastMax)) return false
            if (rules && i.x && br <= 3 && xt >= 1) return false
            if (!force && !i.l && i.cmc >= 6 && big >= spellT / 7) return false
            if (g) gc++; if (q) fast++; if (i.x) xt++; if (i.l) landN++ else { spells++; if (i.cmc >= 6) big++ }
            spent += p; value += score(k); i.r.forEach { roles[it] = (roles[it] ?: 0) + 1 }; pick[k] = i; return true
        }
        val order = pool.sortedWith(compareByDescending<String> { score(it) - thrift * (cost(it) ?: 0.0) }.thenBy { it }); val (lands, cards) = order.partition { info[it]!!.l }
        // 1. Imprescindibles: las que llevan casi todos los mazos de torneo y las básicas de cualquier deck, si caben en el presupuesto
        fun fits(k: String) = lim == null || (cost(k) ?: 99.0) <= lim * .08
        if (f.prof.decks >= 5) for (p in f.prof.cards) if (p.p >= .6 && ok(p.k) && fits(p.k) && take(p.k, true)) must += p.k
        for (n in CORE + if (ncol > 1) listOf("Command Tower") else emptyList()) keyOf(n).let { k -> if (ok(k) && fits(k) && take(k, true)) must += k }
        // 2. Lo que todo mazo necesita; 3. lo que mejor va, tuyo o no
        for ((r, q) in wants) for (k in cards) { if ((roles[r] ?: 0) >= q || spells >= spellT) break; if (r in info[k]!!.r) take(k) }
        for (k in cards) { if (spells >= spellT) break; take(k) }
        for (k in lands) { if (landN >= capL) break; if (info[k]!!.let { colorsOf(it, c.ci) > 1 || score(k) >= .6 }) take(k) }
        val basics = basicsFor(c.ci, room - pick.size) { ch -> pick.values.sumOf { i -> if (i.l) 0 else i.mc.count { it == ch } } }
        for ((r, q) in wants) value -= maxOf(0, q - (roles[r] ?: 0)) * .6
        value -= maxOf(0, spellT - spells) * 1.0
        return Plan(pick, must, gc, landN + basics.sumOf { it.q }, basics, spent - reserve + basicsCost(x, basics, purse), value)
    }
    val best = (if (lim == null || purse.own) listOf(plan(0.0)) else THRIFT.map { plan(it) }.let { l -> l.filter { it.spent <= lim + .001 }.ifEmpty { l.takeLast(1) } }).maxBy { it.value }
    val pick = best.pick; val keys = pick.keys; val sug = keys.filter { x.free(it) <= 0 && it !in best.must }.toSet()
    // el hechizo insignia: el instantáneo o conjuro que mejor va
    val sign = if (oath) keys.firstOrNull { k -> info[k]!!.ty.let { it == "Instant" || it == "Sorcery" } } else null
    val cards = mutableListOf(DeckCard(c.n, 1, "C")); for ((k, i) in pick) cards += DeckCard(x.name[k] ?: i.n, 1, if (k == sign) "C" else ""); cards += best.basics
    val short = fm.size - cards.sumOf { it.q }; if (short > 0) cards += basicsFor(c.ci, short) { 1 }
    val buy = keys.count { (x.own[it] ?: 0) == 0 }; val busy = keys.count { (x.own[it] ?: 0) > 0 && x.free(it) <= 0 }; val extra = best.lands - landT
    val notes = listOfNotNull(
        if (only != null) tr("Solo lleva cartas que salieron en {0}, más tierras básicas.", uname) else null,
        if (f.themes.isNotEmpty()) tr("Tema: {0}. Lleva {1} que van con él.", f.themes.take(3).joinToString { themeName(it) }, plural(keys.count { f.syn(it) > .3 }, tr("carta"), tr("cartas"))) else null,
        tr("Usa {0}. De las demás: {1} por conseguir y {2} en otro deck.", plural(keys.count { x.free(it) > 0 }, tr("carta libre tuya"), tr("cartas libres tuyas")), buy, busy),
        if (rules && f.prof.decks >= 5) tr("Las imprescindibles salen de {0} decks de torneo con este comandante.", f.prof.decks) else if (rules) tr("Este comandante tiene {0} decks de torneo, así que las sugerencias vienen de su tema, sus decks oficiales y las cartas más jugadas en sus colores.", f.prof.decks) else null,
        if (lim != null && lead > lim) tr("Tan solo el comandante cuesta más que tu presupuesto.") else null,
        if (extra > 0) tr("Lleva {0} tierras de más porque no hubo suficientes cartas para completar.", extra) else null, if (rules && br <= 3) tr("Revisa que no haya combos de dos cartas.") else null, if (f.prof.err) tr("No se pudo consultar el servidor de decks de torneo.") else null)
    val from = if (rules) tr("Bracket {0} ({1}). {2}. {3} tierras.", br, BRACKETS[br - 1].first, if (best.gc > 0) plural(best.gc, "Game Changer", "Game Changers") else tr("Sin Game Changers"), best.lands) else tr("{0}. {1} tierras.", fm.id, best.lands)
    return Proposal(c.n.split(",")[0] + if (rules) " B$br" else " " + fm.id, cards, from + budgetNote(purse), notes.joinToString(" "), credit = f.prof.decks > 0, must = best.must, sug = sug, fmt = fm.id, why = keys.associateWith { f.why(it) })
}
private fun budgetNote(p: Purse) = when { p.max == null -> ""; p.own -> " " + tr("Solo con cartas que tienes libres."); else -> " " + tr("Presupuesto: {0}.", p.budget.label.lowercase()) }

/* ---------- sin comandante: 60 o 40 cartas ---------- */

/** El ritmo del mazo: tierras de más o de menos, cuántas cartas por costo (1, 2, 3, 4, 5+), criaturas y removal por cada 60. */
enum class Tempo(private val es: String, private val tip: String, val land: Int, val curve: List<Int>, val creatures: Int, val removal: Int) {
    Fast("Agresivo", "Criaturas baratas y ganar pronto.", -2, listOf(12, 13, 8, 4, 1), 26, 6), Mid("Equilibrado", "Buenas cartas en cada turno.", 0, listOf(6, 11, 9, 6, 4), 20, 8), Slow("Control", "Quitar amenazas y ganar tarde.", 2, listOf(6, 10, 7, 5, 6), 9, 14);
    val label get() = tr(es); val about get() = tr(tip)
}

fun buildSixty(name: String, pace: Tempo, x: Index, f: Fit, purse: Purse, key: String? = null): Proposal {
    val fm = f.fmt; val info = f.info; val ci = f.c.ci; val lim = purse.max; val limited = fm.size == 40; val scale = fm.size / 60.0
    val landT = fm.lands + if (limited) pace.land / 2 else pace.land; val spellT = fm.size - landT
    val curve = pace.curve.map { (it * spellT / pace.curve.sum().toDouble() * 1.3).roundToInt() + 1 }; val creT = (pace.creatures * scale).roundToInt(); val remT = (pace.removal * scale).roundToInt()
    fun own(k: String) = if (purse.own || limited) maxOf(0, x.free(k)) else x.own[k] ?: 0
    fun copies(k: String): Int { val i = info[k]!!; val top = if (i.legal(fm) == Legal.Restricted) 1 else if (limited) 99 else minOf(fm.copies, 4); return minOf(top, if ("Legendary" in i.tl && k != key) 2 else if (i.cmc >= 5) 3 else 4).let { if (purse.own || limited) minOf(it, own(k)) else it } }
    fun price(k: String) = purse.price(k)
    fun ok(k: String) = f.legal(k) && copies(k) > 0 && (lim == null || lim == 0.0 || own(k) >= copies(k) || price(k).let { it != null && it <= if (info[k]!!.l) purse.perLand * 1.5 else purse.perCard })
    val sc = HashMap<String, Double>()
    fun score(k: String) = sc.getOrPut(k) { val i = info[k]!!; f.syn(k) * 1.3 + f.r(k) * .5 + (if (k in f.themed) .3 else 0.0) + minOf(own(k), copies(k)) * .15 + (if (i.r.isNotEmpty()) .25 else 0.0) - (if (pace == Tempo.Fast) i.cmc * .08 else i.cmc * .03) + if (k == key) 9.0 else 0.0 }
    val pool = (x.freeKeys() + f.pop + f.themed + f.duals + listOfNotNull(key)).distinct().filter(::ok)
    val reserve = if (lim == null || purse.own) 0.0 else basicsCost(x, basicsFor(ci, landT) { 1 }, purse)

    class P(val pick: LinkedHashMap<String, Int>, val basics: List<DeckCard>, val spent: Double, val value: Double)
    fun plan(thrift: Double): P {
        val pick = LinkedHashMap<String, Int>(); var spent = reserve; var value = 0.0; var spells = 0; var cre = 0; var rem = 0; val cv = IntArray(5)
        fun take(k: String, strict: Boolean): Boolean {
            if (k in pick) return false; val i = info[k]!!; val slot = (i.cmc.toInt() - 1).coerceIn(0, 4); var n = minOf(copies(k), if (i.l) 4 else spellT - spells)
            if (!i.l && strict) { n = minOf(n, curve[slot] - cv[slot]); if (!i.cr) n = minOf(n, spellT - creT - (spells - cre)) }
            if (lim != null && lim > 0) { val p = price(k) ?: 0.0; while (n > 0 && p * maxOf(0, n - own(k)) + spent > lim) n-- }
            if (n <= 0) return false; spent += (price(k) ?: 0.0) * maxOf(0, n - own(k)); value += score(k) * n; pick[k] = n
            if (!i.l) { spells += n; cv[slot] += n; if (i.cr) cre += n; if ('r' in i.r || 'w' in i.r) rem += n }; return true
        }
        val order = pool.sortedWith(compareByDescending<String> { score(it) - thrift * (if (own(it) >= copies(it)) 0.0 else price(it) ?: 0.0) * 2 }.thenBy { it }); val (lands, cards) = order.partition { info[it]!!.l }
        for (k in cards) { if (rem >= remT) break; if (info[k]!!.r.any { it == 'r' || it == 'w' && pace == Tempo.Slow }) take(k, true) }
        for (k in cards) { if (spells >= spellT) break; take(k, true) }
        for (k in cards) { if (spells >= spellT) break; take(k, false) }
        val capL = if (ci.length < 2) 0 else (landT * if (ci.length == 2) .5 else .7).toInt(); var landN = 0
        for (k in lands) { if (landN >= capL) break; if (colorsOf(info[k]!!, ci) > 1 && take(k, false)) { landN += pick[k]!!; if (landN > capL) { pick[k] = pick[k]!! - (landN - capL); landN = capL } } }
        val basics = basicsFor(ci, fm.size - spells - landN) { ch -> pick.entries.sumOf { (k, q) -> info[k]!!.let { i -> if (i.l) 0 else i.mc.count { it == ch } * q } } }
        value -= (spellT - spells) * 1.0
        return P(pick, basics, pick.entries.sumOf { (k, q) -> (price(k) ?: 0.0) * maxOf(0, q - own(k)) } + basicsCost(x, basics, purse), value)
    }
    val best = (if (lim == null || purse.own) listOf(plan(0.0)) else THRIFT.map { plan(it) }.let { l -> l.filter { it.spent <= lim + .001 }.ifEmpty { l.takeLast(1) } }).maxBy { it.value }
    val cards = best.pick.map { (k, q) -> DeckCard(x.name[k] ?: info[k]!!.n, q) } + best.basics; val landN = cards.sumOf { if (info[keyOf(it.n)]?.l == true || keyOf(it.n) in BASIC) it.q else 0 }
    val notes = listOfNotNull(if (f.themes.isNotEmpty()) tr("Tema: {0}. Lleva {1} que van con él.", f.themes.take(3).joinToString { themeName(it) }, plural(best.pick.entries.sumOf { if (f.syn(it.key) > .3) it.value else 0 }, tr("carta"), tr("cartas"))) else null,
        if (landN > landT) tr("Lleva {0} tierras de más porque no hubo suficientes cartas para completar.", landN - landT) else null,
        if (limited) null else tr("Es un mazo casual armado por tema y costo, no una lista de torneo. Falta que tú armes el sideboard."))
    return Proposal(name, cards, tr("{0}. {1} tierras.", tr(fm.id), landN) + " " + pace.label + "." + budgetNote(purse), notes.joinToString(" "), sug = best.pick.keys.filter { x.free(it) <= 0 }.toSet(), fmt = fm.id, why = best.pick.keys.associateWith { f.why(it) })
}

/* ---------- comandantes para tus cartas ---------- */

/** Un comandante que aprovecha cartas que tienes guardadas. [good] son las que van con su tema, de la mejor a la menos. */
data class LeadIdea(val k: String, val n: String, val themes: List<String>, val good: List<String>, val own: Boolean, val score: Double)

/** Los temas que más se repiten entre tus cartas libres. */
fun freeThemes(x: Index, info: Map<String, Info>, max: Int = 8) = deckThemes(x.freeKeys().mapNotNull { k -> info[k]?.let { it to 1 } }.let { l -> l.ifEmpty { emptyList() } }, 40).filter { t -> x.freeKeys().count { k -> info[k]?.let { synergy(listOf(t), it) > .3 } == true } >= 4 }.take(max)

/**
 * Cuenta solo cartas que van con el tema del comandante. Las de cajón (Sol Ring, Cultivate…) no cuentan, y las que venían juntas en el mazo
 * oficial de ese comandante cuentan poco: que te sobren de un precon no lo hace una idea nueva. [spin] cambia el orden para ver otras.
 */
fun leadIdeas(x: Index, info: Map<String, Info>, cands: Collection<String>, pre: List<PreDeck>, spin: Int = 0, max: Int = 12): List<LeadIdea> {
    val dull = ALL_STAPLES; val free = x.freeKeys().filter { k -> k !in dull && info[k]?.let { !it.miss && !it.l && it.ok } == true }; val used = x.decks.flatMap { d -> d.cards.filter { it.s == "C" }.map { keyOf(it.n) } }.toSet()
    val box = HashMap<String, Set<String>>(); for (d in pre) for (m in d.m) { val k = keyOf(m); box[k] = box[k].orEmpty() + d.cards.map { keyOf(it.n) } }
    val rnd = kotlin.random.Random(spin * 7919L + 1)
    val all = cands.distinct().mapNotNull { k -> val c = info[k] ?: return@mapNotNull null; if (k in used || c.miss || !c.cmd || !c.ok) return@mapNotNull null
        val th = mainThemes(c.themes); if (th.isEmpty()) return@mapNotNull null; val off = box[k].orEmpty()
        val good = free.filter { it != k && info[it]!!.ci.all { ch -> ch in c.ci } }.map { it to synergy(th, info[it]!!) }.filter { it.second > .3 }.sortedByDescending { it.second }
        if (good.size < 5) return@mapNotNull null
        // más colores siempre dejan entrar más cartas: se compensa para que no ganen solo por eso
        val s = good.sumOf { (g, v) -> v * if (g in off) .3 else 1.0 } / (1 + .18 * c.ci.length) * (if (spin == 0) 1.0 else .6 + rnd.nextDouble() * .8)
        LeadIdea(k, c.n, th, good.map { it.first }, (x.own[k] ?: 0) > 0, s) }.sortedByDescending { it.score }
    // variedad: máximo dos del mismo tema principal
    val n = HashMap<String, Int>(); return all.filter { i -> val t = i.themes[0]; val c = n[t] ?: 0; n[t] = c + 1; c < 2 }.take(max)
}
