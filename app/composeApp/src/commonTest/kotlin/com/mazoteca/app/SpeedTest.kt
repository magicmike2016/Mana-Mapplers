package com.mazoteca.app

import com.mazoteca.app.data.*
import com.mazoteca.app.scan.*
import kotlin.test.*
import kotlin.time.measureTime

class SpeedTest {
    private fun big(): Store { val cards = (0 until 3000).associate { i -> val c = Card("Carta Número $i of the Realm", "AAA", "Alfa", "$i", q = 1 + i % 3); cardId(c) to c }
        return Store(cards = cards, decks = (0 until 12).associate { d -> "d$d" to Deck("d$d", "Deck $d", built = d < 6, cards = (0 until 100).map { DeckCard("Carta Número ${d * 90 + it} of the Realm") }) }).let { s -> (0 until 6).fold(s) { a, d -> a.build("d$d") }.reconcile() } }
    @Test fun savingManyScans() {
        val s = big(); val l = (0 until 100).map { ScanItem("Carta Número ${2950 + it} of the Realm", "AAA", "Alfa", "${2950 + it}") }
        s.saveScans(l.take(5), ScanDest()); var out = s
        println("TIEMPO guardar 100: " + measureTime { out = s.saveScans(l, ScanDest()) }); assertEquals(3050, out.cards.size); assertEquals(s.cards.values.sumOf { it.q } + 100, out.cards.values.sumOf { it.q }); assertEquals(out, out.reconcile())
        assertEquals(l.fold(s) { a, i -> a.addCard(Card(i.n, i.s, i.sn, i.c, i.f, i.q, i.lang, i.cond)) }, out)
        println("TIEMPO indice: " + measureTime { Index(out) })
    }
    @Test fun keysStayTheSame() {
        for ((a, b) in listOf("Sol Ring" to "sol ring", "Fire // Ice" to "fire", "Fire / Ice" to "fire", "Lim-Dûl's Vault" to "lim-dul's vault", "Urza’s Saga" to "urza's saga", "  Two  spaces " to "two spaces", "Tab\tname" to "tab name", "A/B" to "a/b", "`x" to "'x", "" to "", "SP//dr, Piloted by Peni" to "sp//dr, piloted by peni")) assertEquals(b, keyOf(a), a)
    }

    private fun gray(v: Int) = Gray(144, 200, ByteArray(144 * 200) { ((it % 97) + v).toByte() })
    /** Cuadros procesados y lecturas en [ms], con la cámara a 30 por segundo. */
    private class Rig { var t = 1000L; var held = false; val p = Pace({ t }) { held }
        fun run(ms: Int, still: Boolean = true, framed: Boolean = true, g: (Int) -> Gray): Pair<Int, Int> { var a = 0; var r = 0; for (i in 0 until ms / 33) { t += 33; if (!p.due()) continue; a++; if (p.read(g(i), still, framed)) { r++; p.reading() } }; return a to r } }
    @Test fun scannerRestsWhenNothingIsNew() {
        val x = Rig(); val a = gray(10); val b = gray(90)
        val busy = x.run(2000) { a }; assertTrue(busy.first > 40 && busy.second > 40, "$busy") // buscando: a toda velocidad
        x.held = true; x.run(2000) { a }; val rest = x.run(10_000) { a }; println("TIEMPO en 10 s con la carta ya contada: $rest"); assertTrue(rest.first in 60..90 && rest.second in 8..12, "$rest")
        // cambia la carta: vuelve a leer de inmediato
        val again = x.run(500) { b }; assertTrue(again.second >= 3, "$again")
        x.held = false; val empty = x.run(10_000, framed = false) { b }; assertTrue(empty.second < 32, "$empty")
        x.p.hot = 2; val hot = x.run(10_000) { b }; assertTrue(hot.first < 60, "$hot")
    }
}
