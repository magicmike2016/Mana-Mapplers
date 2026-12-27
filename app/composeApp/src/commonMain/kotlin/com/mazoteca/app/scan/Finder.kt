package com.mazoteca.app.scan

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Un punto de la vista previa, de 0 a 1. */
data class Pt(val x: Float, val y: Float)

/** Las cuatro esquinas de la carta: arriba izquierda, arriba derecha, abajo derecha, abajo izquierda. */
data class Quad(val tl: Pt, val tr: Pt, val br: Pt, val bl: Pt) {
    val points get() = listOf(tl, tr, br, bl)
    /** Cuánto se movió, en promedio. */
    fun far(o: Quad): Float { var d = 0f; for (i in 0..3) d += hypot(points[i].x - o.points[i].x, points[i].y - o.points[i].y); return d / 4 }
    fun mix(o: Quad, k: Float): Quad { fun m(a: Pt, b: Pt): Pt = Pt(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k)
        return Quad(m(tl, o.tl), m(tr, o.tr), m(br, o.br), m(bl, o.bl)) }
    companion object {
        /** Toda la vista: se usa cuando no se distingue el borde de la carta. */
        val ALL = Quad(Pt(0f, 0f), Pt(1f, 0f), Pt(1f, 1f), Pt(0f, 1f))
    }
}

/** Imagen gris chica de lo que se ve en pantalla. */
class Gray(val w: Int, val h: Int, val px: ByteArray = ByteArray(w * h)) { operator fun get(x: Int, y: Int) = px[y * w + x].toInt() and 255 }

/** Encuentra el rectángulo de una carta: busca las rectas más marcadas y se queda con las cuatro que forman una carta. */
class CardFinder {
    private class Line(val a: Float, val s: Float, val v: Float)
    private var gx = IntArray(0); private var gy = IntArray(0); private var on = ByteArray(0)

