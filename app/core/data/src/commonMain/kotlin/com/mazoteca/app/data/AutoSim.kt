package com.mazoteca.app.data

import kotlin.math.roundToInt
import kotlin.random.Random

/*
 * Juega solo muchas partidas de práctica, sin rival: baraja, decide el mulligan, pone tierra y gasta su maná lo mejor que puede durante 8 turnos.
 * Mide si el mazo fluye: tierras, colores, curva, comandante y qué tanto salen las cartas de su tema. No dice si gana.
 */

const val MAX_GAMES = 1000
private const val COLS = "WUBRGC"

/** Lo que el simulador necesita de una carta, ya calculado para no leer texto en cada partida. */
private class Piece(val k: String, val n: String, val land: Boolean, val cmc: Int, val generic: Int, val pips: IntArray, val mana: Int, val cols: Int, val tapped: Boolean, val creature: Boolean, val once: Boolean, val fetch: Int, val draws: Int, val engine: Boolean, val r: String, val theme: Boolean, val cmd: Boolean, val basic: Boolean)
private fun mask(s: String) = s.fold(0) { a, c -> val i = COLS.indexOf(c); if (i < 0) a else a or (1 shl i) }

/** Cómo le fue a una carta en todas las partidas: cuántas veces llegó a la mano y cuántas se pudo jugar. */
data class CardRun(val k: String, val n: String, val seen: Int, val cast: Int) { val rate get() = if (seen == 0) 1.0 else cast.toDouble() / seen }
data class GameLog(val hand: List<String>, val mulligans: Int, val turns: List<String>)
data class RunResult(
    val games: Int, val score: Int, /** manos que se aceptaron sin mulligan */ val keep: Double, /** tierras en la mesa en el turno 4 */ val lands4: Double, /** partidas atoradas: 2 tierras o menos en el turno 4 */ val screw: Double,
    /** partidas ahogadas: más de la mitad de lo que robaste fueron tierras */ val flood: Double, /** partidas con hechizos detenidos por falta de un color */ val color: Double, /** maná usado del disponible */ val used: Double,
    /** turno promedio en que sale el comandante, si sale */ val cmdTurn: Double?, val cmdRate: Double, val cmdCost: Int, val ramp: Double, val draw: Double, val removal: Double, /** cartas del tema jugadas por partida */ val theme: Double,
    /** partidas con 3 o más cartas del tema en juego al turno 6 */ val themeRate: Double, val cast: Double, val cards: List<CardRun>, val log: List<GameLog>, val themes: List<String>, val hasCmd: Boolean, /** como [score], sin redondear, para comparar */ val raw: Double = 0.0,
)

class AutoSim(d: Deck, private val info: Map<String, Info>, val themes: List<String>) {
    private val lib: Array<Piece>; private val lead: List<Piece>; private val hundred = d.f.size == 100
    init {
        val cmdCi = d.cards.filter { it.s == "C" }.ifEmpty { d.cards }.flatMap { info[keyOf(it.n)]?.ci.orEmpty().toList() }.toSet().joinToString("")
        fun piece(c: DeckCard): Piece { val k = keyOf(c.n); val i = info[k]; val cost = Cost(i?.mc.orEmpty()); val units = manaUnits(i?.pm.orEmpty(), cmdCi)
            val land = i?.l == true || k in BASIC
            return Piece(k, c.n, land, cost.total, cost.generic, cost.pips.map { mask(it) }.toIntArray(), units.size, units.fold(0) { a, u -> a or mask(u) }, i?.et == true, i?.cr == true, i?.ty == "Instant" || i?.ty == "Sorcery", i?.fl ?: 0, i?.dn ?: 0, i?.dr == true, i?.r.orEmpty(), i != null && !land && synergy(themes, i) > .3, c.s == "C", i?.bas == true || k in BASIC) }
        val all = d.cards.filter { it.s != "S" }.flatMap { c -> val p = piece(c); List(c.q) { p } }
        lib = all.filter { !it.cmd }.toTypedArray(); lead = all.filter { it.cmd }
    }
    // sumas de todas las partidas
    private var n = 0; private var kept = 0; private var land4 = 0; private var nScrew = 0; private var nFlood = 0; private var nColor = 0; private var mana = 0L; private var spent = 0L; private var cmdSum = 0; private var cmdN = 0
    private var nRamp = 0; private var nDraw = 0; private var nRem = 0; private var themeSum = 0; private var nTheme = 0; private var castSum = 0
    private val seen = HashMap<String, IntArray>(); private val logs = ArrayList<GameLog>()
    val size get() = lib.size

