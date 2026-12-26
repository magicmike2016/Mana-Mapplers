package com.mazoteca.app

import com.mazoteca.app.data.*
import com.mazoteca.app.scan.*
import com.mazoteca.app.scan.Zone
import kotlin.test.*

class ScanTest {
    private val g = Guide(.1f, .1f, .9f, .8f)
    private val sets = setOf("C21", "NCC", "MKM", "LEA", "ONE", "DOM", "MOM", "BRO", "THB", "2X2", "SLD")
    /** y va de 0 (arriba de la carta) a 1 (abajo). */
    private fun l(t: String, y: Double, x: Double = .1) = OcrLine(t, (.1 + .8 * x).toFloat(), (.1 + .7 * y - .01).toFloat(), .3f, .02f)

    @Test fun modernCard() {
        val r = readCard(listOf(l("Damning Verdict 3 ☼☼", .06), l("Sorcery", .58), l("Destroy all creatures with no", .7), l("015/093 R", .94), l("NCC • EN  GABOLEPS", .96), l("™ & © 2022 Wizards of the Coast", .945, .6)), g, sets)
        assertEquals(Reading("Damning Verdict", "NCC", "15", "en"), r.copy(bottom = emptyList(), texts = emptyList()))
    }
    @Test fun newerLayoutAndSpanish() {
        val r = readCard(listOf(l("Anillo solar", .06), l("R 0263", .94), l("MKM • ES  Mike Bierek", .96)), g, sets)
        assertEquals(Reading("Anillo solar", "MKM", "263", "es"), r.copy(bottom = emptyList(), texts = emptyList()))
    }
    @Test fun confusedCharactersAndFoilStar() {
        assertEquals("C21", fixSet("CZI", sets)); assertEquals("DOM", fixSet("D0M", sets)); assertEquals("2X2", fixSet("2XZ", sets)); assertNull(fixSet("QQQ", sets))
        val r = readCard(listOf(l("Sol Ring", .05), l("O63/4O9 U", .94), l("CZ1 ★ EN Mike", .96)), g, sets)
        assertEquals(Reading("Sol Ring", "C21", "63", "en", true), r.copy(bottom = emptyList(), texts = emptyList()))
    }
    @Test fun oldCardGivesOnlyName() {
        val r = readCard(listOf(l("Lightning Bolt", .06), l("Illus. Christopher Rush", .92), l("© 1995 Wizards of the Coast, Inc.", .95)), g, sets)
        assertEquals(Reading("Lightning Bolt"), r.copy(bottom = emptyList(), texts = emptyList()))
    }
    @Test fun ignoresTextOutsideCard() {
        val r = readCard(listOf(OcrLine("Teclado", .3f, .01f, .3f, .02f), l("Opt", .05), OcrLine("ABC EN 123/456", .2f, .97f, .3f, .02f)), g, sets)
        assertEquals(Reading("Opt"), r.copy(bottom = emptyList(), texts = emptyList()))
    }
    @Test fun votesNeedAgreement() {
        val v = Votes(); val a = Reading("Sol Ring", "C21", "263", "en")
        assertNull(v.add(a)); assertNull(v.add(a.copy(num = "26"))); assertEquals("C21/263", v.add(a)?.print)
        v.clear(); var got: Reading? = null; var n = 0
        while (got == null && n < 20) { got = v.add(Reading("Lightning Bolt")); n++ }
        assertEquals(4, n)
    }
    private val names = NameIndex(listOf("Sol Ring", "Opt", "Witherbloom, the Balancer", "Witherbloom Command", "Fire // Ice", "Jötun Grunt", "Lightning Bolt", "Lightning Bolts Up", "Delver of Secrets // Insectile Aberration", "Krenko, Mob Boss") + List(33_000) { i -> "Carta " + ("abcdefghijklmnopqrstuvwxyz".map { c -> c + (i * 7 + c.code) % 5 }.shuffled(kotlin.random.Random(i)).take(4 + i % 14).joinToString("")) })
    @Test fun knowsNamesWithoutInternet() {
        assertEquals("Witherbloom, the Balancer", names.find("Witherbloorn, the Ba1ancer")?.name)
        assertEquals("Sol Ring", names.find("5ol Ring")?.name); assertEquals("Opt", names.find("Opt")?.name); assertNull(names.find("Oqt")); assertEquals("Fire // Ice", names.find("Fire")?.name)
        assertEquals("Jötun Grunt", names.find("Jotun Grunt")?.name); assertEquals("Krenko, Mob Boss", names.find("Krenko, Mob Boss R R")?.name); assertNull(names.find("Legendary Creature"))
        assertEquals("Delver of Secrets // Insectile Aberration", names.find("Insectile Aberration")?.name)
        val r = readCard(listOf(l("Witherbloom, the Ba1ancer 6OO", .06), l("M 0245", .94), l("SOS • EN Chase Stone", .96)), g, sets, names); assertEquals("Witherbloom, the Balancer", r.card)
        // carta chueca, fuera del marco
        assertEquals("Lightning Bolt", readCard(listOf(l("Lightning Bolt", .4), l("Instant", .7), l("CLU EN Mike", .9)), g, sets, names).let { assertEquals(listOf("CLU EN Mike"), it.bottom); it.card })
        var n = 0; val t = kotlin.time.TimeSource.Monotonic.markNow(); repeat(40) { if (names.find("Texto cualquiera $it largo de regla".replace("$it", "x".repeat(it % 9))) != null) n++ }
        println("BUSQUEDA ms por renglón: " + t.elapsedNow().inWholeMicroseconds / 40000.0)
    }
    private fun pr(set: String, num: String, year: Int, artist: String = "Ana Ruiz") = SfCard("X", set.lowercase(), collector_number = num, released_at = "$year-05-01", artist = artist)
    private fun pick(l: List<SfCard>, vararg t: String, n: Int = 1) = pickPrint(l, List(n) { t.toList() }).let { it.ranked[0].set.uppercase() + "/" + it.ranked[0].collector_number + if (it.sure) "" else "?" }
    @Test fun specialFrames() {
        val idx = NameIndex(listOf("Thranduil, the Elvenking", "Elvenking's Guard", "High Fantasy", "Sol Ring")); val ss = setOf("HOB", "SOS", "C21")
        fun top(vararg n: Pair<String, Double>) = n.map { l(it.first, it.second) }.toTypedArray()
        val low = arrayOf(l("R 0246", .935), l("HOB★EN JAMES BOUSEMA", .955), l("™ & © 2026 Wizards of the Coast", .945), l("5/6", .87))
        // nombre en dos renglones, debajo del tipo y del autor
        val r = readCard(listOf(*top("LEGENDARY CREATURE — ELF NOBLE" to .06, "J.R.R. TOLKIEN" to .1, "Chranduil, the" to .16, "Elvenking" to .24), *low), g, ss, idx)
        assertEquals("Thranduil, the Elvenking", r.card); assertEquals("HOB/246", r.print); assertTrue(r.foil); assertEquals("en", r.lang)
        // aunque el nombre no se entienda, el código de abajo y el artista la confirman
        val c = SfCard("Thranduil, the Elvenking", "hob", collector_number = "246", artist = "James Bousema"); val q = readCard(listOf(*top("LEGENDARY CREATURE — ELF NOBLE" to .06, "@bcomdvil tbe" to .16), *low), g, ss, idx)
        assertNull(q.card); assertNull(q.name?.takeIf { "LEGEND" in it }); assertTrue(confirms(c, q)); assertFalse(confirms(c.copy(name = "Otra carta", artist = "Ana Ruiz"), q))
        assertTrue(confirms(c.copy(artist = null), q.copy(texts = listOf("Thranduil has all activated abilities"))))
        for ((t, f) in listOf("HOB★EN" to true, "HOB*EN" to true, "HOBXEN" to true, "HOB X EN" to true, "HOB • EN" to false, "HOBOEN" to false, "HOB EN" to false)) assertEquals(listOf(SetCode("HOB", "en", f)), setCodes(t, ss), t)
    }
    @Test fun findsEditionWithPartialClues() {
        val ps = listOf(pr("SOS", "245", 2026), pr("PSOS", "245p", 2026), pr("SOS", "312", 2026, "Mike Bierek"), pr("C21", "263", 2021), pr("LEA", "161", 1993, "Christopher Rush"), pr("4ED", "208", 1995, "Christopher Rush"))
        assertEquals("SOS/245", pick(ps, "M 0245", "SOS • EN Ana Ruiz", "™ & © 2026 Wizards"))
        assertEquals("SOS/245", pick(ps, "M 0245", "S0SoEN Ana Ruiz"))         // punto leído como letra
        assertEquals("SOS/312", pick(ps, "SOS EN Mike Bierek"))                  // sin número, por el artista
        assertEquals("C21/263", pick(ps, "263/409 U", n = 2))                           // solo el número con su total
        assertEquals("C21/263", pick(ps, "C21 EN"))
        assertEquals("SOS/245?", pick(ps, "SOS EN"))                             // hay dos: pregunta
        assertEquals("4ED/208?", pick(ps, "Illus. Christopher Rush", "© 1995 Wizards of the Coast, Inc."))
        assertTrue(pick(ps, "10/10").endsWith("?")); assertTrue(pick(ps, "").endsWith("?")); assertEquals("LEA/161", pick(ps.filter { it.set == "lea" }, ""))
    }
    @Test fun stripsAreUprightAndMapBack() {
        // carta derecha de 90 x 160 con un punto claro en (20, 30); la cámara la entrega girada
        for (rot in listOf(0, 90, 180, 270)) { val uw = 90; val uh = 160; val side = rot % 180 != 0; val cw = if (side) uh else uw; val ch = if (side) uw else uh; val stride = cw + 20; val y = ByteArray(stride * (ch + 10)) { 40 }
            for (v in 28..32) for (u in 18..22) { val (a, b) = when (rot) { 90 -> v to ch - 1 - u; 180 -> cw - 1 - u to ch - 1 - v; 270 -> cw - 1 - v to u; else -> u to v }; y[(b + 7) * stride + a + 11] = 120 }
            val z = Zone(0f, .1f, 1f, .4f, 180); val s = makeStrips(y, stride, 11, 7, cw, ch, rot, listOf(Zone(0f, .5f, 1f, .6f, 90), z)); assertEquals(180, s.w); assertEquals(s.w * s.h * 3 / 2, s.nv21.size)
            val on = (0 until s.w * s.h).filter { (s.nv21[it].toInt() and 255) > 100 && it / s.w > 40 }; val cx = on.map { it % s.w }.average().toInt(); val cy = on.map { it / s.w }.average().toInt()
            val o = s.line("x", cx - 2, cy - 2, cx + 2, cy + 2)!!; assertTrue(kotlin.math.abs((o.x + o.w / 2) * uw - 20) < 1.6 && kotlin.math.abs((o.y + o.h / 2) * uh - 30) < 1.6, "giro $rot: ${o.x * uw} ${o.y * uh}") }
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