    fun find(g: Gray): Quad? {
        val w = g.w; val h = g.h; if (w < 40 || h < 40) return null
        if (gx.size != w * h) { gx = IntArray(w * h); gy = IntArray(w * h); on = ByteArray(w * h) }
        val hist = IntArray(1024); on.fill(0)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val a = g[x - 1, y - 1]; val b = g[x, y - 1]; val c = g[x + 1, y - 1]; val d = g[x - 1, y]; val f = g[x + 1, y]; val i = g[x - 1, y + 1]; val j = g[x, y + 1]; val k = g[x + 1, y + 1]
            val dx = c + 2 * f + k - a - 2 * d - i; val dy = i + 2 * j + k - a - 2 * b - c; val p = y * w + x; gx[p] = dx; gy[p] = dy; hist[min(1023, abs(dx) + abs(dy))]++
        }
        // solo cuentan los bordes más marcados de la imagen
        var n = 0; var thr = 1023; val want = w * h * 16 / 100; while (thr > 40) { n += hist[thr]; if (n > want) break; thr-- }
        val sl = 2 * SLOPES + 1; val pad = 30; val va = IntArray((w + 2 * pad) * sl); val ha = IntArray((h + 2 * pad) * sl)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val p = y * w + x; val dx = gx[p]; val dy = gy[p]; val m = abs(dx) + abs(dy); if (m < thr) continue
            val wt = min(m, 260)
            if (abs(dx) > abs(dy)) {
                if (abs(dx) < abs(gx[p - 1]) || abs(dx) < abs(gx[p + 1])) continue
                on[p] = 1; val s = -dy.toFloat() / dx; val c = (s / STEP).toRound(); for (k in max(-SLOPES, c - 4)..min(SLOPES, c + 4)) { val a = (x - k * STEP * (y - h / 2)).toRound() + pad; if (a in 0 until w + 2 * pad) va[a * sl + k + SLOPES] += wt }
            } else {
                if (abs(dy) < abs(gy[p - w]) || abs(dy) < abs(gy[p + w])) continue
                on[p] = 2; val s = -dx.toFloat() / dy; val c = (s / STEP).toRound(); for (k in max(-SLOPES, c - 4)..min(SLOPES, c + 4)) { val a = (y - k * STEP * (x - w / 2)).toRound() + pad; if (a in 0 until h + 2 * pad) ha[a * sl + k + SLOPES] += wt }
            }
        }
        val vs = peaks(va, sl, pad, 10); val hs = peaks(ha, sl, pad, 12); var best: Quad? = null; var top = .62f
        // cruza una recta casi vertical con una casi horizontal
        fun cross(v: Line, t: Line): Pt { val y = (t.a + t.s * (v.a - v.s * h / 2f - w / 2f)) / (1 - t.s * v.s); return Pt(v.a + v.s * (y - h / 2f), y) }
        for (l in vs) for (r in vs) { val wide = r.a - l.a; if (wide < w * .3f) continue
            for (t in hs) for (b in hs) { val tall = b.a - t.a; if (tall < wide * 1.1f || tall > wide * 1.75f) continue
                val q = arrayOf(cross(l, t), cross(r, t), cross(r, b), cross(l, b)); if (q.any { it.x < -w * .06f || it.x > w * 1.06f || it.y < -h * .04f || it.y > h * 1.04f }) continue
                val up = q[0].to(q[1]); val dn = q[3].to(q[2]); val lf = q[0].to(q[3]); val rt = q[1].to(q[2])
                if (min(up, dn) < max(up, dn) * .74f || min(lf, rt) < max(lf, rt) * .8f) continue
                val asp = (up + dn) / (lf + rt); if (asp !in .6f.. .84f) continue
                val s1 = side(q[0], q[1], 2, w, h); if (s1 < .4f) continue; val s2 = side(q[3], q[2], 2, w, h); if (s2 < .4f) continue
                val s3 = side(q[0], q[3], 1, w, h); if (s3 < .45f) continue; val s4 = side(q[1], q[2], 1, w, h); if (s4 < .45f) continue
                val score = (s1 + s2 + s3 + s4) / 4 - abs(asp - .715f) * 1.1f + .16f * (lf + rt) / 2 / h
                if (score > top) { top = score; best = Quad(q[0].n(w, h), q[1].n(w, h), q[2].n(w, h), q[3].n(w, h)) }
            } }
        return best
    }
    private fun Pt.to(o: Pt) = hypot(x - o.x, y - o.y)
    private fun Pt.n(w: Int, h: Int) = Pt((x + .5f) / w, (y + .5f) / h)
    private fun Float.toRound() = if (this >= 0) (this + .5f).toInt() else (this - .5f).toInt()

    /** Qué parte del lado tiene un borde de verdad debajo. Las esquinas no cuentan: son redondas. */
    private fun side(a: Pt, b: Pt, kind: Int, w: Int, h: Int): Float {
        var hit = 0; var n = 0
        for (i in 0..27) { val f = .08f + .84f * i / 27; val x = (a.x + (b.x - a.x) * f).toRound(); val y = (a.y + (b.y - a.y) * f).toRound(); n++
            if (x < 2 || y < 2 || x >= w - 2 || y >= h - 2) continue
            val p = y * w + x; val st = if (kind == 1) 1 else w; if (on[p].toInt() == kind || on[p - st].toInt() == kind || on[p + st].toInt() == kind) hit++ }
        return hit.toFloat() / n
    }
    private fun peaks(acc: IntArray, sl: Int, pad: Int, n: Int): List<Line> {
        val out = ArrayList<Line>(); val rows = acc.size / sl
        repeat(n) {
            var bi = -1; var bv = 0; for (i in acc.indices) if (acc[i] > bv) { bv = acc[i]; bi = i }
            if (bi < 0 || (out.isNotEmpty() && bv < out[0].v * .12f)) return out
            val a = bi / sl; val s = bi % sl; out += Line((a - pad).toFloat(), (s - SLOPES) * STEP, bv.toFloat())
            for (r in max(0, a - 3)..min(rows - 1, a + 3)) for (c in max(0, s - 5)..min(sl - 1, s + 5)) acc[r * sl + c] = 0
        }
        return out
    }
    private companion object { const val SLOPES = 16; const val STEP = .025f }
}
