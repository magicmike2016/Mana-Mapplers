package com.mazoteca.app

import com.mazoteca.app.data.*
import kotlin.random.Random
import kotlin.test.*

class SimTest {
    private fun i(n: String, mc: String, type: String, o: String = "") = infoOf(SfCard(name = n, mana_cost = mc, type_line = type, oracle_text = o))
    private val cards = listOf(i("Mountain", "", "Basic Land — Mountain", "({T}: Add {R}.)"), i("Island", "", "Basic Land — Island", "({T}: Add {U}.)"), i("Volcanic Island", "", "Land — Island Mountain", "({T}: Add {U} or {R}.)"),
        i("Sol Ring", "{1}", "Artifact", "{T}: Add {C}{C}."), i("Llanowar Elves", "{G}", "Creature — Elf", "{T}: Add {G}."), i("Izzet Signet", "{2}", "Artifact", "{1}, {T}: Add {U}{R}."), i("Command Tower", "", "Land", "{T}: Add one mana of any color in your commander's color identity."),
        i("Counterspell", "{U}{U}", "Instant"), i("Bear", "{2}{R}", "Creature — Bear"), i("Lotus Petal", "{0}", "Artifact", "{T}, Sacrifice this artifact: Add one mana of any color."), i("Boss", "{1}{R}", "Legendary Creature — Goblin")).associateBy { keyOf(it.n) }
    private fun s(field: List<String>, hand: List<String>, turn: Int = 3): Sim {
        var id = 0
        fun c(n: String) = SimCard(id++, n, keyOf(n))
        return Sim(true, "UR", true, true, List(20) { c("Island") }, phase = SimPhase.Play, turn = turn, field = field.map { Perm(c(it), since = 1) }, hand = hand.map { c(it) }) }
    private fun Sim.h(n: String) = hand.first { it.n == n }

    @Test fun readsMana() {
        assertEquals("1:R", cards["mountain"]!!.pm); assertEquals("1:UR", cards["volcanic island"]!!.pm); assertEquals("2:C", cards["sol ring"]!!.pm); assertEquals("1:UR", cards["izzet signet"]!!.pm); assertEquals("1:*", cards["command tower"]!!.pm); assertEquals("", cards["lotus petal"]!!.pm)
        assertEquals("1:RGW", manaOf("This land enters tapped.\n{T}: Add {R}, {G}, or {W}.")); assertEquals("1:CBR", manaOf("{T}: Add {C}.\n{T}: Add {B} or {R}. This land deals 1 damage to you.")); assertEquals("1:WUBRG", manaOf("{T}, Pay 1 life: Add one mana of any color.")); assertEquals("3:G", manaOf("{T}: Add {G}{G}{G}."))
        assertTrue(entersTapped("This land enters tapped.\n{T}: Add {R}.")); assertTrue(entersTapped("Temple of Epiphany enters the battlefield tapped.\nWhen it enters, scry 1."))
        assertFalse(entersTapped("As this land enters, you may pay 2 life. If you don't, it enters tapped.")); assertFalse(entersTapped("This land enters tapped unless you control two or more other lands.")); assertFalse(entersTapped("Creatures your opponents control enter tapped."))
    }

