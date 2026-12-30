package com.mazoteca.app.scan

import com.mazoteca.app.data.*

/** Un renglón leído por la cámara. Posición de 0 a 1 respecto a la vista previa. */
data class OcrLine(val text: String, val x: Float, val y: Float, val w: Float, val h: Float)

/** El marco donde se pone la carta, de 0 a 1 respecto a la vista previa. */
data class Guide(val l: Float, val t: Float, val r: Float, val b: Float)

/** Lo que se alcanzó a leer de una carta. */
data class Reading(val name: String? = null, val set: String? = null, val num: String? = null, val lang: String? = null, val foil: Boolean = false,
    /** Nombre oficial, si coincide con una carta que existe; [score] es qué tanto se parece. */
    val card: String? = null, val score: Double = 0.0, val bottom: List<String> = emptyList(),
    /** Todo lo que se leyó, para comprobar la carta por otros lados. */
    val texts: List<String> = emptyList(),
    /** Tipos leídos a media carta: sirven para descartar un nombre mal leído. */
    val types: Set<String> = emptySet(),
    /** El nombre pudo quedar a medias: hace falta confirmarlo. */
    val loose: Boolean = false,
    /** Lo que dice el dibujo, si es claro. */
    val art: Art? = null,
    /** Ediciones de [card] que llevan ese dibujo: "HOB/193". */
    val alike: Set<String> = emptySet()) {
    val print: String? get() = if (set != null && num != null) "$set/$num" else null
}

private val LANG_CODES = mapOf("EN" to "en", "ES" to "es", "SP" to "es", "FR" to "fr", "DE" to "de", "GE" to "de", "IT" to "it", "PT" to "pt", "JP" to "ja", "JA" to "ja", "KO" to "ko", "KR" to "ko", "RU" to "ru", "CS" to "zhs", "CT" to "zht")
internal val SET_LANG = Regex("(?<![A-Z0-9])([A-Z0-9]{3,5})\\s*([^A-Z0-9\\s]{0,2})\\s*(EN|ES|SP|FR|DE|GE|IT|PT|JP|JA|KO|KR|RU|CS|CT)(?![A-Z0-9])")
internal val NUM_SLASH = Regex("(?<![A-Z0-9])([0-9OISB]{1,4})\\s*/\\s*[0-9OISB]{2,4}(?![0-9])")
internal val NUM_RARITY = Regex("(?<![A-Z0-9])[CURMLTSP]\\s+([0-9OISB]{3,4})(?![A-Z0-9])")
internal val NUM_ALONE = Regex("^\\s*([0-9]{3,4})(?:\\s+[CURMLTSP])?\\s*$")
private val STAR = setOf('★', '☆', '*', '✩', '✶', '⭑', '⋆', '✭', '+', '×', 'X', 'K')
private val SPACED = Regex("(?<![A-Z0-9])([A-Z0-9]{3,5})\\s+([XK])\\s+(EN|ES|FR|DE|IT|PT|JP|KO|RU|CS|CT)(?![A-Z0-9])")
/** Renglón de tipo: nunca es el nombre, aunque en las cartas especiales vaya hasta arriba. */
private val TYPE_LINE = Regex("^(LEGENDARY|BASIC|SNOW|TOKEN|KINDRED|TRIBAL|CREATURE|ARTIFACT|ENCHANTMENT|INSTANT|SORCERY|LAND|PLANESWALKER|BATTLE|CRIATURA|ARTEFACTO|ENCANTAMIENTO|INSTANTANEO|INSTANTÁNEO|CONJURO|TIERRA)\\b.*")

data class SetCode(val set: String, val lang: String, val foil: Boolean)
/** El código va al principio del renglón, si acaso después del número. Así "known to climb it" no pasa por una carta en italiano. */
private val BEFORE = Regex("[^A-Z]{0,14}([CURMLTSP])?[^A-Z0-9]*")
/** Busca "HOB ★ EN". La estrella de las foil suele leerse como *, + o una X pegada: "HOBXEN". */
fun setCodes(t: String, sets: Set<String>): List<SetCode> {
    val out = ArrayList<SetCode>()
    fun first(i: Int) = BEFORE.matches(t.take(i))
    for (m in SPACED.findAll(t)) if (first(m.range.first) && m.groupValues[1] in sets) out += SetCode(m.groupValues[1], LANG_CODES[m.groupValues[3]]!!, true)
    for (w in Regex("[A-Z0-9*+×★☆•]{6,9}").findAll(t)) for (n in 3..5) { if (w.value.length != n + 3 || !first(w.range.first)) continue
        val lang = LANG_CODES[w.value.drop(n + 1)] ?: continue; val c = w.value.take(n); if (c in sets && sets.isNotEmpty()) out += SetCode(c, lang, w.value[n] in STAR) }
    for (m in SET_LANG.findAll(t)) if (first(m.range.first)) fixSet(m.groupValues[1], sets)?.let { s -> if (out.none { it.set == s }) out += SetCode(s, LANG_CODES[m.groupValues[3]]!!, m.groupValues[2].any { it in STAR }) }
    return out
}
private val LEGAL = Regex("(TM|™|©|\\(C\\)|&)?\\s*(TM|™|©|\\(C\\)|&)*\\s*(19|20)[0-9]{2}\\s*WIZARDS.*|(™|©).*$|WIZARDS OF.*$")

