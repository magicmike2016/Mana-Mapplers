package com.mazoteca.app

import com.mazoteca.app.data.*
import com.mazoteca.app.scan.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

/** El escáner cuadro por cuadro, con reloj de mentira. */
@OptIn(ExperimentalCoroutinesApi::class)
class FlowTest {
    private fun c(n: String, s: String, num: String, type: String = "Basic Land") = SfCard(n, s, s, num, "2024-01-01", listOf("nonfoil"), type_line = type, artist = "Ana $s")
    private val all = listOf(c("Forest", "aaa", "1"), c("Forest", "bbb", "2"), c("Forest", "bbb", "3"), c("Island", "aaa", "9"), c("Sol Ring", "ccc", "5", "Artifact"), c("Sol Ring", "pccc", "5s", "Artifact"), c("Sol Ring", "ddd", "7", "Artifact"))
    private class Run(val t: TestScope, all: List<SfCard>) {
        val got = ArrayList<String>(); val asked = ArrayList<Doubt>()
        val look = object : Lookup { override suspend fun prints(name: String, onPage: (List<SfCard>) -> Unit) { onPage(all.filter { it.name == name }) }
            override suspend fun other(r: Reading): Hit? = null
            override suspend fun print(set: String, num: String) = all.firstOrNull { it.set.equals(set, true) && it.collector_number == num } }
        val flow = ScanFlow(t.backgroundScope, look, { t.testScheduler.currentTime + 1000 }, {}, { h, _ -> got += h.card.key }, { asked += it }, {})
        /** Una lectura cada 150 ms. */
        fun see(ms: Int, framed: (Int) -> Boolean = { true }, r: (Int) -> Reading) { for (i in 0 until ms / 150) { flow.framed = framed(i); flow.onReading(r(i)); t.testScheduler.advanceTimeBy(150); t.testScheduler.runCurrent() } }
        fun gone(ms: Int) = see(ms, { false }) { Reading() }
        fun pause(ms: Long) { t.testScheduler.advanceTimeBy(ms); t.testScheduler.runCurrent() }
    }
    private fun run(b: Run.() -> Unit) = runTest { Run(this, all).b() }
    private fun name(n: String, vararg a: String) = Reading(n, card = n, score = 1.0, alike = a.toSet())

    @Test fun landLeftInViewCountsOnce() = run {
        // 30 segundos quieta: el contorno se pierde a ratos y a veces no se lee nada
        see(30_000, { it % 9 !in 3..6 }) { i -> if (i % 9 in 4..6) Reading() else name("Forest", "BBB/2") }
        assertEquals(listOf("BBB/2"), got); assertTrue(asked.isEmpty())
    }
    @Test fun askingTheEditionDoesNotCountItAgain() = run {
        see(1500) { name("Forest") }; assertEquals(1, asked.size)
        pause(9000) // eligiendo la edición, con la cámara detenida
        see(6000) { name("Forest") }; assertEquals(1, asked.size); assertTrue(got.isEmpty())
    }
    @Test fun aWrongReadingInBetweenDoesNotCountItAgain() = run {
        see(1500) { name("Forest", "AAA/1") }; see(450) { name("Island", "AAA/9") }; see(4000) { name("Forest", "AAA/1") }
        assertEquals(1, got.count { it == "AAA/1" })
    }
    @Test fun takingItAwayAndBackCountsAgain() = run { see(1500) { name("Forest", "AAA/1") }; gone(1500); see(1500) { name("Forest", "AAA/1") }; assertEquals(listOf("AAA/1", "AAA/1"), got) }
    @Test fun sameNameWithOtherArtIsAnotherCard() = run { for (a in listOf("AAA/1", "BBB/2", "BBB/3")) see(1800) { name("Forest", a) }; assertEquals(listOf("AAA/1", "BBB/2", "BBB/3"), got) }
    @Test fun pileOfAlternatingLands() = run { see(1500) { name("Forest", "AAA/1") }; see(1800) { name("Island", "AAA/9") }; see(1500) { name("Forest", "AAA/1") }; assertEquals(listOf("AAA/1", "AAA/9", "AAA/1"), got) }
    @Test fun artAloneIsEnough() = run {
        // nombre ilegible: basta el dibujo; de dos impresiones iguales se prefiere la que no es de presentación
        see(1500) { Reading("Anillo solar", art = Art("Sol Ring", 30, 25, setOf("CCC/5", "PCCC/5S")), alike = setOf("CCC/5", "PCCC/5S")) }
        assertEquals(listOf("CCC/5"), got); assertTrue(asked.isEmpty())
    }
    @Test fun codeFromTheCardBelowIsIgnored() = run { see(1500) { name("Sol Ring", "CCC/5", "PCCC/5S").copy(set = "DDD", num = "7", bottom = listOf("U 0007", "DDD • EN")) }; assertEquals(listOf("CCC/5"), got) }
}