    private class Src(val p: Piece, var ready: Boolean)
    /** ¿Alcanzan los colores? Cada grupo de símbolos necesita al menos tantas fuentes que los den. */
    private fun colorsOk(pips: IntArray, units: List<Int>): Boolean {
        if (pips.isEmpty()) return true
        for (s in 1 until 64) { var need = 0; for (p in pips) if (p != 0 && p and s == p) need++; if (need == 0) continue; var have = 0; for (u in units) if (u and s != 0) have++; if (have < need) return false }
        return true
    }
    private fun pay(p: Piece, units: MutableList<Int>) {
        for (pip in p.pips) { val u = units.filter { it and pip != 0 }.minByOrNull { it.countOneBits() } ?: units.minByOrNull { it.countOneBits() } ?: return; units.remove(u) }
        repeat(p.generic) { val u = units.minByOrNull { if (it == 32) 0 else it.countOneBits() } ?: return; units.remove(u) }
    }

    fun play(rnd: Random) {
        n++; val deck = lib.copyOf(); var top = 0; var mull = 0; val free = hundred; val hand = ArrayList<Piece>(12)
        while (true) {
            deck.shuffle(rnd); hand.clear(); top = minOf(7, deck.size); for (i in 0 until top) hand += deck[i]
            val l = hand.count { it.land }; val cheap = hand.count { !it.land && it.cmc <= 3 }
            if (l in 3..5 || l == 2 && cheap >= 2 || mull >= MAX_MULLIGANS) break; mull++
        }
        if (mull == 0) kept++
        repeat(maxOf(0, mull - if (free) 1 else 0)) { val l = hand.count { it.land }; val out = (if (l > 3) hand.firstOrNull { it.land } else hand.filter { !it.land }.maxByOrNull { it.cmc }) ?: hand.last(); hand.remove(out) }
        val start = if (logs.size < 2) hand.map { it.n } else null; val told = ArrayList<String>()
        val field = ArrayList<Src>(); val cmds = lead.toMutableList(); var engines = 0; var lands = 0; var stuck = 0; var nTh = 0; var ramp = false; var drew = false; var rem = hand.any { 'r' in it.r || 'w' in it.r }; var th6 = 0
        var drawn = 0; var drawnL = hand.count { it.land }
        fun see(p: Piece) { if (!p.land) seen.getOrPut(p.k) { IntArray(2) }[0]++ }
        fun draw(k: Int, t: Int) { repeat(k) { if (top < deck.size) { val p = deck[top++]; hand += p; drawn++; if (p.land) drawnL++; if (t < SIM_TURNS) see(p); if (t <= 5 && ('r' in p.r || 'w' in p.r)) rem = true } } }
        hand.forEach(::see)
        for (t in 1..SIM_TURNS) {
            for (s in field) s.ready = true
            if (t > 1 || hundred) draw(1, t); if (engines > 0) draw((engines + 1) / 2, t)
            val did = if (start != null) ArrayList<String>() else null
            // tierra: la que da un color que falta; en los primeros turnos, las que entran giradas
            val ls = hand.filter { it.land }
            if (ls.isNotEmpty()) {
                val have = field.fold(0) { a, s -> a or s.p.cols }; var want = 0; for (p in hand + cmds) for (x in p.pips) if (x and have == 0) want = want or x
                val waste = hand.none { !it.land && it.cmc == lands + 1 }
                val p = ls.maxBy { (it.cols and want).countOneBits() * 4 + (if (it.tapped) (if (waste) 2 else -2) else 0) + it.mana - (if (it.cols.countOneBits() > 2) 1 else 0) }
                hand.remove(p); field += Src(p, !p.tapped); lands++; did?.add(p.n)
            }
            val units = ArrayList<Int>(); for (s in field) if (s.ready && s.p.mana > 0) repeat(s.p.mana) { units += s.p.cols.let { m -> if (m == 0) 32 else m } }
            var avail = units.size; var used = 0
            while (true) {
                var best: Piece? = null; var bv = -1.0
                fun look(p: Piece, cmd: Boolean) { if (p.land || p.cmc > units.size || !colorsOk(p.pips, units)) return
                    val acc = p.mana > 0 || p.fetch > 0; val react = ('r' in p.r || 'w' in p.r) && !p.creature && p.draws == 0
                    val v = (if (acc && t <= 4) 100.0 - p.cmc else if (cmd) 80.0 else if (p.draws > 0 || p.engine) 60.0 + p.cmc else if (react) (if ('w' in p.r) 5.0 else 20.0) + p.cmc else 40.0 + p.cmc) + if (p.theme) 6 else 0
                    if (v > bv) { bv = v; best = p } }
                for (p in hand) look(p, false); for (p in cmds) look(p, true)
                val b = best ?: break; if (b.cmd) { cmds.remove(b); if (b.cmd && cmds.size == lead.size - 1) { cmdSum += t; cmdN++ } } else { hand.remove(b); seen[b.k]?.let { it[1]++ } }
                pay(b, units); used += b.cmc; castSum++; did?.add(b.n); if (b.theme) nTh++; if (!b.cmd) themeSum += if (b.theme) 1 else 0
                if (b.mana > 0 || b.fetch > 0 || 'm' in b.r) if (t <= 3) ramp = true; if ((b.draws > 0 || b.engine || 'd' in b.r) && t <= 5) drew = true
                if (!b.once) { val s = Src(b, !b.creature && !b.tapped); field += s; if (s.ready && b.mana > 0) { repeat(b.mana) { units += if (b.cols == 0) 32 else b.cols }; avail += b.mana } }
                repeat(b.fetch) { var j = top; while (j < deck.size && !deck[j].basic) j++; if (j < deck.size) { val l = deck[j]; for (q in j downTo top + 1) deck[q] = deck[q - 1]; deck[top] = l; top++; field += Src(l, false); lands++ } }
                if (b.draws > 0) draw(b.draws, t); if (b.engine) engines++
            }
            if (units.isNotEmpty() && (hand + cmds).any { !it.land && it.cmc <= units.size && !colorsOk(it.pips, units) }) stuck++
            mana += maxOf(avail, used); spent += used; if (t == 4) { land4 += lands; if (lands <= 2) nScrew++ }; if (t == 6) th6 = nTh
            while (hand.size > 7) hand.remove(hand.filter { it.land }.takeIf { it.size > 2 }?.first() ?: hand.filter { !it.land }.maxByOrNull { it.cmc } ?: hand[0])
            did?.let { told += it.joinToString() }
        }
        if (drawnL > (7 + drawn) * .55) nFlood++; if (stuck >= 2) nColor++; if (ramp) nRamp++; if (drew) nDraw++; if (rem) nRem++; if (th6 >= 3) nTheme++
        if (start != null) logs += GameLog(start, mull, told)
    }