internal fun stripLegal(t: String) = t.replace(LEGAL, " ")
internal fun digits(s: String) = s.map { when (it) { 'O' -> '0'; 'I' -> '1'; 'S' -> '5'; 'B' -> '8'; else -> it } }.joinToString("").trimStart('0')

/** La cámara confunde 0 con O, 1 con I, 5 con S, 8 con B…; se busca un código de edición que sí exista. */
fun fixSet(code: String, sets: Set<String>): String? {
    if (sets.isEmpty() || code in sets) return code
    if (code.length > 4) return null // palabras del texto, no códigos
    val alt = mapOf('0' to "ODQ", 'O' to "0QD", 'Q' to "O0", 'D' to "O0", '1' to "IL", 'I' to "1L", 'L' to "1I", '5' to "S", 'S' to "5", '8' to "B", 'B' to "8", '2' to "Z", 'Z' to "2", '6' to "G", 'G' to "6", 'V' to "Y", 'Y' to "V", 'M' to "N", 'N' to "M")
    var level = listOf(code)
    repeat(2) {
        val next = level.flatMap { c -> c.indices.flatMap { i -> alt[c[i]].orEmpty().map { a -> c.replaceRange(i, i + 1, a.toString()) } } }.distinct()
        next.firstOrNull { it in sets }?.let { return it }
        level = next
    }
    return null
}

/** Con [framed] los renglones vienen de la carta enderezada; si no, de toda la vista, y solo valen nombres casi idénticos. */
fun readCard(lines: List<OcrLine>, g: Guide, sets: Set<String>, names: NameIndex? = null, framed: Boolean = true): Reading {
    val w = g.r - g.l; val h = g.b - g.t
    val inside = lines.map { it to ((it.y + it.h / 2 - g.t) / h) }.filter { (l, ry) -> val cx = (l.x + l.w / 2 - g.l) / w; cx in -.08f..1.08f && ry in -.08f..1.08f }
    // sin el costo de maná
    fun clean(t: String) = t.trim().replace(Regex("[^\\p{L}'’\\-, /]+.*$"), "").trim(' ', ',', '-', '/')
    // los pedazos que están a la misma altura son un solo renglón: "Genesis" + "Wave"
    class Row(val y: Float, val ry: Float, val text: String)
    val rows = ArrayList<Row>(); val left = inside.sortedBy { it.second }.toMutableList()
    while (left.isNotEmpty()) { val (f, ry) = left[0]; val same = left.filter { (l, r) -> kotlin.math.abs(r - ry) * h < minOf(f.h, l.h) * .55f }; left.removeAll(same); rows += Row(f.y, ry, same.sortedBy { it.first.x }.joinToString(" ") { it.first.text }) }
    fun word(t: String) = t.count { it.isLetter() } >= 3 && !TYPE_LINE.matches(t.uppercase())
    val name = rows.filter { it.ry < .24f }.map { clean(it.text) }.firstOrNull { word(it) }
    var hit: NameHit? = null; var from = 0f; var loose = false; var size = 0
    // entre dos aciertos parecidos gana el que explica más letras
    fun offer(t: String, min: Double, y: Float, weak: Boolean) { val f = names!!.find(t, min) ?: return; val n = letters(f.name.split(" // ")[0]).length; val old = hit
        if (old == null || f.score > old.score + .08 || (f.score > old.score - .08 && n > size)) { hit = f; size = n; loose = weak || names.isHead(f.name) || letters(t).length > n + 3; if (weak) from = y } }
    if (names != null) {
        if (framed) {
            for (r in rows.filter { it.ry < .24f }) for (t in listOf(clean(r.text), r.text).distinct()) if (word(t) || t.length < 5) offer(t, .78, 0f, false)
            // cartas especiales: el nombre puede ir más abajo y ocupar dos o tres renglones
            if ((hit?.score ?: 0.0) < .9) { val up = rows.filter { it.ry < .5f }.map { clean(it.text) }.filter { t -> t.count { it.isLetter() } >= 2 && !TYPE_LINE.matches(t.uppercase()) }.take(6)
                for (i in up.indices) for (n in 1..3) { if (i + n > up.size) break; val t = up.subList(i, i + n).joinToString(" "); if (letters(t).length >= 6) offer(t, if (n == 1) .86 else .82, 0f, false) } }
        } else for (r in rows.take(12)) { val t = clean(r.text); if (t.length >= 5 && word(t)) { offer(t, .9, r.y, true); if (hit != null) break } }
    }
    val types = rows.filter { if (framed) it.ry in .44f.. .72f else it.y > from }.firstNotNullOfOrNull { r -> typesOf(r.text).ifEmpty { null } } ?: emptySet()
    var low = if (from > 0) lines.filter { it.y > from }.sortedBy { it.y }.takeLast(5).map { it.text } else inside.filter { it.second > .78f }.sortedBy { it.second }.map { it.first.text }
    if (low.none { setCodes(it.uppercase(), sets).isNotEmpty() }) { val l = lines.filter { it.y > g.t + h * .5f }.sortedBy { it.y }.map { it.text }; if (l.any { t -> setCodes(t.uppercase(), sets).any { it.set in sets } }) low = l.takeLast(6) }
    var set: String? = null; var num: String? = null; var lang: String? = null; var foil = false
    for (t in low.map { stripLegal(it.uppercase()) }) {
        if (set == null) setCodes(t, sets).firstOrNull()?.let { set = it.set; lang = it.lang; foil = it.foil }
        if (num == null) (NUM_SLASH.find(t)?.takeIf { (digits(it.value.substringAfter('/').trim()).toIntOrNull() ?: 0) >= 50 } ?: NUM_RARITY.find(t) ?: NUM_ALONE.find(t))?.let { num = digits(it.groupValues[1]).ifEmpty { null } }
    }
    return Reading(name, set, num, lang, foil, hit?.name, hit?.score ?: 0.0, low, lines.map { clean(it.text) }.filter { it.length >= 4 }, types, loose)
}

