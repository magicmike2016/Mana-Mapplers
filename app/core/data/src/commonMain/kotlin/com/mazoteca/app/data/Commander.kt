package com.mazoteca.app.data

import kotlin.math.floor
import kotlin.math.roundToInt

/* Reglas, brackets, análisis y sugerencias de Commander. Mismos criterios que la web. */

val BRACKETS get() = listOf("Exhibition" to tr("Tema y diversión. Sin Game Changers ni combos de dos cartas."), "Battlecruiser" to tr("Partidas largas. Sin Game Changers ni combos de dos cartas."),
    "Clash" to tr("Hasta 3 Game Changers, ninguno de maná rápido. Sin combos de dos cartas."), "High-Power" to tr("Hasta 6 Game Changers, máximo 3 de maná rápido. Sin destrucción masiva de tierras."), "Unlimited" to tr("Sin restricciones. Incluye cEDH."))
private fun keys(vararg n: String) = n.map { keyOf(it) }.toSet()
/** Reglas de brackets del 14 de diciembre de 2026 */
val FAST = keys("Ancient Tomb", "Chrome Mox", "Gaea's Cradle", "Gemstone Caverns", "Grim Monolith", "Lion's Eye Diamond", "Mana Vault", "Mishra's Workshop", "Mox Amber", "Mox Diamond", "Mox Opal", "Serra's Sanctum")
val GAME_CHANGERS = FAST + keys("Aura Shards", "Braids, Cabal Minion", "Cyclonic Rift", "Drannith Magistrate", "Farewell", "Fierce Guardianship", "Force of Will", "Glacial Chasm", "Grand Arbiter Augustin IV", "Humility", "Narset, Parter of Veils", "Notion Thief", "Opposition Agent", "Orcish Bowmasters", "Teferi's Protection", "Tergrid, God of Fright", "The Tabernacle at Pendrell Vale", "Crop Rotation", "Demonic Consultation", "Demonic Tutor", "Enlightened Tutor", "Entomb", "Gamble", "Gifts Ungiven", "Imperial Seal", "Intuition", "Mystical Tutor", "Natural Order", "Survival of the Fittest", "Tainted Pact", "Vampiric Tutor", "Worldly Tutor", "Bolas's Citadel", "Field of the Dead", "Griselbrand", "Jeska's Will", "Mana Drain", "Necropotence", "Rhystic Study", "Seedborn Muse", "Smothering Tithe", "Sylvan Primordial", "The One Ring", "Ad Nauseam", "Displacer Kitten", "Thassa's Oracle", "Underworld Breach")
val LAND_WIPE = keys("Armageddon", "Ravages of War", "Catastrophe", "Decree of Annihilation", "Jokulhaups", "Obliterate", "Ruination", "Sunder", "Impending Disaster", "Wildfire", "Destructive Force", "Boom // Bust", "Cataclysm", "Winter Orb", "Static Orb", "Rising Waters", "Hokori, Dust Drinker", "Tangle Wire", "Epicenter", "Global Ruin", "Burning of Xinye", "Devastation", "Fall of the Thran", "Keldon Firebombers", "Myojin of Infinite Rage", "Worldfire", "Apocalypse", "Bend or Break", "Back to Basics", "Blood Moon", "Magus of the Moon", "Contamination", "Infernal Darkness", "Stasis", "Hall of Gemstone")
val UNBAN = setOf("griselbrand", "sylvan primordial")
private val CORE = listOf("Sol Ring", "Arcane Signet")
private val STAPLES = mapOf(
    "" to listOf("Fellwar Stone", "Mind Stone", "Thought Vessel", "Wayfarer's Bauble", "Commander's Sphere", "Lightning Greaves", "Swiftfoot Boots", "Skullclamp", "Solemn Simulacrum", "Burnished Hart", "Everflowing Chalice", "Hedron Archive", "Unstable Obelisk", "Mind's Eye", "Idol of Oblivion", "Myriad Landscape", "Evolving Wilds", "Terramorphic Expanse"),
    "W" to listOf("Swords to Plowshares", "Path to Exile", "Generous Gift", "Wrath of God", "Mentor of the Meek", "Esper Sentinel", "Return to Dust", "Sun Titan", "Land Tax", "Austere Command"),
    "U" to listOf("Counterspell", "Arcane Denial", "Brainstorm", "Ponder", "Preordain", "Mystic Remora", "Pongify", "Rapid Hybridization", "Fact or Fiction", "Negate"),
    "B" to listOf("Feed the Swarm", "Infernal Grasp", "Deadly Rollick", "Toxic Deluge", "Night's Whisper", "Sign in Blood", "Phyrexian Arena", "Village Rites", "Read the Bones", "Damnation"),
    "R" to listOf("Chaos Warp", "Blasphemous Act", "Lightning Bolt", "Faithless Looting", "Big Score", "Unexpected Windfall", "Vandalblast", "Abrade", "Wheel of Misfortune", "Dockside Extortionist"),
    "G" to listOf("Cultivate", "Kodama's Reach", "Rampant Growth", "Nature's Lore", "Three Visits", "Farseek", "Beast Within", "Nature's Claim", "Eternal Witness", "Harmonize", "Llanowar Elves", "Birds of Paradise", "Sakura-Tribe Elder", "Heroic Intervention"),
    "M" to listOf("Command Tower", "Exotic Orchard", "Path of Ancestry"),
)
val COLOR_NAMES get() = mapOf('W' to tr("blanco"), 'U' to tr("azul"), 'B' to tr("negro"), 'R' to tr("rojo"), 'G' to tr("verde"), 'C' to tr("incoloras"))

