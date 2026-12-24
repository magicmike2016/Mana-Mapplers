package com.mazoteca.app

import com.mazoteca.app.data.*
import kotlinx.serialization.builtins.*
import kotlinx.serialization.json.*
import java.io.File
import kotlin.test.*

/** Compara la app con resultados que calculó el código de la web. Se salta si no está el archivo de comparación. */
class ParityTest {
    private val pre by lazy { json.decodeFromString(ListSerializer(PreDeck.serializer()), File("../../docs/commander-decks.json").readText()) }
    private fun JsonElement?.s() = this!!.jsonPrimitive.content
    private fun JsonElement?.l() = this!!.jsonArray.map { it.s() }

    @Test fun sameAsWeb() {
        val f = File("/tmp/fix/par.json"); if (!f.exists()) return
        val j = json.parseToJsonElement(f.readText()).jsonObject
        val info = j["cards"]!!.jsonArray.map { json.decodeFromJsonElement(SfCard.serializer(), it) }.associate { keyOf(it.name) to infoOf(it) }
        for ((k, w) in j["info"]!!.jsonObject) { val a = info[k] ?: fail("falta $k"); val o = w.jsonObject; fun b(x: String) = o[x].s() == "1" || o[x].s() == "true"
            assertEquals(listOf(o["n"].s(), o["ci"].s(), b("l"), o["r"].s(), o["ok"].s() == "1", b("cmd"), b("x"), b("cr"), o["lg"].s(), b("bas"), b("bg"), o["pt"].s(), o["many"].s(), o["ty"].s()), listOf(a.n, a.ci, a.l, a.r, a.ok, a.cmd, a.x, a.cr, a.lg, a.bas, a.bg, a.pt, "${a.many}", a.ty), k) }
        for (c in j["cases"]!!.jsonArray.map { it.jsonObject }) {
            val cmd = c["cmd"].s(); val st = json.decodeFromJsonElement(Store.serializer(), c["store"]!!); val x = Index(st); val d = st.decks["d"]!!
            val fit = Fit(keyOf(cmd), info[keyOf(cmd)]!!, json.decodeFromJsonElement(Profile.serializer(), c["prof"]!!), pre, c["pop"].l(), info)
            c["arm"]!!.jsonArray.forEachIndexed { i, w -> val o = w.jsonObject; val only = (o["only"] as? JsonArray)?.l()?.toSet(); val p = buildDeck(i % 5 + 1, x, fit, only, "Prueba"); assertEquals(o["note"].s(), p.note); assertEquals(o["name"].s(), p.name); assertEquals(o["from"].s(), p.from); assertEquals(o["cards"].l(), p.cards.map { "${it.q} ${it.n} ${it.s}" }, "$cmd B${i + 1}"); assertEquals(o["must"].l().toSet(), p.must); assertEquals(o["sug"].l().toSet(), p.sug); assertEquals(100, p.cards.sumOf { it.q }) }
            val rules = commanderRules(d, x, info).issues; val wr = c["rules"]!!.jsonArray.map { it.jsonArray }; assertEquals(wr.map { it[0].s() }, rules.map { it.text }); assertEquals(wr.map { it[1].l() }, rules.map { it.cards })
            val b = bracketOf(d.main(), info); assertEquals(c["br"].l(), listOf("${b.n}", b.label, b.why, "${b.gc.size}"))
            val id = ideasFor(d, x, fit); val wi = c["ideas"]!!.jsonObject; assertEquals(wi["own"].l(), id.own.map { it.k + "|" + it.why }); assertEquals(wi["buy"].l(), id.buy.map { it.k + "|" + it.why })
            val sw = swapsFor(d, x, fit, swapCandidates(d, x, true)); assertEquals(c["swaps"]!!.jsonArray.map { it.l() }, sw.list.map { listOf(it.out, it.into, if (it.side) "side" else "col", it.whyIn, it.whyOut) })
            val back = readShare(c["link"].s())!!; assertEquals(d.cards, back.cards); assertEquals(d.name, back.name); assertEquals(d.cards, readShare(shareLink(d))!!.cards)
        }
        val v = parseCsv(j["csv"].s()); val o = j["csvR"]!!.jsonObject; assertTrue(looksCsv(j["csv"].s())); assertEquals(o["cards"].l(), v.cards.map { listOf(it.n, it.q, it.s, it.sn, it.c, it.f).joinToString("|") }); assertEquals(1, v.decks.size); assertEquals(4, v.lists)
        val s = Store().importCsv(v, false, true); assertEquals(1, s.decks.values.single().alloc["sol ring"]); assertEquals(2, s.importCsv(v, false, true).cards.values.first { it.n == "Sol Ring" }.q); assertEquals(1, s.importCsv(v, true, true).cards.values.first { it.n == "Sol Ring" }.q)
    }

    @Test fun bulkOps() {
        var s = Store().addCard(Card("Sol Ring", q = 1)).addCard(Card("Opt", q = 3)).putDeck(Deck("a", "A", cards = listOf(DeckCard("Krenko", 1, "C"), DeckCard("Sol Ring"), DeckCard("Opt", 2)))).build("a").putDeck(Deck("b", "B", cards = listOf(DeckCard("Sol Ring"), DeckCard("Bolt"))))
        val p = Index(s).plan(s.decks["b"]!!); assertEquals(0, p.ready); assertEquals(1, p.take.size); assertEquals(listOf("bolt" to 1), p.miss)
        val t = s.release(p.take).build("b"); assertEquals(1, t.decks["b"]!!.alloc["sol ring"]); assertNull(t.decks["a"]!!.alloc["sol ring"])
        assertEquals(1, s.build("b").putCard("b", "sol ring").decks["b"]!!.alloc["sol ring"])
        s = s.moveAll("a", "a", setOf("opt|"), "S"); assertEquals("S", s.decks["a"]!!.cards.first { it.n == "Opt" }.s); assertEquals(3, Index(s).free("opt"))
        s = s.moveAll("a", "a", setOf("opt|S"), ""); assertEquals(2, s.decks["a"]!!.alloc["opt"])
        s = s.swap("a", "sol ring", "Bolt"); assertEquals(setOf("Krenko|C", "Opt|", "Sol Ring|S", "Bolt|"), s.decks["a"]!!.cards.map { it.n + "|" + it.s }.toSet())
        s = s.addAll("a", List(3) { DeckCard("Opt") }); assertEquals(5, s.decks["a"]!!.cards.first { it.n == "Opt" }.q); assertEquals(3, s.decks["a"]!!.alloc["opt"])
        assertEquals("Lightning Bolt", s.addCard(Card("Lightnin Bolt")).renameCard("lightnin bolt", "Lightning Bolt").cards.values.last().n)
        assertNull(readShare("https://x/#d=zBASURA")); assertNull(readShare("hola"))
    }
}
