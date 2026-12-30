package com.mazoteca.app.scan

import com.mazoteca.app.data.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/**
 * Todas las cartas y ediciones, guardadas en el teléfono, con una huella de 24 bytes de cada ilustración. No trae imágenes.
 * La arma tools/libreria.py; el orden de las partes tiene que ser el mismo en los dos lados.
 */
class Library private constructor(private val b: ByteArray, private val at: IntArray) {
    val names: List<String> = text(0).split('\n')
    private val byName = HashMap<String, Int>(names.size * 2).also { m -> names.forEachIndexed { i, n -> m[n] = i; val f = n.split(" // ")[0]; if (f != n && f !in m) m[f] = i } }
    private val types = text(3).split('\n')
    private val sets = text(4).split('\n').map { it.split('\t') }
    private val artists = text(5).split('\n')
    /** Dónde empiezan las ediciones de cada carta. */
    private val from = IntArray(names.size + 1).also { a -> for (i in names.indices) a[i + 1] = a[i] + u16(6, i) }
    val size = from[names.size]
    private val nums = text(8).split('\n')
    private val arts = (at[15] - at[14] - 4) / 24
    private val sig = LongArray(arts * 3) { i -> var v = 0L; val p = at[14] + i * 8; for (j in 0..7) v = v shl 8 or (b[p + j].toLong() and 255); v }
    /** Las ediciones que llevan cada dibujo, y de qué carta es. */
    private val artName = IntArray(arts) { -1 }
    private val artPrints = arrayOfNulls<IntArray>(arts)
    private val nameArts = arrayOfNulls<IntArray>(names.size)
    val setCodes: Set<String> = sets.map { it[0].uppercase() }.toSet()

    init {
        fun link(a: Int, p: Int, n: Int) { artName[a] = n; artPrints[a] = artPrints[a]?.plus(p) ?: intArrayOf(p); val l = nameArts[n]; if (l == null) nameArts[n] = intArrayOf(a) else if (a !in l) nameArts[n] = l + a }
        for (n in names.indices) for (p in from[n] until from[n + 1]) { val a = u32(12, p); if (a in 0 until arts) link(a, p, n) }
        // el reverso de las cartas de dos caras
        for (i in 0 until (b.size - at[15]) / 8) { val p = u32(15, i * 2); val a = u32(15, i * 2 + 1); if (a in 0 until arts && p in 0 until size) { var lo = 0; var hi = names.size - 1; while (lo < hi) { val m = (lo + hi + 1) / 2; if (from[m] <= p) lo = m else hi = m - 1 }; link(a, p, lo) } }
    }

    private fun end(i: Int) = if (i + 1 < at.size) at[i + 1] - 4 else b.size
    private fun text(i: Int) = b.decodeToString(at[i], end(i))
    private fun u8(i: Int, n: Int) = b[at[i] + n].toInt() and 255
    private fun u16(i: Int, n: Int): Int { val p = at[i] + n * 2; return (b[p].toInt() and 255) or (b[p + 1].toInt() and 255 shl 8) }
    private fun u32(i: Int, n: Int): Int { val p = at[i] + n * 4; return (b[p].toInt() and 255) or (b[p + 1].toInt() and 255 shl 8) or (b[p + 2].toInt() and 255 shl 16) or (b[p + 3].toInt() and 255 shl 24) }

    private fun card(p: Int, n: Int): SfCard {
        val s = sets[u16(7, p)]; val fl = u8(11, p); val o = at[13] + p * 16
        val id = buildString { for (i in 0..15) { if (i == 4 || i == 6 || i == 8 || i == 10) append('-'); val v = b[o + i].toInt() and 255; append(HEX[v shr 4]); append(HEX[v and 15]) } }
        fun url(size: String) = "https://cards.scryfall.io/$size/front/${id[0]}/${id[1]}/$id.jpg"
        val ci = u8(2, n)
        return SfCard(names[n], s[0], s[1], nums[p], day(u16(9, p)), listOf("nonfoil", "foil", "etched").filterIndexed { i, _ -> fl shr i and 1 == 1 },
            image_uris = SfImages(url("small"), url("normal"), url("art_crop")), type_line = types[u16(1, n)], color_identity = "WUBRG".filterIndexed { i, _ -> ci shr i and 1 == 1 }.map { it.toString() },
            lang = LANG.getOrElse(fl shr 3) { "en" }, artist = artists[u16(10, p)].ifEmpty { null })
    }
    fun has(name: String) = name in byName
    /** Todas las ediciones de una carta, de la más nueva a la más vieja. */
    fun prints(name: String): List<SfCard> { val n = byName[name] ?: return emptyList(); return (from[n] until from[n + 1]).map { card(it, n) } }
    private val byPrint by lazy { HashMap<String, Int>(size * 2).also { m -> for (n in names.indices) for (p in from[n] until from[n + 1]) { val k = key(p); if (k !in m) m[k] = p } } }
    private fun key(p: Int) = sets[u16(7, p)][0].uppercase() + "/" + nums[p].uppercase()
    fun print(set: String, num: String): SfCard? { val p = byPrint[set.uppercase() + "/" + num.uppercase()] ?: return null
        var lo = 0; var hi = names.size - 1; while (lo < hi) { val m = (lo + hi + 1) / 2; if (from[m] <= p) lo = m else hi = m - 1 }; return card(p, lo) }