/** Las que van en casi cualquier mazo: no dicen nada de qué comandante te conviene. */
val ALL_STAPLES: Set<String> by lazy { (STAPLES.values.flatten() + CORE).map { keyOf(it) }.toSet() }
fun staples(c: Info) = STAPLES[""]!! + c.ci.flatMap { STAPLES[it.toString()].orEmpty() } + if (c.ci.length > 1) STAPLES["M"]!! else emptyList()
fun Index.freeKeys() = own.keys.filter { it !in BASIC && free(it) > 0 }.sorted()

/* ---------- reglas ---------- */
data class Issue(val text: String, val cards: List<String> = emptyList())
data class RuleCheck(val issues: List<Issue>, val pending: Boolean)

fun commanderRules(d: Deck, x: Index, info: Map<String, Info>): RuleCheck {
    val f = d.f; val oath = f.lead == Lead.Oath; val out = mutableListOf<Issue>(); fun add(t: String, cs: List<String> = emptyList()) { out += Issue(t, cs) }
    val main = d.cards.filter { it.s != "S" }; val n = main.sumOf { it.q }; val cmds = d.cards.filter { it.s == "C" }
    if (n != f.size) { val k = kotlin.math.abs(n - f.size); add(tr("Tiene {0}: le {1}. {2} pide exactamente {3}, con el comandante.", plural(n, tr("carta"), tr("cartas")), if (n > f.size) (if (k == 1) tr("sobra 1") else tr("sobran {0}", k)) else if (k == 1) tr("falta 1") else tr("faltan {0}", k), f.id, f.size)) }
    fun i(name: String) = info[keyOf(name)]
    if (oath) { val pw = cmds.filter { i(it.n)?.canLead(f) == true }; val sp = cmds.filter { i(it.n)?.ty.let { t -> t == "Instant" || t == "Sorcery" } }; val known = cmds.all { i(it.n) != null }
        if (known && (pw.size != 1 || sp.size != 1 || cmds.size != 2)) add(tr("Oathbreaker lleva al mando un planeswalker y un hechizo insignia (instantáneo o conjuro). Márcalos en Elegir comandante."), cmds.map { it.n }) }
    else if (cmds.isEmpty()) add(tr("No tiene comandante marcado."))
    else if (cmds.size > 2) add(tr("Tiene {0} comandantes. Solo se permiten 2 si tienen Partner, Background u otra habilidad que lo permita.", cmds.size), cmds.map { it.n })
    val tot = LinkedHashMap<String, Int>(); for (c in main) keyOf(c.n).let { tot[it] = (tot[it] ?: 0) + c.q }
    for (c in cmds) if (c.q > 1) add(tr("El comandante va una sola vez: {0} tiene {1} copias.", c.n, c.q), listOf(c.n))
    val ci = cmds.flatMap { (i(it.n)?.ci ?: "").toList() }.toSet(); val ciKnown = cmds.isNotEmpty() && cmds.all { c -> i(c.n)?.miss == false }
    if (!oath) for (c in cmds) { val a = i(c.n) ?: continue; if (!a.miss && !a.canLead(f) && !(a.bg && cmds.any { i(it.n)?.pt == "chooser" })) add(if (f.lead == Lead.Uncommon) tr("{0} no puede ser comandante: no es una criatura.", c.n) else tr("{0} no puede ser comandante: no es una criatura legendaria.", c.n), listOf(c.n)) }
    if (cmds.size == 2 && !oath) { val a = i(cmds[0].n); val b = i(cmds[1].n)
        fun ok(p: Info, q: Info) = p.pt == "partner" && q.pt == "partner" || p.pt == "with:" + q.n || p.pt == "friends" && q.pt == "friends" || p.pt == "chooser" && q.bg || p.pt == "companion" && q.doc
        if (a != null && b != null && !a.miss && !b.miss && !ok(a, b) && !ok(b, a)) add(tr("{0} y {1} no pueden ir juntos: los dos necesitan Partner (o uno Choose a Background y el otro ser Background).", cmds[0].n, cmds[1].n), cmds.map { it.n }) }
    val rep = mutableListOf<String>(); val ban = mutableListOf<String>(); val ill = mutableListOf<String>(); val off = mutableListOf<String>(); val unk = mutableListOf<String>()
    for ((k, q) in tot) {
        val a = info[k] ?: continue; val nm = x.name[k] ?: k
        if (a.miss) { unk += nm; continue }
        if (!a.bas && k !in BASIC && q > a.many) rep += "$nm ($q)"
        when (a.legal(f)) { Legal.Banned -> ban += nm; Legal.No -> ill += nm
            // en Pauper Commander, las infrecuentes que solo sirven de comandante
            Legal.Restricted -> if (f.lead == Lead.Uncommon && cmds.none { keyOf(it.n) == k }) ill += nm; else -> {} }
        if (ciKnown && a.ci.any { it !in ci } && cmds.none { keyOf(it.n) == k }) off += nm
    }
    if (rep.isNotEmpty()) add(tr("Repetidas: solo va 1 copia de cada carta, salvo tierras básicas."), rep)
    if (ban.isNotEmpty()) add(tr("Prohibidas en {0}:", f.id), ban)
    if (ill.isNotEmpty()) add(tr("No son legales en {0}:", f.id), ill)
    if (off.isNotEmpty()) add(tr("Fuera de la identidad de color de tu comandante ({0}):", ci.joinToString { COLOR_NAMES[it] ?: "" }.ifEmpty { tr("incoloro") }), off)
    if (unk.isNotEmpty()) add(tr("No encontré estas cartas en Scryfall; revisa cómo están escritas:"), unk)
    return RuleCheck(out, tot.keys.any { it !in info })
}

