package com.mazoteca.app.data

/** Quién encabeza el mazo: nadie, un comandante, o un Oathbreaker con su hechizo insignia. */
enum class Lead { None, Creature, Walker, Uncommon, Oath }

/**
 * Las reglas de armado de cada formato. Agregar uno nuevo es agregar un renglón.
 * [key] es su nombre en Scryfall y [code] la letra con la que se guarda la legalidad en [Info.lf]. Sin [key] no se revisa legalidad.
 */
data class Fmt(val id: String, val key: String, val code: Char, val size: Int, val exact: Boolean, val copies: Int, val side: Int, val lead: Lead, val lands: Int, private val es: String) {
    val about get() = tr(es)
    val hasLead get() = lead != Lead.None
}
val FMTS = listOf(
    Fmt("Commander", "commander", 'c', 100, true, 1, 0, Lead.Creature, 37, "100 cartas con una criatura legendaria al mando. Una copia de cada carta."),
    Fmt("Standard", "standard", 's', 60, false, 4, 15, Lead.None, 24, "60 cartas o más, solo de las colecciones recientes. Hasta 4 copias."),
    Fmt("Pioneer", "pioneer", 'p', 60, false, 4, 15, Lead.None, 24, "60 cartas o más, de Return to Ravnica (2012) en adelante. Hasta 4 copias."),
    Fmt("Modern", "modern", 'm', 60, false, 4, 15, Lead.None, 24, "60 cartas o más, de Octava Edición (2003) en adelante. Hasta 4 copias."),
    Fmt("Legacy", "legacy", 'l', 60, false, 4, 15, Lead.None, 22, "60 cartas o más, de toda la historia, con lista de prohibidas. Hasta 4 copias."),
    Fmt("Vintage", "vintage", 'v', 60, false, 4, 15, Lead.None, 22, "60 cartas o más, de toda la historia. Las restringidas van una sola vez."),
    Fmt("Pauper", "pauper", 'u', 60, false, 4, 15, Lead.None, 22, "60 cartas o más, solo comunes. Hasta 4 copias."),
    Fmt("Brawl", "brawl", 'b', 100, true, 1, 0, Lead.Walker, 38, "100 cartas con una criatura legendaria o planeswalker al mando. Se juega en Arena, uno contra uno."),
    Fmt("Standard Brawl", "standardbrawl", 't', 60, true, 1, 0, Lead.Walker, 24, "60 cartas de Standard con una criatura legendaria o planeswalker al mando. Una copia de cada carta."),
    Fmt("Pauper Commander", "paupercommander", 'e', 100, true, 1, 0, Lead.Uncommon, 37, "100 cartas: 99 comunes y una criatura infrecuente al mando."),
    Fmt("Oathbreaker", "oathbreaker", 'o', 60, true, 1, 0, Lead.Oath, 23, "60 cartas: un planeswalker, su hechizo insignia y 58 más. Una copia de cada carta."),
    Fmt("Premodern", "premodern", 'r', 60, false, 4, 15, Lead.None, 24, "60 cartas o más, de Cuarta Edición a Scourge. Hasta 4 copias."),
    Fmt("Limitado", "", ' ', 40, false, 99, 999, Lead.None, 17, "40 cartas o más, con lo que salió en tus sobres (Draft y Sellado)."),
    Fmt("Otro", "", ' ', 60, false, 999, 999, Lead.None, 24, "Sin reglas: lo que acuerden en tu mesa."),
)
private val BY_ID = FMTS.associateBy { it.id }
val COMMANDER = FMTS[0]
/** Un formato que esta versión no conoce se trata como libre, sin perder su nombre. */
fun fmtOf(id: String) = BY_ID[id] ?: BY_ID["Otro"]!!
val Deck.f get() = fmtOf(fmt)
/** La sección S: "posibles cartas" en los formatos con comandante, sideboard en los demás. */
val Fmt.sideName get() = if (hasLead) tr("Posibles cartas") else "Sideboard"

