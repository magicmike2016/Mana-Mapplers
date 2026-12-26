package com.mazoteca.app.scan

import com.mazoteca.app.data.*

/* ---------- qué partes de la imagen se leen ---------- */

/** Franja a leer, de 0 a 1 respecto a la vista previa. [width]: píxeles de ancho a los que conviene llevarla. */
data class Zone(val l: Float, val t: Float, val r: Float, val b: Float, val width: Int)

/** Leer dos franjas chicas es varias veces más rápido que leer la imagen completa. */
fun nameZone(g: Guide): Zone { val w = g.r - g.l; val h = g.b - g.t; return Zone((g.l - w * .06f).coerceAtLeast(0f), (g.t - h * .06f).coerceAtLeast(0f), (g.r + w * .06f).coerceAtMost(1f), g.t + h * .2f, 960) }
fun editionZone(g: Guide): Zone { val w = g.r - g.l; val h = g.b - g.t; return Zone((g.l - w * .06f).coerceAtLeast(0f), g.t + h * .82f, (g.r + w * .06f).coerceAtMost(1f), (g.b + h * .07f).coerceAtMost(1f), 1600) }
/** Mitad de arriba: en muchas cartas especiales el nombre va más abajo, en dos renglones o con letras enormes. */
fun upperZone(g: Guide): Zone { val n = nameZone(g); return Zone(n.l, n.t, n.r, g.t + (g.b - g.t) * .52f, 960) }
fun wideZone(g: Guide) = Zone(0f, (g.t - .08f).coerceAtLeast(0f), 1f, (g.b + .1f).coerceAtMost(1f), 1280)

/* ---------- nombres de todas las cartas, guardados en el teléfono ---------- */

data class NameHit(val name: String, val score: Double)

/** Reconoce el nombre sin internet, aunque la cámara se equivoque en alguna letra. */
class NameIndex(names: List<String>) {
    private val full = ArrayList<String>(); private val keys = ArrayList<String>()
    private val exact = HashMap<String, String>(names.size * 2)
    private val byLen = HashMap<Int, MutableList<Int>>()
    private val memo = LinkedHashMap<String, NameHit?>()
    val size get() = full.size
    init {
        for (n in names) for ((i, f) in n.split(" // ").withIndex()) {
            val k = letters(f); if (k.isEmpty() || (i > 0 && k in exact)) continue
            if (i == 0) exact[k] = n else exact.getOrPut(k) { n }
            byLen.getOrPut(k.length) { mutableListOf() } += keys.size; keys += k; full += n
        }
    }
    /** [min]: parecido mínimo, de 0 a 1. */
    fun find(raw: String, min: Double = .78): NameHit? {
        val id = "$min|$raw"; if (id in memo) return memo[id]
        if (memo.size > 300) memo.clear()
        val a = letters(raw); var best = search(a, min)
        // el costo de maná a veces se pega al final como letras sueltas
        if (best == null || best.score < 1.0) { val w = raw.trim().split(Regex("\\s+")); var cut = w.size
            while (cut > 1 && w[cut - 1].length <= 2) { cut--; val b = search(letters(w.take(cut).joinToString(" ")), min); if (b != null && b.score > (best?.score ?: 0.0)) best = b } }
        memo[id] = best; return best
    }
    private fun search(a: String, min: Double): NameHit? {
        if (a.length < 2) return null
        exact[a]?.let { return NameHit(it, 1.0) }
        if (a.length < 5) return null
        var lim = ((1 - min) * a.length).toInt(); if (a.length <= 6) lim = minOf(lim, 1); if (lim <= 0) return null
        var best = lim + 1; var at = -1; var tie = false
        // primero los del mismo largo: así el límite baja pronto y se descarta casi todo
        for (off in 0..lim) for (len in if (off == 0) intArrayOf(a.length) else intArrayOf(a.length - off, a.length + off)) {
            if (off > best) break
            for (i in byLen[len] ?: continue) { val d = distance(a, keys[i], best); if (d < best) { best = d; at = i; tie = false } else if (d == best && at >= 0 && full[i] != full[at]) tie = true }
        }
        if (at < 0 || best > lim) return null
        val s = 1 - best.toDouble() / maxOf(a.length, keys[at].length)
        return NameHit(full[at], if (tie) minOf(s, .8) else s)
    }
    private var p = IntArray(64); private var c = IntArray(64)
    /** Letras distintas entre dos nombres; se rinde al pasar de [lim]. */
    private fun distance(a: String, b: String, lim: Int): Int {
        if (b.length >= p.size) { p = IntArray(b.length + 32); c = IntArray(b.length + 32) }
        for (j in 0..b.length) p[j] = j
        for (i in 1..a.length) {
            c[0] = i; var low = i; val x = a[i - 1]
            for (j in 1..b.length) { val v = minOf(p[j] + 1, c[j - 1] + 1, p[j - 1] + if (x == b[j - 1]) 0 else 1); c[j] = v; if (v < low) low = v }
            if (low > lim) return lim + 1
            val t = p; p = c; c = t
        }
        return p[b.length]
    }
}
fun letters(s: String) = keyOf(s).filter { it.isLetterOrDigit() }