/* ---------- bracket ---------- */
data class Bracket(val n: Int, val label: String, val why: String, val gc: List<String>)

fun bracketOf(cards: List<DeckCard>, info: Map<String, Info>, sb: SbResult? = null): Bracket {
    val ks = cards.map { keyOf(it.n) }; val gc = cards.filter { keyOf(it.n) in GAME_CHANGERS }.map { it.n }; val fast = ks.count { it in FAST }; val ml = ks.any { it in LAND_WIPE }; val xt = ks.count { info[it]?.x == true }
    val b = when {
        ml || gc.size > 6 || fast > 3 -> Bracket(5, "5 · Unlimited", if (ml) tr("Tiene destrucción masiva de tierras.") else if (gc.size > 6) tr("Tiene {0} Game Changers (más de 6).", gc.size) else tr("Tiene {0} cartas de maná rápido (más de 3).", fast), gc)
        gc.size > 3 || fast > 0 -> Bracket(4, "4 · High-Power", if (gc.size > 3) tr("Tiene {0} Game Changers (más de 3).", gc.size) else tr("Tiene maná rápido, que no se permite en Clash."), gc)
        gc.isNotEmpty() || xt > 1 -> Bracket(3, "3 · Clash", if (gc.isNotEmpty()) tr("Tiene {0}.", plural(gc.size, "Game Changer", "Game Changers")) else tr("Tiene varios turnos extra."), gc)
        else -> Bracket(2, tr("1–2 · Exhibition o Battlecruiser"), tr("No tiene Game Changers, maná rápido ni destrucción masiva de tierras."), gc)
    }
    val two = sb?.combos.orEmpty().filter { it.definitelyTwoCard }
    return if (two.isNotEmpty() && b.n < 4) b.copy(n = 4, label = "4 · High-Power", why = tr("Tiene {0} de dos cartas ({1}); desde el bracket 4 se permiten. {2}", if (two.size > 1) tr("{0} combos", two.size) else tr("un combo"), two[0].names.joinToString(" + "), b.why)) else b
}