    fun result(): RunResult {
        val g = maxOf(1, n).toDouble(); fun p(v: Int) = v / g
        val used = if (mana > 0) spent.toDouble() / mana else 0.0; val cost = lead.firstOrNull()?.cmc ?: 0; val turn = if (cmdN > 0) cmdSum.toDouble() / cmdN else null
        // 100 menos lo que estorba. Tirar 1 de cada 5 manos o dejar 15% del maná sin usar es normal y no resta.
        var s = 100.0; s -= p(nScrew) * 70; s -= p(nFlood) * 35; s -= p(nColor) * 55; s -= maxOf(0.0, 1 - p(kept) - .2) * 50; s -= maxOf(0.0, .85 - used) * 90
        if (lead.isNotEmpty()) { s -= maxOf(0.0, (turn ?: 9.0) - maxOf(2, cost)) * 4; s -= (1 - p(cmdN)) * 25 }
        return RunResult(n, s.roundToInt().coerceIn(0, 100), p(kept), land4 / g, p(nScrew), p(nFlood), p(nColor), used, turn, p(cmdN), cost, p(nRamp), p(nDraw), p(nRem), themeSum / g, p(nTheme), castSum / g,
            seen.map { (k, v) -> CardRun(k, lib.first { it.k == k }.n, v[0], minOf(v[1], v[0])) }, logs.toList(), themes, lead.isNotEmpty(), s)
    }
}
/** Partidas de corrido, con la misma semilla para poder comparar dos versiones del mazo. */
fun runGames(d: Deck, info: Map<String, Info>, themes: List<String>, games: Int, seed: Long = 7): RunResult { val s = AutoSim(d, info, themes); repeat(games) { s.play(Random(seed * 100_003 + it)) }; return s.result() }

/* ---------- qué dice el resultado ---------- */