/* ---------- de qué edición es ---------- */

/** Las ediciones de la carta, de la más a la menos probable. [sure]: la primera es, sin duda razonable. */
data class Pick(val ranked: List<SfCard>, val sure: Boolean)

private val YEAR = Regex("(?<![0-9])(199[3-9]|20[0-4][0-9])(?![0-9])")
private val LANG_END = Regex("^.?.?(EN|ES|SP|FR|DE|GE|IT|PT|JP|JA|KO|KR|RU|CS|CT)$")
private val ANY_NUM = Regex("(?<![A-Z0-9])(0[0-9OISB]{2,3})(?![A-Z0-9])")

/**
 * Junta todas las pistas del renglón de abajo (edición, número, año, artista) y las compara solo con las ediciones que existen de esa carta.
 * Por eso basta con leer una parte: un número o un código a medias casi siempre deja una sola posible.
 */
fun pickPrint(prints: List<SfCard>, frames: List<List<String>>): Pick {
    if (prints.size <= 1) return Pick(prints, prints.isNotEmpty())
    val codes = prints.map { it.set.uppercase() }.toSet(); val nums = prints.map { it.collector_number.uppercase() }.toSet()
    val set = HashMap<String, Int>(); val num = HashMap<String, Int>(); val year = HashMap<Int, Int>(); val art = HashMap<String, Int>()
    fun <K> MutableMap<K, Int>.up(k: K, n: Int = 1) { this[k] = (this[k] ?: 0) + n }
    val artists = prints.mapNotNull { it.artist }.toSet().associateWith { a -> a.split(" & ")[0].split(" ").last().let { letters(it) } }.filterValues { it.length >= 4 }
    for (f in frames) for (raw in f) {
        val u = raw.uppercase()
        if (u.contains("WIZ") || u.contains('©') || u.contains("COAST") || u.contains('™')) YEAR.findAll(u).lastOrNull()?.let { year.up(it.value.toInt()) }
        val t = stripLegal(u); if (t.isBlank()) continue
        val hits = HashSet<String>()
        setCodes(t, codes).forEach { hits += it.set }
        t.split(Regex("[^A-Z0-9]+")).filter { it.isNotEmpty() }.forEachIndexed { i, w ->
            for (c in codes) if (i < 2 && w == c && "ILLUS" !in t) hits += c else if (w.length in c.length + 2..c.length + 4 && w.startsWith(c) && LANG_END.matches(w.drop(c.length))) hits += c
        }
        hits.forEach { set.up(it) }
        val slash = NUM_SLASH.find(t)
        // 10/10 es fuerza y resistencia, no un número de carta
        val good = slash?.let { m -> val total = digits(m.value.substringAfter('/').trim()).toIntOrNull() ?: 0; if (total >= 50) digits(m.groupValues[1]).ifEmpty { null } else null }
        if (good != null) num.up(good, 4) else (NUM_RARITY.find(t) ?: ANY_NUM.find(t))?.let { num.up(digits(it.groupValues[1]), 4) } ?: NUM_ALONE.find(t)?.let { num.up(digits(it.groupValues[1]), 2) }
        val l = letters(raw); artists.forEach { (a, last) -> if (last in l) art.up(a) }
    }
    val topSet = set.maxByOrNull { it.value }?.key; val topNum = num.filterKeys { it in nums }.maxByOrNull { it.value }?.key; val numW = num[topNum] ?: 0; val topYear = year.maxByOrNull { it.value }?.key
    fun score(p: SfCard): Double {
        var s = 0.0
        if (topSet != null && p.set.equals(topSet, true)) s += 4
        if (topNum != null && p.collector_number.equals(topNum, true)) s += if (numW >= 8) 4.0 else if (numW >= 4) 3.0 else 2.0
        val y = p.released_at?.take(4)?.toIntOrNull()
        if (topYear != null && y != null) s += if (y == topYear) 1.5 else if (y == topYear + 1) .9 else 0.0
        if (p.artist != null && p.artist in art) s += 1
        return s
    }
    val l = prints.map { it to score(it) }.sortedByDescending { it.second }
    return Pick(l.map { it.first }, l[0].second >= 4 && l[0].second - l[1].second >= 1)
}

private val PLAIN = setOf("the", "of", "and", "for", "with", "from", "into")
/**
 * ¿Lo que se leyó corresponde a esta carta? Sirve cuando el nombre no se entiende (letra decorada, otro idioma, otro título):
 * basta el nombre, una palabra larga de él en cualquier parte de la carta, o el apellido del artista.
 */