/* ---------- números del deck ---------- */
data class Gauge(val label: String, val n: Int, val low: Boolean, val high: Boolean, val tip: String)
data class DeckNumbers(val total: Int, val curve: List<Int>, val avg: Double, val gauges: List<Gauge>, val types: List<Pair<String, Int>>, val colors: List<Pair<Char, Int>>, val missing: Int)

fun numbersOf(d: Deck, info: Map<String, Info>): DeckNumbers {
    data class R(val c: DeckCard, val k: String, val i: Info?)
    val all = d.cards.filter { it.s != "S" }.map { R(it, keyOf(it.n), info[keyOf(it.n)]) }
    fun land(r: R) = r.i?.l == true || r.k in BASIC
    val non = all.filter { !land(it) && it.i != null && !it.i.miss && it.c.s != "C" }; val nn = non.sumOf { it.c.q }
    val curve = IntArray(8); for (r in non) curve[minOf(7, floor(r.i!!.cmc).toInt())] += r.c.q
    fun role(ch: Char) = all.filter { it.i?.r?.contains(ch) == true }.sumOf { it.c.q }
    fun g(l: String, n: Int, a: Int, b: Int, t: String) = Gauge(l, n, low = (n < a), high = (n > b), tip = t)
    // los números de siempre son para 100 cartas; en 60 o 40 se ajustan
    val sz = d.f.size; val hundred = sz == 100; val lo = d.f.lands - if (hundred) 1 else 2; fun z(v: Int) = if (hundred) v else maxOf(1, (v * sz + 60) / 100)
    val types = HashMap<String, Int>(); for (r in all) (r.i?.ty?.ifEmpty { null } ?: if (r.k in BASIC) "Land" else null)?.let { types[it] = (types[it] ?: 0) + r.c.q }
    val cols = HashMap<Char, Int>(); for (r in non) for (ch in r.i!!.ci.ifEmpty { "C" }) cols[ch] = (cols[ch] ?: 0) + r.c.q
    return DeckNumbers(all.sumOf { it.c.q }, curve.toList(), if (nn > 0) non.sumOf { it.i!!.cmc * it.c.q } / nn else 0.0,
        listOf(g(tr("Tierras"), all.filter { land(it) }.sumOf { it.c.q }, lo, if (hundred) 39 else d.f.lands + 2, if (hundred) tr("Lo usual en Commander es 36 a 38.") else tr("Lo usual es {0} a {1}.", d.f.lands - 2, d.f.lands + 1)),
            g(tr("Ramp (maná extra)"), role('m'), if (d.f.hasLead) z(9) else 0, 99, tr("Se recomiendan unas {0} para acelerar.", z(10))), g(tr("Robar cartas"), role('d'), if (d.f.hasLead) z(9) else 3, 99, tr("Se recomiendan unas {0} para no quedarte sin cartas.", if (d.f.hasLead) z(10) else 4)),
            g(tr("Removal puntual"), role('r'), z(7), 99, tr("Se recomiendan unas {0} para quitar amenazas.", z(8))), g(tr("Borrar la mesa"), role('w'), if (d.f.hasLead) minOf(2, z(2)) else 0, 99, tr("Se recomiendan 2 o 3.")))
            .filter { it.n > 0 || it.low },
        TYPES.mapNotNull { (t, l) -> types[t]?.let { l to it } }, cols.toList().sortedByDescending { it.second }, all.count { it.i == null || it.i.miss })
}

/* ---------- qué tan bien va una carta en un mazo ---------- */
/**
 * Junta lo que se sabe: torneos, mazos oficiales, popularidad y, sobre todo, si comparte [themes] con el mazo.
 * Sin comandante ([ck] vacío) [c] solo trae los colores.
 */
