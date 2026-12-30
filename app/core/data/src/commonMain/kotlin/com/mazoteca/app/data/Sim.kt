package com.mazoteca.app.data

import kotlin.random.Random

/* Simulador en solitario: mano inicial con mulligan de Londres y los primeros 8 turnos. Todo es inmutable para poder deshacer. */

const val SIM_TURNS = 8
const val MAX_MULLIGANS = 3

data class SimCard(val id: Int, val n: String, val k: String, val cmd: Boolean = false)
data class Perm(val c: SimCard, val tapped: Boolean = false, /** turno en que entró */ val since: Int = 0)
data class TurnStat(val turn: Int, val lands: Int, val mana: Int, val spent: Int, val cast: List<String>, val landPlayed: Boolean)
enum class SimPhase { Mulligan, Bottom, Play, Discard, End }
enum class Zone(private val es: String) { Hand("la mano"), Field("la mesa"), Grave("el cementerio"), Exile("el exilio"), Top("arriba del mazo"), Bottom("el fondo del mazo"), Command("la zona de mando"); val label get() = tr(es) }

/** Resultado de intentar pagar: qué se gira y qué maná queda flotando, o por qué no alcanza. */
data class Payment(val tap: Set<Int> = emptySet(), val pool: List<String> = emptyList(), val why: String? = null)

/** Fuente de maná "cantidad:colores"; '*' son los colores del comandante. */
fun manaUnits(pm: String, ci: String): List<String> {
    if (pm.isEmpty()) return emptyList()
    val col = pm.substringAfter(':').let { if ('*' in it) (it.replace("*", "") + ci).toSet().joinToString("").ifEmpty { "C" } else it }
    return List(pm.substringBefore(':').toIntOrNull() ?: 1) { col }
}
private val SYM = Regex("\\{([^}]+)\\}")
/** Separa un costo en maná de cualquier tipo y símbolos de color. Los de Phyrexia se pueden pagar con vida. */
class Cost(mc: String, extra: Int = 0) {
    var generic = extra; private set
    val pips = mutableListOf<String>(); val phyrexian = mutableListOf<String>()
    init { for (m in SYM.findAll(mc)) { val s = m.groupValues[1].uppercase(); val c = s.filter { it in "WUBRGC" }
        when { s.toIntOrNull() != null -> generic += s.toInt(); s in setOf("X", "Y", "Z") -> {}; s.endsWith("/P") -> phyrexian += c; c.isNotEmpty() -> pips += c; else -> generic++ } } }
    val total get() = generic + pips.size
}

data class Sim(
    val commander: Boolean, val ci: String, val freeFirst: Boolean, val drawFirst: Boolean, val lib: List<SimCard>, val command: List<SimCard> = emptyList(),
    val phase: SimPhase = SimPhase.Mulligan, val mulligans: Int = 0, val turn: Int = 0, val hand: List<SimCard> = emptyList(), val field: List<Perm> = emptyList(),
    val grave: List<SimCard> = emptyList(), val exile: List<SimCard> = emptyList(), val landDrops: Int = 0, val pool: List<String> = emptyList(), val spent: Int = 0,
    val cast: List<String> = emptyList(), val casts: Map<Int, Int> = emptyMap(), val stats: List<TurnStat> = emptyList(), val seen: Int = 0,
) {
    /** Cartas que regresan al fondo si te quedas con esta mano. */
    val toBottom get() = maxOf(0, mulligans - if (freeFirst) 1 else 0)
    val excess get() = maxOf(0, hand.size - 7)
    fun tax(c: SimCard) = if (c.cmd) (casts[c.id] ?: 0) * 2 else 0
}

fun newSim(d: Deck, ci: String, freeFirst: Boolean, drawFirst: Boolean, rnd: Random = Random): Sim {
    var id = 0; val cmd = mutableListOf<SimCard>(); val lib = mutableListOf<SimCard>()
    for (c in d.cards) if (c.s != "S") repeat(c.q) { val z = SimCard(id++, c.n, keyOf(c.n), c.s == "C"); if (z.cmd) cmd += z else lib += z }
    return Sim(d.fmt == "Commander", ci, freeFirst, drawFirst, lib, cmd).deal(rnd)
}
private fun Sim.deal(rnd: Random): Sim { val l = (lib + hand).shuffled(rnd); return copy(hand = l.take(7), lib = l.drop(7)) }

/** Mulligan de Londres: siempre se roban 7 y al quedarte regresas una por cada mulligan que cuenta. */
fun Sim.mulligan(rnd: Random = Random) = if (phase != SimPhase.Mulligan || mulligans >= MAX_MULLIGANS) this else copy(mulligans = mulligans + 1).deal(rnd)
fun Sim.keep(rnd: Random = Random) = if (toBottom > 0) copy(phase = SimPhase.Bottom) else begin()
fun Sim.bottom(ids: Set<Int>): Sim { val (b, h) = hand.partition { it.id in ids }; return if (b.size != toBottom) this else copy(hand = h, lib = lib + b).begin() }
private fun Sim.begin() = copy(phase = SimPhase.Play, turn = 1, seen = hand.size).let { if (drawFirst) it.draw(1) else it }

