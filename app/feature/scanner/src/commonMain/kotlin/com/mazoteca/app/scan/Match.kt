package com.mazoteca.app.scan

import com.mazoteca.app.data.*

/* ---------- qué partes de la carta se leen ---------- */

/** Franja a leer, de 0 a 1 respecto a la carta ya enderezada. [width]: píxeles de ancho a los que conviene llevarla. */
data class Zone(val l: Float, val t: Float, val r: Float, val b: Float, val width: Int)

/** Leer tres franjas chicas es varias veces más rápido que leer la carta completa. Son holgadas: en una pila, el contorno puede ser el de todo el montón. */
val NAME_ZONE = Zone(-.02f, -.03f, 1.02f, .22f, 900)
val TYPE_ZONE = Zone(-.02f, .46f, 1.02f, .7f, 800)
val EDITION_ZONE = Zone(-.02f, .77f, 1.02f, 1.03f, 1400)
/** En cartas especiales el nombre va más abajo o en dos renglones. */
val WHOLE = Zone(0f, 0f, 1f, 1f, 1200)
/** Lo que se lee cuando no se distingue el contorno. */
val OPEN_VIEW = Zone(0f, .05f, 1f, .78f, 1300)

/* ---------- nombres de todas las cartas, guardados en el teléfono ---------- */

data class NameHit(val name: String, val score: Double)

/** Reconoce el nombre sin internet, aunque la cámara se equivoque en alguna letra. */
class NameIndex(names: List<String>, val from: Library? = null) {
    private class Ints { var a = IntArray(4); var n = 0; fun add(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v } }
    private val full = ArrayList<String>(); private val keys = ArrayList<String>()
    private val exact = HashMap<String, String>(names.size * 2)
    /** Nombres que son el principio de otro: "Genesis" y "Genesis Wave". */
    private val heads = HashSet<String>()
    /** Para no comparar contra todos: qué nombres tienen cada grupo de tres letras. */
    private val tri = HashMap<Int, Ints>()
    private val memo = HashMap<String, NameHit?>()
    val size get() = full.size
    init {
        for (n in names) { val f = n.split(" // "); if (f.size == 2 && f[0] == f[1]) continue // versiones de dos caras iguales
            for ((i, t) in f.withIndex()) {
                val k = letters(t); if (k.isEmpty() || k in exact) continue
                exact[k] = n; val id = keys.size; keys += k; full += n
                for (j in 0..k.length - 3) tri.getOrPut(code(k, j)) { Ints() }.add(id)
                if (i == 0) { var h = ""; val w = t.split(' '); for (j in 0 until w.size - 1) { h += letters(w[j]); if (h.length >= 3) heads += h } }
            } }
    }
    private fun code(s: String, i: Int) = (s[i].code and 1023 shl 20) or (s[i + 1].code and 1023 shl 10) or (s[i + 2].code and 1023)
    private val count = IntArray(keys.size)
    fun isHead(name: String) = letters(name.split(" // ")[0]) in heads