class Fit(val ck: String, val c: Info, val prof: Profile, pre: List<PreDeck>, val pop: List<String>, val info: Map<String, Info>, val fmt: Fmt = COMMANDER, val themed: List<String> = emptyList(), val themes: List<String> = mainThemes(c.themes), val duals: List<String> = emptyList()) {
    val pct = prof.cards.associate { it.k to it.p }
    val official = if (ck.isEmpty()) emptySet() else officialCards(ck, pre).map { keyOf(it) }.toSet()
    val classic = staples(c).map { keyOf(it) }.toSet()
    private fun ranks(l: List<String>) = l.withIndex().associate { (i, k) -> k to 1.0 - i.toDouble() / l.size }
    val rank = ranks(pop); private val near = ranks(themed); private val land = ranks(duals)
    private val memo = HashMap<String, Double>()
    fun p(k: String) = pct[k] ?: 0.0
    fun r(k: String) = rank[k] ?: 0.0
    fun syn(k: String) = memo.getOrPut(k) { info[k]?.let { synergy(themes, it) } ?: 0.0 }
    fun score(k: String) = p(k) * 3 + (if (k in official) .7 else 0.0) + (if (k in classic) .5 else 0.0) + r(k) * .4 + syn(k) * .8 + (near[k] ?: 0.0) * .3 + (land[k] ?: 0.0) * .4
    fun inColors(i: Info) = i.ci.all { it in c.ci }
    fun legal(k: String) = info[k]?.let { !it.miss && inColors(it) && it.legal(fmt).let { l -> l == Legal.Yes || l == Legal.Restricted && fmt.lead != Lead.Uncommon } } == true && k != ck && k !in BASIC
    fun theme(k: String) = info[k]?.let { sharedTheme(themes, it) }
    fun why(k: String): String { val t = theme(k)?.let { tr("Va con tu tema: {0}", themeName(it)) }
        return when { p(k) >= .05 -> tr("En {0}% de sus decks de torneo", (p(k) * 100).roundToInt()); t != null -> t; p(k) >= .01 -> tr("En {0}% de sus decks de torneo", (p(k) * 100).roundToInt()); k in official -> tr("Viene en su mazo oficial"); info[k]?.l == true && k in land -> tr("Da maná de tus colores"); r(k) > .5 -> tr("Muy jugada en sus colores"); k in classic -> tr("Clásica en esos colores"); else -> tr("Va con sus colores") } }
}
fun officialCards(ck: String, pre: List<PreDeck>) = pre.filter { d -> d.m.any { keyOf(it) == ck } }.flatMap { d -> d.cards.map { it.n } }