fun Sim.draw(n: Int) = copy(hand = hand + lib.take(n), lib = lib.drop(n), seen = seen + minOf(n, lib.size))

/** Fuentes que se pueden usar ya: una criatura recién llegada todavía no puede girarse. */
fun Sim.sources(info: Map<String, Info>) = field.filter { !it.tapped && usable(it, info) }
private fun Sim.usable(p: Perm, info: Map<String, Info>) = info[p.c.k].let { i -> i != null && i.pm.isNotEmpty() && !(i.cr && p.since >= turn) }
fun Sim.manaNow(info: Map<String, Info>) = pool.size + sources(info).sumOf { manaUnits(info[it.c.k]!!.pm, ci).size }
/** Lo que pudo dar tu mesa este turno, sin contar lo que entró girado. */
fun Sim.manaMax(info: Map<String, Info>) = field.filter { usable(it, info) && !(it.since == turn && info[it.c.k]?.et == true) }.sumOf { manaUnits(info[it.c.k]!!.pm, ci).size }

fun Sim.pay(c: SimCard, info: Map<String, Info>): Payment {
    val i = info[c.k]; if (i == null || i.miss) return Payment(pool = pool)
    val cost = Cost(i.mc, tax(c))
    class U(val src: Int, val col: String, val size: Int)
    val units = pool.map { U(-1, it, 99) } + sources(info).flatMap { p -> manaUnits(info[p.c.k]!!.pm, ci).let { l -> l.map { U(p.c.id, it, l.size) } } }
    if (units.size < cost.total) return Payment(why = tr("Cuesta {0} y tienes {1} de maná.", cost.total, units.size))
    // cada símbolo de color toma una fuente que lo dé; si está ocupada, se intenta reacomodar
    val order = units.indices.sortedWith(compareBy<Int> { units[it].src != -1 }.thenBy { units[it].col.length }); val owner = IntArray(units.size) { -1 }
    fun fit(p: Int, need: String, vis: BooleanArray): Boolean { for (u in order) if (!vis[u] && units[u].col.any { it in need }) { vis[u] = true; if (owner[u] < 0 || fit(owner[u], pipAt(cost, owner[u]), vis)) { owner[u] = p; return true } }; return false }
    cost.pips.forEachIndexed { p, n -> if (!fit(p, n, BooleanArray(units.size))) return Payment(why = tr("Te falta maná {0}.", n.map { COLOR_NAMES[it] ?: "" }.joinToString(tr(" o ")).replace(tr("incoloras"), tr("incoloro")))) }
    cost.phyrexian.forEachIndexed { x, n -> fit(cost.pips.size + x, n, BooleanArray(units.size)) } // si no alcanza, se paga con 2 vidas
    var left = cost.generic
    while (left > 0) {
        val on = units.indices.filter { owner[it] >= 0 }.map { units[it].src }.toSet()
        // primero lo flotante y lo que ya se giró; después la fuente grande que quepa y la menos flexible
        val u = units.indices.filter { owner[it] < 0 }.minWithOrNull(compareBy<Int> { units[it].src !in on && units[it].src != -1 }.thenBy { units[it].size > left && units[it].size != 99 }.thenBy { -units[it].size }.thenBy { if (units[it].col == "C") 0 else units[it].col.length })
            ?: return Payment(why = tr("Cuesta {0} y tienes {1} de maná.", cost.total, units.size))
        owner[u] = 999; left--
    }
    val tap = units.indices.filter { owner[it] >= 0 && units[it].src >= 0 }.map { units[it].src }.toSet()
    return Payment(tap, units.indices.filter { owner[it] < 0 && (units[it].src == -1 || units[it].src in tap) }.map { units[it].col })
}
private fun pipAt(c: Cost, p: Int) = if (p < c.pips.size) c.pips[p] else c.phyrexian[p - c.pips.size]

fun isLand(c: SimCard, info: Map<String, Info>) = info[c.k]?.l == true || c.k in BASIC
private fun Sim.without(id: Int) = copy(hand = hand.filter { it.id != id }, lib = lib.filter { it.id != id }, grave = grave.filter { it.id != id }, exile = exile.filter { it.id != id }, command = command.filter { it.id != id }, field = field.filter { it.c.id != id })
fun Sim.find(id: Int) = (hand + command + grave + exile + lib + field.map { it.c }).firstOrNull { it.id == id }