    private val keys by lazy { names.map { keyOf(it) } }
    /** Cartas cuyo nombre lleva esas palabras: primero las que empiezan igual y las que más se han impreso. */
    fun search(q: String, max: Int = 25): List<SfCard> {
        val k = keyOf(q); val w = k.split(' ').filter { it.isNotEmpty() }; if (w.isEmpty()) return emptyList(); val hit = ArrayList<Pair<Int, Int>>()
        for (n in names.indices) { val s = keys[n]; val r = if (s == k) 0 else if (s.startsWith(k)) 1 else if (" $k" in s) 2 else if (w.all { it in s }) 3 else continue; hit += n to r }
        return hit.sortedWith(compareBy({ it.second }, { from[it.first] - from[it.first + 1] })).take(max).map { (n, _) -> card((from[n] until from[n + 1]).firstOrNull { sets[u16(7, it)][0].length == 3 } ?: from[n], n) }
    }

    /* ---------- reconocer por el dibujo ---------- */

    private val dist = ShortArray(arts)
    /** La carta cuyo dibujo más se parece. Solo si es clara: ninguna otra carta se le acerca. */
    fun find(s: Sight): Art? {
        val q = s.bits; val n = q.size / 3; var best = 999; var top = -1
        for (a in 0 until arts) {
            val x = sig[a * 3]; val y = sig[a * 3 + 1]; val z = sig[a * 3 + 2]; var m = FAR
            var j = 0; while (j < n) { val d2 = (x xor q[j * 3]).countOneBits() + (y xor q[j * 3 + 1]).countOneBits(); if (d2 < m) { val d = d2 + (z xor q[j * 3 + 2]).countOneBits(); if (d < m) m = d }; j++ }
            dist[a] = m.toShort(); if (m < best) { best = m; top = a }
        }
        if (top < 0 || best > NEAR) return null
        val name = artName[top]; if (name < 0) return null; var next = FAR
        for (a in 0 until arts) if (dist[a] < next && artName[a] != name) next = dist[a].toInt()
        if (next - best < GAP) return null
        return Art(names[name], best, next - best, group(nameArts[name]!!, best) { dist[it].toInt() })
    }
    /** Ya se sabe qué carta es: cuáles de sus ediciones llevan este dibujo. Vacío si no se distingue. */
    fun among(name: String, s: Sight): Set<String> {
        val l = nameArts[byName[name] ?: return emptySet()] ?: return emptySet(); val q = s.bits
        val d = IntArray(l.size) { i -> val a = l[i]; var m = 999; for (j in 0 until q.size / 3) { val v = (sig[a * 3] xor q[j * 3]).countOneBits() + (sig[a * 3 + 1] xor q[j * 3 + 1]).countOneBits() + (sig[a * 3 + 2] xor q[j * 3 + 2]).countOneBits(); if (v < m) m = v }; m }
        val best = d.min(); if (best > NEAR + 2) return emptySet()
        return group(l, best) { a -> d[l.indexOf(a)] }
    }
    private inline fun group(l: IntArray, best: Int, d: (Int) -> Int): Set<String> { val out = LinkedHashSet<String>(); for (a in l) if (d(a) <= best + SAME) artPrints[a]?.forEach { out += key(it) }; return out }