    @Test fun paysWithRightColors() {
        // la doble tiene que dar azul: la Mountain no puede
        var g = s(listOf("Volcanic Island", "Mountain", "Island"), listOf("Counterspell", "Bear")); assertNull(g.pay(g.h("Counterspell"), cards).why); val c = g.cast(g.h("Counterspell").id, cards)
        assertEquals(listOf("Mountain"), c.field.filter { !it.tapped }.map { it.c.n }); assertEquals("Counterspell", c.grave.single().n); assertEquals(2, c.spent)
        g = s(listOf("Mountain", "Mountain", "Island"), listOf("Counterspell")); assertEquals("Te falta maná azul.", g.pay(g.h("Counterspell"), cards).why); assertEquals(g, g.cast(g.h("Counterspell").id, cards))
        g = s(listOf("Mountain"), listOf("Bear")); assertEquals("Cuesta 3 y tienes 1 de maná.", g.pay(g.h("Bear"), cards).why)
        // Sol Ring paga lo genérico; lo que sobra queda flotando
        g = s(listOf("Sol Ring", "Mountain", "Island"), listOf("Bear", "Sol Ring")); val b = g.cast(g.h("Bear").id, cards); assertEquals(listOf("Island"), b.field.filter { !it.tapped && it.c.n != "Bear" }.map { it.c.n })
        val r = s(listOf("Sol Ring"), listOf("Sol Ring")).let { it.cast(it.h("Sol Ring").id, cards) }; assertEquals(listOf("C"), r.pool); assertEquals(3, r.manaNow(cards))
        // criatura recién llegada no da maná
        g = s(emptyList(), listOf("Llanowar Elves")).let { it.cast(it.h("Llanowar Elves").id, cards, true) }; assertEquals(0, g.manaNow(cards)); assertEquals(1, g.endTurn(cards).manaNow(cards))
        assertTrue(Cost("{2}{W/U}{B/P}{X}").let { it.total == 3 && it.phyrexian == listOf("B") && it.pips == listOf("WU") })
    }

    @Test fun londonMulligan() {
        val d = Deck("a", "A", cards = listOf(DeckCard("Boss", 1, "C"), DeckCard("Mountain", 60), DeckCard("Bear", 39), DeckCard("Island", 5, "S"))); val rnd = Random(4)
        var g = newSim(d, "R", true, true, rnd); assertEquals(7, g.hand.size); assertEquals(92, g.lib.size); assertEquals("Boss", g.command.single().n)
        g = g.mulligan(rnd); assertEquals(0, g.toBottom); assertEquals(1, g.keep().turn); assertEquals(8, g.keep().hand.size)
        g = g.mulligan(rnd).mulligan(rnd); assertEquals(2, g.toBottom); assertEquals(g, g.mulligan(rnd)); assertEquals(7, g.hand.size)
        val k = g.keep(); assertEquals(SimPhase.Bottom, k.phase); assertEquals(k, k.bottom(setOf(k.hand[0].id))); val out = k.hand.take(2); val p = k.bottom(out.map { it.id }.toSet()); assertEquals(out, p.lib.takeLast(2)); assertEquals(6, p.hand.size)
        val q = newSim(d.copy(fmt = "Modern"), "R", false, false, rnd).mulligan(rnd); assertEquals(1, q.toBottom); assertEquals(6, q.keep().bottom(setOf(q.hand[0].id)).hand.size)
    }

    @Test fun eightTurnsKeepEveryCard() {
        val d = Deck("a", "A", cards = listOf(DeckCard("Boss", 1, "C"), DeckCard("Mountain", 40), DeckCard("Bear", 59)))
        repeat(200) { seed -> val rnd = Random(seed); var g = newSim(d, "R", true, true, rnd).keep()
            while (g.phase != SimPhase.End) {
                if (g.phase == SimPhase.Discard) { g = g.discard(g.hand.take(g.excess).map { it.id }.toSet(), cards); continue }
                g.hand.firstOrNull { isLand(it, cards) }?.let { g = g.playLand(it.id, cards) }
                (g.command + g.hand).filter { !isLand(it, cards) }.forEach { if (g.pay(it, cards).why == null) g = g.cast(it.id, cards) }
                assertEquals((0..99).toList(), (g.hand + g.lib + g.grave + g.exile + g.command + g.field.map { it.c }).map { it.id }.sorted()); g = g.endTurn(cards) }
            assertEquals(8, g.stats.size); assertEquals(15, g.seen); assertTrue(g.stats.all { it.spent <= it.mana }) }
        // impuesto de comandante
        var g = s(List(6) { "Mountain" }, emptyList()).copy(command = listOf(SimCard(500, "Boss", "boss", true))); g = g.cast(500, cards); g = g.move(500, Zone.Command); assertEquals(2, g.tax(g.command[0])); assertEquals(4, Cost("{1}{R}", g.tax(g.command[0])).total)
    }
}