data class Finding(val good: Boolean, val text: String)
fun findings(r: RunResult, lands: Int, avg: Double): List<Finding> = buildList {
    fun pc(v: Double) = "${(v * 100).roundToInt()}%"
    if (r.screw > .18) add(Finding(false, tr("Te quedas corto de tierras en {0} de las partidas (2 o menos en el turno 4).", pc(r.screw)))) else add(Finding(true, tr("Casi siempre tienes tierras: solo te atoras en {0} de las partidas.", pc(r.screw))))
    if (r.keep < .6) add(Finding(false, tr("Solo {0} de tus primeras manos se pueden jugar. Suele ser por pocas tierras o por falta de cartas baratas.", pc(r.keep))))
    if (r.flood > .18) add(Finding(false, tr("Te sobran tierras en {0} de las partidas.", pc(r.flood))))
    if (r.color > .15) add(Finding(false, tr("En {0} de las partidas tienes maná pero no del color que necesitas.", pc(r.color)))) else add(Finding(true, tr("Tus colores salen bien.")))
    if (r.used < .7) add(Finding(false, tr("Solo usas {0} de tu maná: faltan cosas que hacer en los primeros turnos.", pc(r.used)))) else add(Finding(true, tr("Aprovechas {0} de tu maná.", pc(r.used))))
    if (r.hasCmd) { val t = r.cmdTurn; if (t == null || r.cmdRate < .75) add(Finding(false, tr("Tu comandante solo sale en {0} de las partidas antes del turno 8.", pc(r.cmdRate)))) else if (t > r.cmdCost + 1.2) add(Finding(false, tr("Tu comandante cuesta {0} y sale en promedio hasta el turno {1}.", r.cmdCost, one(t)))) else add(Finding(true, tr("Tu comandante sale en promedio en el turno {0}.", one(t)))) }
    if (r.hasCmd && r.ramp < .45) add(Finding(false, tr("Solo en {0} de las partidas tienes maná extra para el turno 3.", pc(r.ramp))))
    if (r.hasCmd && r.draw < .5) add(Finding(false, tr("Solo en {0} de las partidas robas cartas extra para el turno 5.", pc(r.draw))))
    if (r.themes.isNotEmpty()) { val n = r.themes.take(2).joinToString(tr(" y ")) { themeName(it) }; if (r.themeRate < .4) add(Finding(false, tr("Tu tema ({0}) se junta poco: 3 o más cartas al turno 6 en {1} de las partidas.", n, pc(r.themeRate)))) else add(Finding(true, tr("Tu tema ({0}) se junta en {1} de las partidas.", n, pc(r.themeRate)))) }
}
private fun one(v: Double) = ((v * 10).roundToInt() / 10.0).toString()

/* ---------- cambios que convienen ---------- */

data class Change(val out: String, val outName: String, val into: String, val inName: String, val q: Int, val whyOut: String, val whyIn: String, /** en dólares; 0 si ya la tienes */ val cost: Double, val free: Boolean)
data class Advice(val changes: List<Change>, val cost: Double)

/** Cuántas tierras conviene llevar según el costo promedio y las cartas baratas que dan maná o roban. */
fun idealLands(size: Int, avg: Double, cheap: Int): Int = if (size >= 90) (31.4 + 3.13 * avg - .28 * cheap).roundToInt().coerceIn(33, 41) else if (size >= 55) (19.6 + 1.9 * avg - .28 * cheap).roundToInt().coerceIn(19, 27) else 17

/** Candidatas a entrar: las que van con el mazo y no están. Sirve para pedir sus precios antes de [advise]. */
fun adviceCandidates(d: Deck, x: Index, f: Fit, purse: Purse): List<String> {
    val have = d.main().map { keyOf(it.n) }.toSet()
    return (x.freeKeys() + d.cards.filter { it.s == "S" }.map { keyOf(it.n) } + if (purse.own) emptyList() else f.pct.keys + f.official + f.classic + f.pop + f.themed + f.duals).distinct().filter { it !in have && f.legal(it) && it !in LAND_WIPE }.sortedByDescending { f.score(it) + if (x.free(it) > 0) .5 else 0.0 }.take(260)
}

