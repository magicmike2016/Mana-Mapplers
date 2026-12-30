package com.mazoteca.app.scan

import kotlin.concurrent.Volatile
import kotlin.math.abs

/** Qué tan caliente está el teléfono, según el sistema: 0 normal, 1 caliente, 2 muy caliente. */
expect fun heat(): Int

/**
 * Ritmo del escáner: rápido mientras hay algo nuevo que leer y despacio cuando no, para no calentar el teléfono ni gastar batería.
 * Todo corre en el hilo de la cámara. [held]: la carta a la vista ya se contó.
 */
class Pace(private val now: () -> Long, private val held: () -> Boolean) {
    @Volatile var hot = 0
    private var lookedAt = 0L; private var readAt = 0L; private var burst = 0L; private var calmAt = 0L
    private var ref: Gray? = null

    /** ¿Toca procesar este cuadro? Se pregunta antes de hacer cualquier trabajo. */
    fun due(): Boolean {
        val t = now(); val calm = t - calmAt > 1200 && calmAt > 0
        val gap = (if (calm) (if (held()) 110 else 62) else 28) * (1 + hot); if (t - lookedAt < gap) return false
        lookedAt = t; return true
    }
    /** ¿Vale la pena leer el texto? [still]: la carta está quieta; [framed]: se distingue su contorno. */
    fun read(g: Gray, still: Boolean, framed: Boolean): Boolean {
        val t = now(); val r = ref
        if (r == null || differs(r, g)) { ref = g; calmAt = t; burst = t + 1500 }
        if (!still) return false
        val gap = when { !framed -> 320; held() && t > burst -> 900; held() -> 100; else -> 0 } + hot * 150
        return t - readAt >= gap
    }
    /** Se empezó a leer. */
    fun reading() { readAt = now() }

    private fun differs(a: Gray, b: Gray): Boolean {
        if (a.w != b.w || a.h != b.h) return true
        var n = 0; var many = 0; var i = 0; while (i < a.px.size) { if (abs((a.px[i].toInt() and 255) - (b.px[i].toInt() and 255)) > 24) many++; n++; i += 7 }
        return many * 100 > n * 6
    }
}