    companion object {
        private const val HEX = "0123456789abcdef"
        private val LANG = listOf("en", "es", "fr", "de", "it", "pt", "ja", "ko", "ru", "zhs", "zht", "he", "la", "grc", "ar", "sa", "ph", "qya")
        // de 192 bits. Con dos cartas distintas salen unos 60 aun buscando el mejor acomodo; la misma, entre 20 y 50
        private const val FAR = 72; private const val NEAR = 53; private const val GAP = 8; private const val SAME = 9
        /** Abre el archivo ya descargado; null si viene incompleto. */
        fun open(z: ByteArray, raw: Int): Library? = runCatching {
            val b = inflate(z, raw + 16) ?: return null; if (b.size != raw || b.decodeToString(0, 4) != "MZL1") return null
            val at = IntArray(16); var p = 4
            for (i in at.indices) { val n = (b[p].toInt() and 255) or (b[p + 1].toInt() and 255 shl 8) or (b[p + 2].toInt() and 255 shl 16) or (b[p + 3].toInt() and 255 shl 24); at[i] = p + 4; p += 4 + n }
            if (p != b.size) return null
            Library(b, at).takeIf { it.size > 0 }
        }.getOrNull()
        /** Días desde 1990 a fecha. */
        private fun day(n: Int): String { val (y, m, d) = civil(n + 7305); return "$y-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}" }
    }
}

/** Carta reconocida por su dibujo. [d]: bits distintos de 192; [gap]: cuánto más lejos queda la segunda; [prints]: ediciones con ese dibujo, "HOB/193". */
data class Art(val name: String, val d: Int, val gap: Int, val prints: Set<String>) { val clear get() = d <= 40 && gap >= 16 }

/** Huella de lo que ve la cámara, con varios acomodos porque el contorno puede quedar un poco corrido o ser el de todo el montón. */
class Sight(val bits: LongArray)

object Looker {
    private const val K = 17; private const val N = 32; private const val BITS = 192
    private const val L = 6 / 73f; private const val T = 11 / 102f; private const val R = 67 / 73f; private const val B = 56 / 102f
    private val order = (0 until K).flatMap { u -> (0 until K).map { v -> u to v } }.sortedWith(compareBy({ 100 * (it.first + it.second) + 2 * it.first * it.second }, { it.first })).drop(1).take(BITS)
    private val ou = IntArray(BITS) { order[it].first }; private val ov = IntArray(BITS) { order[it].second }
    private val dct = FloatArray(K * N) { cos(PI * (2 * (it % N) + 1) * (it / N) / (2 * N)).toFloat() }
    /** Escala y corrimiento de cada intento, de 0 a 1 respecto a la carta. */
    private val tries = ArrayList<FloatArray>().also { l -> for (s in floatArrayOf(1.03f, .97f, .91f, .85f)) for (i in -3..3) for (j in -3..3) { val x = i * .03f; val y = j * .03f; val m = (1 - s) / 2 + .035f; if (abs(x) <= m && abs(y) <= m) l += floatArrayOf(s, x, y) } }

    fun look(g: Gray, q: Quad): Sight {
        val w = Warp(q.points); val out = LongArray(tries.size * 3); val a = FloatArray(N * N); val h = FloatArray(N * K); val row = FloatArray(K * K)
        for ((n, t) in tries.withIndex()) {
            for (j in 0 until N) { val v = .5f + t[2] + (T + (B - T) * (j + .5f) / N - .5f) * t[0]
                for (i in 0 until N) { val u = .5f + t[1] + (L + (R - L) * (i + .5f) / N - .5f) * t[0]; val z = 1 / (w.g * u + w.h * v + 1)
                    val x = ((w.a * u + w.b * v + w.c) * z * g.w - .5f).coerceIn(0f, g.w - 1.001f); val y = ((w.d * u + w.e * v + w.f) * z * g.h - .5f).coerceIn(0f, g.h - 1.001f)
                    val x0 = x.toInt(); val y0 = y.toInt(); val fx = x - x0; val fy = y - y0
                    a[j * N + i] = (g[x0, y0] * (1 - fx) + g[x0 + 1, y0] * fx) * (1 - fy) + (g[x0, y0 + 1] * (1 - fx) + g[x0 + 1, y0 + 1] * fx) * fy } }
            for (j in 0 until N) for (v in 0 until K) { var s = 0f; for (i in 0 until N) s += a[j * N + i] * dct[v * N + i]; h[j * K + v] = s }
            row.fill(0f); for (u in 0 until K) for (j in 0 until N) { val c = dct[u * N + j]; for (v in 0 until K) row[u * K + v] += h[j * K + v] * c }
            for (k in 0 until BITS) if (row[ou[k] * K + ov[k]] > 0) out[n * 3 + k / 64] = out[n * 3 + k / 64] or (1L shl (63 - k % 64))
        }
        return Sight(out)
    }
}