fun advise(d: Deck, x: Index, f: Fit, r: RunResult, purse: Purse, cands: List<String>, max: Int = 10): Advice {
    val info = f.info; val main = d.main().filter { it.s != "C" }; val runs = r.cards.associateBy { it.k }; val rules = f.fmt === COMMANDER; var gcLeft = if (!rules) 99 else bracketOf(d.main(), info).let { b -> if (b.n >= 4) 99 else if (b.n == 3) 3 - b.gc.size else 0 }
    fun i(k: String) = info[k]?.takeIf { !it.miss }
    fun isL(k: String) = k in BASIC || i(k)?.l == true
    val spells = main.filter { !isL(keyOf(it.n)) }; val lands = main.filter { isL(keyOf(it.n)) }.sumOf { it.q }; val sn = spells.sumOf { it.q }.coerceAtLeast(1)
    val avg = spells.sumOf { (i(keyOf(it.n))?.cmc ?: 0.0) * it.q } / sn; val cheap = spells.sumOf { c -> i(keyOf(c.n))?.let { if (it.cmc <= 2 && (it.r.contains('m') || it.r.contains('d'))) c.q else 0 } ?: 0 }
    val ideal = idealLands(d.f.size, avg, cheap); var more = when { (r.screw > .18 || r.keep < .6) && lands < ideal -> minOf(3, ideal - lands); r.flood > .18 && lands > ideal + 1 -> -minOf(3, lands - ideal); else -> 0 }
    val need = needFor(f.fmt); for (c in spells) for (ch in i(keyOf(c.n))?.r.orEmpty()) need[ch] = need[ch]!! - c.q
    val heavy = r.used < .7 || avg > 3.6; val lim = purse.max; var left = lim ?: Double.MAX_VALUE; var sum = 0.0; val out = mutableListOf<Change>(); val gone = HashSet<String>(); val added = HashSet<String>()
    fun cost(k: String, q: Int): Double? { val miss = maxOf(0, q - if (purse.own) x.free(k) else maxOf(0, x.free(k)).let { fr -> if (fr > 0) fr else x.own[k] ?: 0 }); return if (miss == 0) 0.0 else if (purse.own) null else purse.price(k)?.times(miss) }
    val role = mapOf('m' to tr("da maná extra"), 'd' to tr("roba cartas"), 'r' to tr("quita amenazas"), 'w' to tr("borra la mesa"))
    fun rate(k: String) = runs[k]?.takeIf { it.seen >= maxOf(8, r.games / 40) }?.rate ?: .8
    fun worth(k: String, inDeck: Boolean): Double { val c = i(k) ?: return 0.0; var v = f.score(k); for (ch in c.r) if (need[ch]!! + (if (inDeck) 1 else 0) > 0) v += .5; if (heavy) v -= maxOf(0.0, c.cmc - 3) * .12; if (inDeck) v += (rate(k) - .8) * 1.6; return v }
    fun whyOut(k: String): String { val c = i(k); val n = ((1 - rate(k)) * 100).roundToInt(); return listOfNotNull(if (n >= 35) tr("se queda en la mano {0}% de las veces", n) else null, if (f.themes.isNotEmpty() && f.syn(k) == 0.0) tr("no ayuda a tu tema") else null, if (c != null && c.cmc >= 5) tr("cuesta {0} de maná", c.cmc.toInt()) else null).joinToString().ifEmpty { tr("es de las que menos aporta") } }
    fun whyIn(k: String): String { val c = i(k)!!; return listOfNotNull(f.theme(k)?.let { tr("va con tu tema: {0}", themeName(it)) }, c.r.filter { need[it]!! > 0 }.map { role[it]!! }.takeIf { it.isNotEmpty() }?.let { it.joinToString(tr(" y ")) + tr(" (al deck le falta)") }, if (f.p(k) >= .05) tr("en {0}% de sus decks de torneo", (f.p(k) * 100).roundToInt()) else null, if (heavy && c.cmc <= 2) tr("cuesta poco maná") else null, if (c.l) tr("da maná de tus colores") else null).joinToString().ifEmpty { f.why(k).replaceFirstChar { it.lowercase() } } }
    val weak = spells.map { it to worth(keyOf(it.n), true) }.sortedBy { it.second }
    fun next() = weak.firstOrNull { keyOf(it.first.n) !in gone }
    val basics = main.filter { keyOf(it.n) in BASIC }.sortedByDescending { it.q }; var basicUsed = 0
    fun basicFor(): String? { val miss = f.c.ci.toList().maxByOrNull { ch -> spells.sumOf { c -> i(keyOf(c.n))?.mc?.count { it == ch }?.times(c.q) ?: 0 }.toDouble() / (1 + main.sumOf { c -> i(keyOf(c.n))?.takeIf { it.l }?.let { l -> if (ch in l.pm.substringAfter(':')) c.q else 0 } ?: 0 }) }; return mapOf('W' to "Plains", 'U' to "Island", 'B' to "Swamp", 'R' to "Mountain", 'G' to "Forest")[miss] }
    // 1. tierras: faltan o sobran
    while (more > 0) { val w = next() ?: break; val n = basicFor() ?: break; val k = keyOf(w.first.n); gone += k; val q = minOf(w.first.q, more); out += Change(k, w.first.n, keyOf(n), n, q, whyOut(k), tr("te faltan tierras: llevas {0} y convienen unas {1}", lands, ideal), 0.0, true); more -= q }
    // 2. colores: una tierra básica por una que da dos o más
    fun afford(k: String, q: Int, land: Boolean) = cost(k, q)?.takeIf { it <= left && (lim == null || lim == 0.0 || it <= if (land) purse.perLand * 2 else purse.perCard) }
    val good = cands.filter { k -> f.legal(k) }; fun value(k: String) = worth(k, false) + (if (x.free(k) > 0) .4 else 0.0)
    if (r.color > .12) for (k in good.filter { info[it]!!.l && info[it]!!.pm.substringAfter(':', "").let { m -> if ('*' in m) 9 else f.c.ci.count { it in m } } > 1 }.sortedByDescending { value(it) - if (lim != null) (cost(it, 1) ?: 0.0) * .1 else 0.0 }) {
        if (out.size >= 3) break; val b = basics.firstOrNull { it.q > 4 + basicUsed } ?: break; val p = afford(k, 1, true) ?: continue
        added += k; left -= p; sum += p; basicUsed++; out += Change(keyOf(b.n), b.n, k, x.name[k] ?: info[k]!!.n, 1, tr("solo da un color"), whyIn(k), p, x.free(k) > 0) }
    // 3. las que menos aportan por otras que sí van con el mazo. Con tope, el precio pesa: mejor varias mejoras que una cara
    for (pass in 0 until max) {
        if (out.size >= max) break; val over = more < 0; val w = if (over) null else next() ?: break; val q = w?.first?.q ?: 1
        val best = good.filter { it !in added && !info[it]!!.l && (!rules || it !in GAME_CHANGERS || gcLeft > 0) }.mapNotNull { k -> val p = afford(k, q, false) ?: return@mapNotNull null; Triple(k, p, value(k) - if (lim != null && lim > 0) p / lim * 2.5 else 0.0) }.sortedByDescending { it.third }.take(5)
        val o = if (over) basics.firstOrNull() ?: break else w!!.first; val ok = keyOf(o.n)
        // entre las mejores, la que hace que el deck fluya más: se juegan unas partidas con cada una
        val now = d.with(out); val pick = best.maxByOrNull { (k, _, v) -> v + runGames(now.with(listOf(Change(ok, o.n, k, info[k]!!.n, q, "", "", 0.0, true))), info, r.themes, 250, 3).raw * .06 } ?: break
        val (k, p, v) = pick; if (w != null && v - w.second < .35) break
        if (over) more++ else gone += ok
        val why = whyIn(k); added += k; left -= p; sum += p; if (rules && k in GAME_CHANGERS) gcLeft--; for (ch in info[k]!!.r) need[ch] = need[ch]!! - q; if (!over) for (ch in i(ok)?.r.orEmpty()) need[ch] = need[ch]!! + q
        out += Change(ok, o.n, k, x.name[k] ?: info[k]!!.n, q, if (over) tr("te sobran tierras: llevas {0} y convienen unas {1}", lands, ideal) else whyOut(ok), why, p, x.free(k) >= q)
    }
    return Advice(out, sum)
}
/** El mazo con esos cambios, para volver a simularlo. */
fun Deck.with(l: List<Change>): Deck { var cs = cards
    for (c in l) { cs = cs.mapNotNull { if (keyOf(it.n) == c.out && it.s == "") it.copy(q = it.q - c.q).takeIf { z -> z.q > 0 } else it }; cs = if (cs.any { keyOf(it.n) == c.into && it.s == "" }) cs.map { if (keyOf(it.n) == c.into && it.s == "") it.copy(q = it.q + c.q) else it } else cs + DeckCard(c.inName, c.q) }
    return copy(cards = cs) }
