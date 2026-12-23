package com.mazoteca.app

import com.mazoteca.app.data.*
import com.mazoteca.app.scan.*
import kotlin.test.*

class ScanTest {
    private val g = Guide(.1f, .1f, .9f, .8f)
    private val sets = setOf("C21", "NCC", "MKM", "LEA", "ONE", "DOM", "MOM", "BRO", "THB", "2X2", "SLD")
    /** y va de 0 (arriba de la carta) a 1 (abajo). */
    private fun l(t: String, y: Double, x: Double = .1) = OcrLine(t, (.1 + .8 * x).toFloat(), (.1 + .7 * y - .01).toFloat(), .3f, .02f)

    @Test fun modernCard() {
        val r = readCard(listOf(l("Damning Verdict 3 ☼☼", .06), l("Sorcery", .58), l("Destroy all creatures with no", .7), l("015/093 R", .94), l("NCC • EN  GABOLEPS", .96), l("™ & © 2022 Wizards of the Coast", .945, .6)), g, sets)
        assertEquals(Reading("Damning Verdict", "NCC", "15", "en"), r)
    }
    @Test fun newerLayoutAndSpanish() {
        val r = readCard(listOf(l("Anillo solar", .06), l("R 0263", .94), l("MKM • ES  Mike Bierek", .96)), g, sets)
        assertEquals(Reading("Anillo solar", "MKM", "263", "es"), r)
    }
    @Test fun confusedCharactersAndFoilStar() {
        assertEquals("C21", fixSet("CZI", sets)); assertEquals("DOM", fixSet("D0M", sets)); assertEquals("2X2", fixSet("2XZ", sets)); assertNull(fixSet("QQQ", sets))
        val r = readCard(listOf(l("Sol Ring", .05), l("O63/4O9 U", .94), l("CZ1 ★ EN Mike", .96)), g, sets)
        assertEquals(Reading("Sol Ring", "C21", "63", "en", true), r)
    }
    @Test fun oldCardGivesOnlyName() {
        val r = readCard(listOf(l("Lightning Bolt", .06), l("Illus. Christopher Rush", .92), l("© 1995 Wizards of the Coast, Inc.", .95)), g, sets)
        assertEquals(Reading("Lightning Bolt"), r)
    }
    @Test fun ignoresTextOutsideCard() {
        val r = readCard(listOf(OcrLine("Teclado", .3f, .01f, .3f, .02f), l("Opt", .05), OcrLine("ABC EN 123/456", .2f, .97f, .3f, .02f)), g, sets)
        assertEquals(Reading("Opt"), r)
    }
    @Test fun votesNeedAgreement() {
        val v = Votes(); val a = Reading("Sol Ring", "C21", "263", "en")
        assertNull(v.add(a)); assertNull(v.add(a.copy(num = "26"))); assertEquals("C21/263", v.add(a)?.print)
        v.clear(); var got: Reading? = null; var n = 0
        while (got == null && n < 20) { got = v.add(Reading("Lightning Bolt")); n++ }
        assertEquals(4, n)
    }
    @Test fun similarity() { assertTrue(similar("Damning Verdlct", "Damning Verdict") > .9); assertTrue(similar("Sol Ring", "Counterspell") < .4) }

    @Test fun commandersMoveWithoutDuplicates() {
        var s = Store().putDeck(Deck("a", "A", cards = listOf(DeckCard("A1", 1, "C"), DeckCard("B1", 1, "C"), DeckCard("C1"), DeckCard("Forest", 9))))
        fun l() = s.decks["a"]!!.cards.map { it.n + it.q + it.s }.sorted()
        s = s.setCommander("a", "C1"); assertEquals(listOf("A11", "B11C", "C11C", "Forest9"), l())
        s = s.setCommander("a", "C1"); assertEquals(listOf("A11", "B11C", "C11C", "Forest9"), l())
        s = s.moveInDeck("a", "Forest", "", "S", 9).moveInDeck("a", "Forest", "S", "", 4); assertEquals(listOf("A11", "B11C", "C11C", "Forest4", "Forest5S"), l())
    }
    @Test fun addToBuiltDeckAndMaybe() {
        var s = Store().addCard(Card("Sol Ring", q = 1)).putDeck(Deck("a", "A", cards = listOf(DeckCard("Krenko", 1, "C")))).build("a")
        s = s.addToDeck("a", "Sol Ring", 1); assertEquals(1, s.decks["a"]!!.alloc["sol ring"])
        s = s.addToDeck("a", "Opt", 2, "S"); assertEquals(2, Index(s).stat(s.decks["a"]!!).total); assertTrue(Index(s).missing(true).none { it.k == "opt" })
        s = s.takeFromDeck("a", "Sol Ring", 1); assertEquals(1, Index(s).free("sol ring"))
        assertEquals("S", parseList("Deck\n1 Opt\n\nMaybeboard\n1 Bolt").cards[1].sec)
    }
}