/** Junta varias lecturas seguidas para no confiar en una sola imagen movida. */
class Votes {
    private val last = ArrayDeque<Reading>()
    fun clear() = last.clear()
    fun add(r: Reading): Reading? {
        if (r.name == null && r.print == null) return null
        last.addLast(r); if (last.size > 10) last.removeFirst()
        val name = last.mapNotNull { it.name }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        last.filter { it.print != null }.groupBy { it.print }.values.maxByOrNull { it.size }?.takeIf { it.size >= 2 }?.let { g -> return g.last().copy(name = name) }
        val byName = last.filter { it.name != null }.groupBy { keyOf(it.name!!) }.values.maxByOrNull { it.size } ?: return null
        // sin edición legible se espera un poco más, por si aparece
        return if (byName.size >= 3) byName.last().copy(set = last.firstNotNullOfOrNull { it.set }, lang = last.firstNotNullOfOrNull { it.lang }) else null
    }
}

/** Parecido entre dos nombres, de 0 a 1. */
fun similar(a: String, b: String): Double {
    val x = keyOf(a).filter { it.isLetterOrDigit() }; val y = keyOf(b).filter { it.isLetterOrDigit() }
    if (x.isEmpty() || y.isEmpty()) return 0.0
    var prev = IntArray(y.length + 1) { it }
    for (i in 1..x.length) {
        val cur = IntArray(y.length + 1); cur[0] = i
        for (j in 1..y.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1)
        prev = cur
    }
    return 1 - prev[y.length].toDouble() / maxOf(x.length, y.length)
}

/** Carta encontrada. [sure]: se reconoció la edición exacta. */
data class Hit(val card: SfCard, val sure: Boolean, val lang: String, val foil: Boolean)

suspend fun findCard(sf: Scryfall, r: Reading): Hit? {
    val lang = r.lang ?: "en"
    if (r.set != null && r.num != null) {
        val c = sf.print(r.set, r.num)
        if (c != null) {
            // El nombre confirma que no se leyó mal el número
            val ok = r.name == null || confirms(c, r) || similar(r.name, c.name.split(" // ")[0]) >= .5 ||
                (lang != "en" && sf.print(r.set, r.num, lang).let { p -> p == null || similar(r.name, (p.printed_name ?: p.card_faces?.firstOrNull()?.printed_name ?: p.name)) >= .5 })
            if (ok) return Hit(c, true, lang, r.foil)
        }
    }
    val name = r.name?.takeIf { it.length >= 3 } ?: return null
    val base = sf.fuzzy(name)?.takeIf { similar(name, it.name.split(" // ")[0]) >= .5 } ?: sf.search("\"$name\" lang:any", "&include_multilingual=true")?.data?.firstOrNull() ?: return null
    val found = mutableListOf<SfCard>()
    if (r.set != null) sf.prints(base.name) { found += it }
    val same = found.filter { it.set.equals(r.set, true) }
    val pick = same.firstOrNull { it.collector_number == r.num } ?: same.firstOrNull() ?: if (base.lang == "en") base else sf.named(base.name) ?: base
    return Hit(pick, same.size == 1, if (r.lang != null) lang else base.lang, r.foil)
}