    /** [min]: parecido mínimo, de 0 a 1. */
    fun find(raw: String, min: Double = .78): NameHit? {
        val a = letters(raw); if (a.length < 2) return null
        exact[a]?.let { return NameHit(it, 1.0) }
        val id = "$min|$raw"; if (id in memo) return memo[id]
        if (memo.size > 400) memo.clear()
        var best = near(a, min)
        // el costo de maná a veces se pega al final como letras sueltas
        val w = raw.trim().split(' '); var cut = w.size
        while (cut > 1 && w[cut - 1].length <= 2) { cut--; val k = letters(w.take(cut).joinToString("")); val b = exact[k]?.let { NameHit(it, .99) } ?: near(k, min); if (b != null && b.score > (best?.score ?: 0.0)) best = b }
        memo[id] = best; return best
    }
    private fun near(a: String, min: Double): NameHit? {
        if (a.length < 5) return null
        var lim = ((1 - min) * a.length).toInt(); if (a.length <= 6) lim = minOf(lim, 1); if (lim <= 0) return null
        val seen = Ints()
        for (j in 0..a.length - 3) { val l = tri[code(a, j)] ?: continue; for (i in 0 until l.n) { val v = l.a[i]; if (count[v]++ == 0) seen.add(v) } }
        val need = maxOf(1, (a.length - 2 - 3 * lim)); var best = lim + 1; var at = -1; var tie = false
        for (i in 0 until seen.n) { val v = seen.a[i]; val c = count[v]; count[v] = 0; if (c < need || kotlin.math.abs(keys[v].length - a.length) > best) continue
            val d = distance(a, keys[v], best); if (d < best) { best = d; at = v; tie = false } else if (d == best && at >= 0 && full[v] != full[at]) tie = true }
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

private val TYPES_READ = mapOf("creature" to "Creature", "criatura" to "Creature", "creatura" to "Creature", "kreatur" to "Creature", "artifact" to "Artifact", "artefacto" to "Artifact", "artefact" to "Artifact", "artefakt" to "Artifact", "artefatto" to "Artifact", "artefato" to "Artifact",
    "enchantment" to "Enchantment", "encantamiento" to "Enchantment", "enchantement" to "Enchantment", "verzauberung" to "Enchantment", "incantesimo" to "Enchantment", "encantamento" to "Enchantment", "instant" to "Instant", "instantaneo" to "Instant", "istantaneo" to "Instant", "spontanzauber" to "Instant",
    "sorcery" to "Sorcery", "conjuro" to "Sorcery", "rituel" to "Sorcery", "hexerei" to "Sorcery", "stregoneria" to "Sorcery", "land" to "Land", "tierra" to "Land", "terrain" to "Land", "terra" to "Land", "planeswalker" to "Planeswalker", "battle" to "Battle", "batalla" to "Battle")
private val SUPER = setOf("legendary", "basic", "snow", "legendaria", "legendario", "basica", "nevada", "token", "kindred", "tribal")
/** Tipos de la carta si el renglón es el de tipo: tiene que empezar con uno, para no confundirlo con el texto de reglas. */
fun typesOf(line: String): Set<String> {
    val w = line.split(' ', '—', '-', '–').map { letters(it) }.filter { it.length >= 3 }; if (w.isEmpty() || w.size > 9) return emptySet()
    fun type(t: String) = TYPES_READ[t] ?: if (t.length >= 6) TYPES_READ.entries.firstOrNull { similar(it.key, t) >= .8 }?.value else null
    if (w[0] !in SUPER && type(w[0]) == null) return emptySet()
    return w.take(4).mapNotNull { type(it) }.toSet()
}
/** La carta dice ser de otro tipo que [c]: se leyó mal el nombre. */
fun clashes(c: SfCard, types: Set<String>): Boolean { val t = c.type_line ?: c.card_faces?.joinToString { it.type_line ?: "" } ?: return false; return types.isNotEmpty() && t.isNotBlank() && types.none { it in t } }

private val PLAIN = setOf("the", "of", "and", "for", "with", "from", "into")
/**
 * ¿Lo que se leyó corresponde a esta carta? Sirve cuando el nombre no se entiende (letra decorada, otro idioma, otro título):
 * basta el nombre, una palabra larga de él en cualquier parte de la carta, o el apellido del artista.
 */
fun confirms(c: SfCard, r: Reading) = named(c, r) || signed(c, r)
/** Se leyó el nombre, o una palabra larga de él. */
fun named(c: SfCard, r: Reading): Boolean {
    val names = listOfNotNull(c.name.split(" // ")[0], c.printed_name, c.flavor_name)
    if (r.texts.any { t -> t.length >= 4 && names.any { similar(t, it) >= .6 } }) return true
    val words = r.texts.flatMap { it.split(' ', ',', '-') }.map { letters(it) }.filter { it.length >= 4 }
    return names.flatMap { it.split(' ', ',', '-') }.map { letters(it) }.any { n -> n.length >= 5 && n !in PLAIN && words.any { similar(it, n) >= .8 } }
}
/** Se leyó el apellido del artista. */
fun signed(c: SfCard, r: Reading): Boolean {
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
 * Saca las franjas de la carta que está en [quad]: las endereza, las amplía y les sube el contraste.
 * [y] es el plano gris, [stride] sus bytes por renglón; [cx],[cy],[cw],[ch] la parte que se ve en pantalla; [rot] cuánto girarla a la derecha.
 */
fun makeStrips(y: ByteArray, stride: Int, cx: Int, cy: Int, cw: Int, ch: Int, rot: Int, zones: List<Zone>, quad: Quad = Quad.ALL): Strips {
    val side = rot % 180 != 0; val vw = if (side) ch else cw; val vh = if (side) cw else ch
    // esquinas de la carta en la imagen cruda de la cámara, que llega acostada
    val warp = Warp(quad.points.map { p -> val u = p.x * (vw - 1); val v = p.y * (vh - 1); when (rot) { 90 -> Pt(v, ch - 1 - u); 180 -> Pt(cw - 1 - u, ch - 1 - v); 270 -> Pt(cw - 1 - v, u); else -> Pt(u, v) } })
    fun len(a: Pt, b: Pt) = kotlin.math.hypot((a.x - b.x) * vw, (a.y - b.y) * vh)
    val uw = (len(quad.tl, quad.tr) + len(quad.bl, quad.br)) / 2; val uh = (len(quad.tl, quad.bl) + len(quad.tr, quad.br)) / 2
    val sizes = zones.map { z -> val zw = (z.r - z.l) * uw; val s = (z.width / zw).coerceAtMost(2.4f); intArrayOf((zw * s).toInt().coerceAtLeast(32), ((z.b - z.t) * uh * s).toInt().coerceAtLeast(16)) }
    val w = (sizes.maxOf { it[0] } + 1) / 2 * 2; val gap = 24; val h = (sizes.sumOf { it[1] + gap } + 1) / 2 * 2
    val out = ByteArray(w * h * 3 / 2); out.fill(128.toByte(), w * h); val at = ArrayList<IntArray>(); var top = 0
    zones.forEachIndexed { i, z ->
        val ow = sizes[i][0]; val oh = sizes[i][1]
        val hist = IntArray(256)
        for (r in 0 until oh) {
            val v = z.t + (r + .5f) / oh * (z.b - z.t); var o = (top + r) * w; val bx = warp.b * v + warp.c; val by = warp.e * v + warp.f; val bz = warp.h * v + 1
            val du = (z.r - z.l) / ow; var u = z.l + du / 2
            for (c in 0 until ow) {
                val q = 1 / (warp.g * u + bz); val fx = ((warp.a * u + bx) * q).coerceIn(0f, cw - 1.001f); val fy = ((warp.d * u + by) * q).coerceIn(0f, ch - 1.001f); val ix = fx.toInt(); val iy = fy.toInt()
                val ax = ((fx - ix) * 256).toInt(); val ay = ((fy - iy) * 256).toInt(); val p = (cy + iy) * stride + cx + ix
                val a = (y[p].toInt() and 255) * (256 - ax) + (y[p + 1].toInt() and 255) * ax
                val b = (y[p + stride].toInt() and 255) * (256 - ax) + (y[p + stride + 1].toInt() and 255) * ax
                val g = (a * (256 - ay) + b * ay) shr 16; hist[g]++; out[o++] = g.toByte(); u += du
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

/** Lleva el cuadrado de 0 a 1 a cuatro esquinas cualesquiera, con perspectiva. */
class Warp(p: List<Pt>) {
    val a: Float; val b: Float; val c: Float; val d: Float; val e: Float; val f: Float; val g: Float; val h: Float
    init {
        val (p0, p1, p2, p3) = p; val sx = p0.x - p1.x + p2.x - p3.x; val sy = p0.y - p1.y + p2.y - p3.y; val x1 = p1.x - p2.x; val x2 = p3.x - p2.x; val y1 = p1.y - p2.y; val y2 = p3.y - p2.y; val den = x1 * y2 - x2 * y1
        g = if (den == 0f) 0f else (sx * y2 - x2 * sy) / den; h = if (den == 0f) 0f else (x1 * sy - sx * y1) / den
        a = p1.x - p0.x + g * p1.x; b = p3.x - p0.x + h * p3.x; c = p0.x; d = p1.y - p0.y + g * p1.y; e = p3.y - p0.y + h * p3.y; f = p0.y
    }
    fun at(u: Float, v: Float): Pt { val q = 1 / (g * u + h * v + 1); return Pt((a * u + b * v + c) * q, (d * u + e * v + f) * q) }
}

/** Reduce la imagen de la cámara a [w] puntos de ancho, ya derecha, para buscar el contorno. */
fun shrink(y: ByteArray, stride: Int, cx: Int, cy: Int, cw: Int, ch: Int, rot: Int, w: Int = 144): Gray {
    val side = rot % 180 != 0; val vw = if (side) ch else cw; val vh = if (side) cw else ch; val h = w * vh / vw; val g = Gray(w, h); val s = vw.toFloat() / w; val q = maxOf(1, (s / 3).toInt())
    for (j in 0 until h) for (i in 0 until w) { var sum = 0
        for (m in 0..2) for (n in 0..2) { val u = minOf(vw - 1, (i * s).toInt() + n * q); val v = minOf(vh - 1, (j * s).toInt() + m * q)
            val x: Int; val yy: Int; when (rot) { 90 -> { x = v; yy = ch - 1 - u }; 180 -> { x = cw - 1 - u; yy = ch - 1 - v }; 270 -> { x = cw - 1 - v; yy = u }; else -> { x = u; yy = v } }
            sum += y[(cy + yy) * stride + cx + x].toInt() and 255 }
        g.px[j * w + i] = (sum / 9).toByte() }
    return g
}