/** Junta todo lo que se sabe de un comandante; carga las cartas que falten. Con [cheap] busca además cartas de ese precio o menos. */
suspend fun Oracle.fit(commander: String, extra: List<String>, pool: List<String>? = null, fmt: Fmt = COMMANDER, cheap: Double? = null, second: String? = null, onStep: (String) -> Unit = {}): Fit {
    load(listOfNotNull(commander, second)); val ck = keyOf(commander); val c0 = info[ck]
    if (c0 == null || c0.miss) throw Exception(tr("No encontré a {0} en Scryfall.", commander))
    val c2 = second?.let { info[keyOf(it)] }?.takeIf { !it.miss }
    val c = if (c2 == null) c0 else c0.copy(ci = "WUBRG".filter { it in c0.ci || it in c2.ci }, th = (c0.themes + c2.themes).distinct().joinToString(" "))
    val prof = if (fmt === COMMANDER) profile(ck) else Profile(); val pre = preconsOrNone()
    load(prof.cards.map { it.n } + officialCards(ck, pre) + staples(c) + CORE + extra) { a, b -> onStep(tr("Revisando cartas: {0} de {1}…", a, b)) }
    // si su texto no deja claro el tema, se saca de sus mazos oficiales y de torneo
    val th = mainThemes(c.themes).ifEmpty { deckThemes((officialCards(ck, pre).map { keyOf(it) } + prof.cards.filter { it.p >= .3 }.map { it.k }).distinct().mapNotNull { k -> info[k]?.let { it to 1 } }, 2) }; if (pool != null) return Fit(ck, c, prof, pre, pool, info, fmt, emptyList(), th)
    return gather(c, fmt, th, cheap, onStep) { pop, near, lands -> Fit(ck, c, prof, pre, pop, info, fmt, near, th, lands) }
}
private suspend fun Oracle.gather(c: Info, fmt: Fmt, th: List<String>, cheap: Double?, onStep: (String) -> Unit, done: (List<String>, List<String>, List<String>) -> Fit): Fit {
    onStep(if (th.isEmpty()) tr("Buscando cartas de sus colores…") else tr("Buscando cartas de {0}…", th.take(2).joinToString { themeName(it) }))
    suspend fun both(f: suspend (Double?) -> List<String>) = (f(null) + if (cheap != null) f(cheap) else emptyList()).distinct()
    val pop = both { popular(c.ci, fmt, it) }; val near = both { themed(c.ci, th, fmt, it) }; val lands = both { duals(c.ci, fmt, it) }
    return done(pop, near, lands)
}
/** Lo mismo para un mazo sin comandante: sus colores y de qué trata. */
suspend fun Oracle.fitColors(ci: String, themes: List<String>, fmt: Fmt, extra: List<String>, cheap: Double? = null, onStep: (String) -> Unit = {}): Fit {
    load(extra) { a, b -> onStep(tr("Revisando cartas: {0} de {1}…", a, b)) }; val c = Info("", ci)
    return gather(c, fmt, themes, cheap, onStep) { pop, near, lands -> Fit("", c, Profile(), emptyList(), pop, info, fmt, near, themes, lands) }
}
/** Para un mazo que ya existe, con o sin comandante. */
suspend fun Oracle.fitDeck(d: Deck, extra: List<String>, cheap: Double? = null, onStep: (String) -> Unit = {}): Fit {
    val names = d.cards.map { it.n }; load(names); val cs = d.cards.filter { it.s == "C" }
    if (d.f.hasLead && cs.isNotEmpty()) { val lead = cs.firstOrNull { info[keyOf(it.n)]?.canLead(d.f) == true } ?: cs[0]; return fit(lead.n, names + extra, null, d.f, cheap, if (d.f.lead == Lead.Oath) null else cs.firstOrNull { it !== lead }?.n, onStep) }
    val l = d.main().mapNotNull { c -> info[keyOf(c.n)]?.takeIf { !it.miss }?.let { it to c.q } }
    return fitColors("WUBRG".filter { ch -> l.any { ch in it.first.ci } }, deckThemes(l), d.f, names + extra, cheap, onStep)
}

/* ---------- ideas para completar ---------- */
data class Idea(val k: String, val n: String, val why: String)
data class Ideas(val own: List<Idea>, val buy: List<Idea>, val cmd: String, val decks: Int)

fun ideasFor(d: Deck, x: Index, f: Fit): Ideas {
    val inDeck = d.cards.map { keyOf(it.n) }.toSet()
    val all = (f.pct.keys + f.official + f.classic + CORE.map { keyOf(it) } + x.freeKeys() + f.pop + f.themed).filter { f.legal(it) && it !in inDeck && it !in LAND_WIPE }.sortedWith(compareByDescending<String> { f.score(it) }.thenBy { it })
    fun idea(k: String) = Idea(k, x.name[k] ?: f.info[k]!!.n, f.why(k))
    val free = all.filter { x.free(it) > 0 }; val good = free.filter { f.score(it) > 0 }
    return Ideas((if (good.size >= 6) good else free).take(24).map(::idea), all.filter { (x.own[it] ?: 0) == 0 && f.score(it) >= .5 }.take(24).map(::idea), f.c.n, f.prof.decks)
}

/* ---------- cambios sugeridos ---------- */
data class Swap(val out: String, val outName: String, val into: String, val inName: String, val side: Boolean, val whyIn: String, val whyOut: String)
data class Swaps(val list: List<Swap>, val checked: Int, val decks: Int)

fun swapCandidates(d: Deck, x: Index, useCollection: Boolean): List<String> {
    val main = d.main().map { keyOf(it.n) }.toSet()
    return (d.cards.filter { it.s == "S" }.map { keyOf(it.n) } + if (useCollection) x.freeKeys() else emptyList()).distinct().filter { it !in main }
}

/** Cuántas cartas de cada papel conviene llevar, según el tamaño del mazo. */
fun needFor(f: Fmt): MutableMap<Char, Int> = if (!f.hasLead) mutableMapOf('m' to 0, 'd' to 4, 'r' to if (f.size == 40) 4 else 7, 'w' to 0) else if (f.size == 100) mutableMapOf('m' to 10, 'd' to 10, 'r' to 8, 'w' to 2) else mutableMapOf('m' to 6, 'd' to 6, 'r' to 6, 'w' to 1)