fun confirms(c: SfCard, r: Reading): Boolean {
    val names = listOfNotNull(c.name.split(" // ")[0], c.printed_name, c.flavor_name)
    if (r.texts.any { t -> t.length >= 4 && names.any { similar(t, it) >= .6 } }) return true
    val words = r.texts.flatMap { it.split(' ', ',', '-') }.map { letters(it) }.filter { it.length >= 4 }
    if (names.flatMap { it.split(' ', ',', '-') }.map { letters(it) }.any { n -> n.length >= 5 && n !in PLAIN && words.any { similar(it, n) >= .8 } }) return true
    val last = c.artist?.split(" & ")?.get(0)?.split(" ")?.last()?.let { letters(it) } ?: return false
    return last.length >= 4 && r.bottom.flatMap { it.split(' ') }.map { letters(it) }.any { similar(it, last) >= .8 }
}

/* ---------- recorte y ampliación de las franjas (Android) ---------- */

/** Imagen gris con una franja debajo de otra, lista para leer. */
class Strips(val w: Int, val h: Int, val nv21: ByteArray, private val at: List<IntArray>, private val zones: List<Zone>) {
    /** Pasa un renglón leído en esta imagen a la posición que tiene en pantalla. */
    fun line(text: String, l: Int, t: Int, r: Int, b: Int): OcrLine? {
        val i = at.indexOfFirst { (t + b) / 2 in it[0] until it[0] + it[2] }; if (i < 0) return null
        val z = zones[i]; val a = at[i]; val kx = (z.r - z.l) / a[1]; val ky = (z.b - z.t) / a[2]
        return OcrLine(text, z.l + l * kx, z.t + (t - a[0]) * ky, (r - l) * kx, (b - t) * ky)
    }
}

/**
 * Saca las franjas de la imagen de la cámara: las endereza, las amplía y les sube el contraste.
 * [y] es el plano gris, [stride] sus bytes por renglón; [cx],[cy],[cw],[ch] la parte que se ve en pantalla; [rot] cuánto girarla a la derecha.
 */
fun makeStrips(y: ByteArray, stride: Int, cx: Int, cy: Int, cw: Int, ch: Int, rot: Int, zones: List<Zone>): Strips {
    val side = rot % 180 != 0; val uw = if (side) ch else cw; val uh = if (side) cw else ch
    val sizes = zones.map { z -> val zw = (z.r - z.l) * uw; val s = (z.width / zw).coerceAtMost(2.4f); intArrayOf((zw * s).toInt().coerceAtLeast(32), ((z.b - z.t) * uh * s).toInt().coerceAtLeast(16)) }
    val w = (sizes.maxOf { it[0] } + 1) / 2 * 2; val gap = 24; val h = (sizes.sumOf { it[1] + gap } + 1) / 2 * 2
    val out = ByteArray(w * h * 3 / 2); out.fill(128.toByte(), w * h); val at = ArrayList<IntArray>(); var top = 0
    zones.forEachIndexed { i, z ->
        val ow = sizes[i][0]; val oh = sizes[i][1]
        val su = (z.r - z.l) * uw / ow; val sv = (z.b - z.t) * uh / oh; val u0 = z.l * uw; val v0 = z.t * uh; val hist = IntArray(256)
        for (r in 0 until oh) {
            val v = v0 + r * sv; var o = (top + r) * w
            // un paso a la derecha en la carta derecha es un paso en x o en y de la imagen acostada
            var x: Float; var yy: Float; val dx: Float; val dy: Float
            when (rot) {
                90 -> { x = v; yy = ch - 1 - u0; dx = 0f; dy = -su }
                180 -> { x = cw - 1 - u0; yy = ch - 1 - v; dx = -su; dy = 0f }
                270 -> { x = cw - 1 - v; yy = u0; dx = 0f; dy = su }
                else -> { x = u0; yy = v; dx = su; dy = 0f }
            }
            for (c in 0 until ow) {
                val fx = x.coerceIn(0f, cw - 1.001f); val fy = yy.coerceIn(0f, ch - 1.001f); val ix = fx.toInt(); val iy = fy.toInt()
                val ax = ((fx - ix) * 256).toInt(); val ay = ((fy - iy) * 256).toInt(); val p = (cy + iy) * stride + cx + ix
                val a = (y[p].toInt() and 255) * (256 - ax) + (y[p + 1].toInt() and 255) * ax
                val b = (y[p + stride].toInt() and 255) * (256 - ax) + (y[p + stride + 1].toInt() and 255) * ax
                val g = (a * (256 - ay) + b * ay) shr 16; hist[g]++; out[o++] = g.toByte(); x += dx; yy += dy
            }
        }
        val cut = ow * oh / 100; var lo = 0; var hi = 255; var n = 0
        while (lo < 255) { n += hist[lo]; if (n > cut) break; lo++ }; n = 0
        while (hi > 0) { n += hist[hi]; if (n > cut) break; hi-- }
        if (hi - lo in 20..230) { val lut = ByteArray(256) { ((it - lo) * 255 / (hi - lo)).coerceIn(0, 255).toByte() }
            for (r in 0 until oh) { val o = (top + r) * w; for (c in 0 until ow) out[o + c] = lut[out[o + c].toInt() and 255] } }
        at += intArrayOf(top, ow, oh); top += oh + gap
    }
    return Strips(w, h, out, at, zones)
}
