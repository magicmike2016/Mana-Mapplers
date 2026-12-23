package com.mazoteca.app

import com.mazoteca.app.data.*
import kotlin.test.*

class RulesTest {
    private fun base(): Store {
        var s = Store()
        s = s.addCard(Card("Sol Ring", "C21", "Commander 2021", "263", q = 2))
        s = s.addCard(Card("Lim-Dûl's Vault", "ALL", q = 1))
        s = s.addCard(Card("Skullclamp", q = 1))
        return s
    }

    @Test fun keyIgnoresAccentsAndFaces() {
        assertEquals("lim-dul's vault", keyOf("Lim-Dûl’s Vault"))
        assertEquals("fire", keyOf("Fire // Ice"))
    }

    @Test fun addMergesSameEditionOnly() {
        var s = base().addCard(Card("Sol Ring", "c21", c = "263", q = 1))
        assertEquals(3, Index(s).own["sol ring"])
        assertEquals(1, s.cards.values.count { it.n == "Sol Ring" })
        s = s.addCard(Card("Sol Ring", "CMM", c = "400", f = "foil", q = 1))
        assertEquals(2, s.cards.values.count { it.n == "Sol Ring" })
        s = s.addCard(Card("Sol Ring", "CMM", c = "400", f = "foil", q = 1, lang = "es", cond = "LP"))
        assertEquals(3, s.cards.values.count { it.n == "Sol Ring" })
    }

    @Test fun buildTakesOnlyFreeCopiesAndClashes() {
        var s = base()
        s = s.putDeck(Deck("a", "Uno", cards = listOf(DeckCard("Sol Ring", 1), DeckCard("Skullclamp", 1))))
        s = s.putDeck(Deck("b", "Dos", cards = listOf(DeckCard("Sol Ring", 1), DeckCard("Skullclamp", 1), DeckCard("Opt", 1))))
        s = s.build("a")
        var x = Index(s)
        assertEquals(DeckStat(2, 2, 0, 0, 0), x.stat(s.decks["a"]!!))
        assertEquals(1, x.free("sol ring"))
        s = s.build("b"); x = Index(s)
        val st = x.stat(s.decks["b"]!!)
        assertEquals(3, st.total); assertEquals(1, st.have); assertEquals(1, st.busy); assertEquals(1, st.miss)
        assertEquals(listOf("skullclamp"), x.clashes().map { it.k })
        assertEquals(setOf("opt"), x.missing(false).map { it.k }.toSet())
        assertEquals(1, x.bestCombo().size)
        s = s.unbuild("a"); x = Index(s)
        assertEquals(1, x.free("sol ring"))
        assertEquals(1, x.free("skullclamp"))
    }

    @Test fun reconcileWhenCopiesRemoved() {
        var s = base().putDeck(Deck("a", "Uno", cards = listOf(DeckCard("Sol Ring", 2)))).build("a")
        val id = s.cards.entries.first { it.value.n == "Sol Ring" }.key
        s = s.setQty(id, 1)
        assertEquals(1, s.decks["a"]!!.alloc["sol ring"])
    }

    @Test fun parseListFormats() {
        val p = parseList("""
            About
            Name Goblins
            Commander
            1 Krenko, Mob Boss
            Deck
            2x Sol Ring (C21) 263 *F*
            Lightning Bolt x3
            SB: 1 Opt
            Maybeboard
            1 Counterspell
        """.trimIndent())
        assertEquals("Goblins", p.name)
        assertEquals(listOf("Krenko, Mob Boss", "Sol Ring", "Lightning Bolt", "Opt", "Counterspell"), p.cards.map { it.n })
        assertEquals("C", p.cards[0].sec)
        assertEquals(Triple("C21", "263", "foil"), Triple(p.cards[1].set, p.cards[1].num, p.cards[1].f))
        assertEquals(3, p.cards[2].q)
        assertEquals("S", p.cards[3].sec)
    }

    @Test fun commanderSectionEndsAtBlankLine() {
        assertEquals(listOf("C", "", ""), parseList("Commander\n1 Krenko, Mob Boss\n\n1 Sol Ring\n30 Mountain").cards.map { it.sec })
        assertEquals(listOf("C", "", "", ""), parseList("Commander\n1 Krenko, Mob Boss\n1 Sol Ring\n1 Opt\n1 Bolt").cards.map { it.sec })
        val s = Store().putDeck(Deck("a", "A", cards = listOf(DeckCard("Krenko", 1, "C"), DeckCard("Sol Ring", 1, "C"), DeckCard("Opt", 1, "C"))))
        assertEquals(listOf("C", "", ""), s.decks["a"]!!.cards.map { it.s })
    }

    @Test fun webBackupRoundTrip() {
        val web = """{"app":"mazoteca","v":1,"cards":{"sol ring|C21|263|":{"n":"Sol Ring","s":"C21","sn":"Commander 2021","c":"263","f":"","q":2}},"decks":{"x1":{"id":"x1","name":"Krenko","fmt":"Commander","col":2,"cards":[{"n":"Sol Ring","q":1,"s":""}],"alloc":{"sol ring":1},"built":true}}}"""
        val s = json.decodeFromString(Store.serializer(), web)
        assertEquals(2, s.cards.values.first().q)
        assertTrue(s.decks["x1"]!!.built)
        val back = json.decodeFromString(Store.serializer(), json.encodeToString(Store.serializer(), s))
        assertEquals(s, back)
    }

    @Test fun deckTextAndCsv() {
        val d = Deck("a", "Krenko", cards = listOf(DeckCard("Krenko, Mob Boss", 1, "C"), DeckCard("Sol Ring", 1)))
        assertEquals("Commander\n1 Krenko, Mob Boss\n\nDeck\n1 Sol Ring", deckText(d))
        val csv = deckCsv(d, Index(base()))
        assertTrue(csv.contains("1,\"Krenko, Mob Boss\",,,,commander"))
        assertTrue(csv.contains("1,Sol Ring,c21,263,,main"))
    }
}