fun swapsFor(d: Deck, x: Index, f: Fit, cand: List<String>): Swaps {
    val info = f.info; val main = d.main().filter { it.s != "C" }; val side = d.cards.filter { it.s == "S" }.map { keyOf(it.n) }.toSet()
    val need = needFor(f.fmt); for (c in main) for (ch in info[keyOf(c.n)]?.r ?: "") need[ch] = need[ch]!! - c.q
    fun sc(k: String, inDeck: Boolean): Double { val i = info[k]; if (i == null || i.miss) return 0.0
        var v = f.p(k) * 3 + f.r(k) * .4 + (if (k in f.official) .4 else 0.0) + f.syn(k) * .7
        for (ch in i.r) v += if (need[ch]!! + (if (inDeck) 1 else 0) > 0) .5 else .1
        return if (i.cmc >= 6) v - .25 else v }
    val role = mapOf('m' to tr("da maná extra"), 'd' to tr("roba cartas"), 'r' to tr("quita amenazas"), 'w' to tr("borra la mesa"))
    fun whyIn(k: String): String { val rs = info[k]!!.r.filter { need[it]!! > 0 }.map { role[it]!! }
        return listOfNotNull(if (f.p(k) >= .01) tr("en {0}% de sus decks de torneo", (f.p(k) * 100).roundToInt()) else null, f.theme(k)?.let { tr("va con tu tema: {0}", themeName(it)) }, if (rs.isNotEmpty()) rs.joinToString(tr(" y ")) + tr(" (al deck le falta)") else null, if (f.r(k) > .6) tr("muy jugada en sus colores") else null, if (k in f.official) tr("viene en su mazo oficial") else null).joinToString().ifEmpty { tr("va con sus colores") } }
    fun whyOut(k: String): String = listOfNotNull(if (f.prof.decks > 0) (if (f.p(k) >= .01) tr("solo en {0}% de sus decks de torneo", (f.p(k) * 100).roundToInt()) else tr("casi no se juega con este comandante")) else null, if (f.themes.isNotEmpty() && f.syn(k) == 0.0) tr("no ayuda a tu tema") else null, info[k]?.cmc?.takeIf { it >= 6 }?.let { tr("cuesta {0} de maná", it.toInt()) }).joinToString().ifEmpty { tr("es de las que menos aporta") }
    val weak = main.map { keyOf(it.n) }.distinct().filter { k -> info[k]?.let { !it.miss && !it.l } == true && k !in BASIC }.map { it to sc(it, true) }.sortedBy { it.second }
    val used = HashSet<String>(); val out = mutableListOf<Swap>()
    for ((k, v) in cand.filter { f.legal(it) && !info[it]!!.l }.map { it to sc(it, false) }.sortedByDescending { it.second }) {
        val w = weak.firstOrNull { it.first !in used && v - it.second >= .3 } ?: continue
        used += w.first; out += Swap(w.first, x.nameOf(w.first), k, x.name[k] ?: info[k]!!.n, k in side, whyIn(k), whyOut(w.first)); if (out.size >= 8) break
    }
    return Swaps(out, cand.size, f.prof.decks)
}

/* ---------- arma tu mazo ---------- */
/** Una lista que todavía no es tuya: propuesta, mazo oficial, de torneo o compartida. */
data class Proposal(val name: String, val cards: List<DeckCard>, val from: String, val note: String = "", val url: String = "", val credit: Boolean = false, val must: Set<String> = emptySet(), val sug: Set<String> = emptySet(), val fmt: String = "Commander", val why: Map<String, String> = emptyMap()) {
    fun deck(id: String = "", col: Int = 0) = Deck(id, name, fmt, col, cards.groupBy { keyOf(it.n) + "|" + it.s }.values.map { g -> g[0].copy(q = g.sumOf { it.q }) })
}

/** Cuántas cartas de una lista tienes libres, en otros decks, o no tienes. */
data class Match(val total: Int, val free: Int, val busy: Int, val have: List<String>) { val miss get() = total - free - busy }
fun Index.match(need: Map<String, Need>): Match {
    var t = 0; var f = 0; var b = 0; val have = mutableListOf<String>()
    for ((k, v) in need) { t += v.q; val z = minOf(v.q, maxOf(0, free(k))); f += z; if (z > 0) have += v.n; b += minOf(v.q - z, inUse(k)) }
    return Match(t, f, b, have)
}