enum class Legal { Yes, Restricted, Banned, No, Unknown }
/** Guarda la legalidad en pocas letras: "m" legal, "m-" prohibida, "m1" restringida. */
fun packLegal(l: Map<String, String>) = buildString { for (f in FMTS) if (f.key.isNotEmpty()) when (l[f.key]) { "legal" -> append(f.code); "banned" -> append(f.code).append('-'); "restricted" -> append(f.code).append('1') } }
fun Info.legal(f: Fmt): Legal {
    if (f.key.isEmpty()) return Legal.Yes
    if (f === COMMANDER) return if (ok) Legal.Yes else when (lg) { "banned" -> Legal.Banned; "" -> Legal.Unknown; else -> Legal.No }
    if (lf.isEmpty()) return if (tl.isEmpty()) Legal.Unknown else Legal.No
    val i = lf.indexOf(f.code); if (i < 0) return Legal.No
    return when (lf.getOrNull(i + 1)) { '-' -> Legal.Banned; '1' -> Legal.Restricted; else -> Legal.Yes }
}
/** Si puede encabezar un mazo de ese formato. */
fun Info.canLead(f: Fmt) = when (f.lead) { Lead.None -> false; Lead.Creature -> cmd; Lead.Walker -> cmd || "Planeswalker" in tl && "Legendary" in tl; Lead.Uncommon -> cr; Lead.Oath -> "Planeswalker" in tl }

fun rulesOf(d: Deck, x: Index, info: Map<String, Info>): RuleCheck = when { d.f.hasLead -> commanderRules(d, x, info); d.fmt == "Otro" || fmtOf(d.fmt).id != d.fmt -> RuleCheck(emptyList(), false); else -> constructedRules(d, x, info) }

private fun constructedRules(d: Deck, x: Index, info: Map<String, Info>): RuleCheck {
    val f = d.f; val out = mutableListOf<Issue>(); val main = d.cards.filter { it.s != "S" }.sumOf { it.q }; val side = d.cards.filter { it.s == "S" }.sumOf { it.q }
    if (main < f.size) out += Issue(tr("Tiene {0}: {1} pide {2} o más, sin contar el sideboard.", plural(main, tr("carta"), tr("cartas")), tr(f.id), f.size))
    if (side > f.side) out += Issue(tr("El sideboard tiene {0}; el máximo es {1}.", plural(side, tr("carta"), tr("cartas")), f.side))
    val tot = LinkedHashMap<String, Int>(); for (c in d.cards) keyOf(c.n).let { tot[it] = (tot[it] ?: 0) + c.q }
    val rep = mutableListOf<String>(); val res = mutableListOf<String>(); val ban = mutableListOf<String>(); val ill = mutableListOf<String>(); val unk = mutableListOf<String>()
    for ((k, q) in tot) { val a = info[k] ?: continue; val nm = x.name[k] ?: k; if (a.miss) { unk += nm; continue }
        val l = a.legal(f); if (!a.bas && k !in BASIC && q > maxOf(f.copies, if (a.many > 1) a.many else 0)) rep += "$nm ($q)"; if (l == Legal.Restricted && q > 1) res += "$nm ($q)"; if (l == Legal.Banned) ban += nm; if (l == Legal.No) ill += nm }
    if (rep.isNotEmpty()) out += Issue(tr("Máximo {0} copias de cada carta, contando el sideboard, salvo tierras básicas:", f.copies), rep)
    if (res.isNotEmpty()) out += Issue(tr("Restringidas: solo va 1 copia."), res)
    if (ban.isNotEmpty()) out += Issue(tr("Prohibidas en {0}:", f.id), ban)
    if (ill.isNotEmpty()) out += Issue(tr("No son legales en {0}:", f.id), ill)
    if (unk.isNotEmpty()) out += Issue(tr("No encontré estas cartas en Scryfall; revisa cómo están escritas:"), unk)
    return RuleCheck(out, tot.keys.any { k -> info[k].let { it == null || !it.miss && f.key.isNotEmpty() && it.legal(f) == Legal.Unknown } })
}

/** Cuánto se puede gastar en lo que falta comprar, en pesos. */
enum class Budget(val mxn: Double?, private val es: String) {
    Own(0.0, "Solo lo que tengo"), Low(1500.0, "Barato"), Mid(3000.0, "Medio bajo"), High(6000.0, "Medio alto"), Free(null, "Sin límite");
    val label get() = tr(es)
    /** El límite en dólares, que es como vienen los precios. */
    fun usd(rate: Double?): Double? = mxn?.let { if (it == 0.0) 0.0 else it / (rate ?: throw Exception(tr("No se pudo saber el precio del dólar. Revisa tu internet e intenta de nuevo."))) }
}