fun Sim.playLand(id: Int, info: Map<String, Info>): Sim { val c = find(id) ?: return this; return without(id).let { it.copy(field = it.field + Perm(c, info[c.k]?.et == true, turn), landDrops = landDrops + 1) } }
/** Lanza un hechizo. Con [free] no se paga (efectos que la lanzan gratis, o si decides ignorar el maná). */
fun Sim.cast(id: Int, info: Map<String, Info>, free: Boolean = false): Sim {
    val c = find(id) ?: return this; val p = if (free) Payment(pool = pool) else pay(c, info); if (p.why != null) return this
    val i = info[c.k]; val once = i?.ty == "Instant" || i?.ty == "Sorcery"
    val s = without(id).let { it.copy(field = it.field.map { f -> if (f.c.id in p.tap) f.copy(tapped = true) else f }, pool = p.pool, cast = cast + c.n, casts = casts + (id to (casts[id] ?: 0) + 1), spent = spent + if (free || i == null) 0 else Cost(i.mc, tax(c)).total) }
    return if (once) s.copy(grave = s.grave + c) else s.copy(field = s.field + Perm(c, i?.et == true, turn))
}
/** Gira o endereza. Girar una fuente deja su maná flotando este turno. */
fun Sim.toggle(id: Int, info: Map<String, Info>): Sim {
    val p = field.firstOrNull { it.c.id == id } ?: return this
    val add = if (!p.tapped && usable(p, info)) manaUnits(info[p.c.k]!!.pm, ci) else emptyList()
    return copy(field = field.map { if (it.c.id == id) it.copy(tapped = !it.tapped) else it }, pool = pool + add)
}
fun Sim.move(id: Int, to: Zone, info: Map<String, Info> = emptyMap(), rnd: Random? = null): Sim {
    val c = find(id) ?: return this; val fromLib = lib.any { it.id == id }
    var s = without(id); if (fromLib && rnd != null) s = s.copy(lib = s.lib.shuffled(rnd))
    return when (to) { Zone.Hand -> s.copy(hand = s.hand + c); Zone.Field -> s.copy(field = s.field + Perm(c, fromLib && isLand(c, info), turn)); Zone.Grave -> s.copy(grave = s.grave + c); Zone.Exile -> s.copy(exile = s.exile + c)
        Zone.Top -> s.copy(lib = listOf(c) + s.lib); Zone.Bottom -> s.copy(lib = s.lib + c); Zone.Command -> s.copy(command = s.command + c) }
}

/** Termina el turno. Si pasas de 7 cartas primero toca descartar. */
fun Sim.endTurn(info: Map<String, Info>, keepAll: Boolean = false): Sim {
    if (excess > 0 && !keepAll) return copy(phase = SimPhase.Discard)
    val st = stats + TurnStat(turn, field.count { isLand(it.c, info) }, maxOf(manaMax(info), spent), spent, cast, landDrops > 0)
    if (turn >= SIM_TURNS) return copy(phase = SimPhase.End, stats = st)
    return copy(phase = SimPhase.Play, stats = st, turn = turn + 1, field = field.map { it.copy(tapped = false) }, landDrops = 0, pool = emptyList(), spent = 0, cast = emptyList()).draw(1)
}
fun Sim.discard(ids: Set<Int>, info: Map<String, Info>): Sim { val (g, h) = hand.partition { it.id in ids }; return if (g.size != excess) this else copy(hand = h, grave = grave + g).endTurn(info) }

private val TAPMANA = Regex("([^\\n:(]*)\\{t\\}([^\\n:]*): add ([^.\\n]*)"); private val COL = Regex("\\{([wubrgc])\\}")
/** Cuánto maná da una carta al girarse y de qué colores, leyendo su texto. Vacío si no da o si hay que sacrificarla. */
fun manaOf(oracle: String): String {
    val all = TAPMANA.findAll(oracle.lowercase()).mapNotNull { m ->
        val cost = m.groupValues[1] + m.groupValues[2]; if ("sacrifice" in cost || "exile" in cost || "discard" in cost) return@mapNotNull null
        val a = m.groupValues[3]; val first = a.split(" or ", ", ").first(); val pay = Regex("\\{(\\d+)\\}").findAll(cost).sumOf { it.groupValues[1].toInt() } + Regex("\\{[wubrg](/[wubrg])?\\}").findAll(cost).count()
        val n = COL.findAll(first).count().takeIf { it > 0 } ?: when { "two mana" in a -> 2; "three mana" in a -> 3; "five mana" in a -> 5; else -> 1 }
        val dyn = "for each" in a || "amount" in a || "equal to" in a
        var col = COL.findAll(a).map { it.groupValues[1].uppercase() }.toSet().joinToString("")
        if (col.isEmpty()) col = if ("commander's color" in a || "that a land" in a || "among" in a) "*" else if ("any color" in a || "any one color" in a || "combination of colors" in a || "different colors" in a) "WUBRG" else if ("chosen color" in a) "*" else "C"
        val net = (if (dyn) 1 else n) - pay; if (net <= 0) null else net to col
    }.toList()
    val top = all.maxOfOrNull { it.first } ?: return ""
    return "$top:" + all.filter { it.first == top }.flatMap { it.second.toList() }.toSet().joinToString("")
}
/** Entra girada siempre. Si se puede evitar (pagando vida, con otra tierra) se toma como enderezada. */
fun entersTapped(oracle: String) = oracle.lowercase().split('\n').any { Regex("(this \\w+|^[^.]*) enters( the battlefield)? tapped").containsMatchIn(it) && !Regex("\\b(unless|if|may)\\b").containsMatchIn(it) }
