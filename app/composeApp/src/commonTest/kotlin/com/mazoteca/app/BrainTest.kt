package com.mazoteca.app

import com.mazoteca.app.data.*
import kotlin.random.Random
import kotlin.test.*
import kotlin.time.measureTime

/** Formatos, temas, presupuesto, ideas de comandantes y simulación automática. */
class BrainTest {
    private val all = mapOf("commander" to "legal", "modern" to "legal", "legacy" to "legal", "vintage" to "legal", "pauper" to "not_legal", "standard" to "not_legal")
    private fun c(n: String, mc: String, type: String, o: String, ci: String = mc.filter { it in "WUBRG" }.toSet().joinToString(""), lg: Map<String, String> = all) =
        infoOf(SfCard(name = n, mana_cost = mc, cmc = Cost(mc).total.toDouble(), type_line = type, oracle_text = o, color_identity = ci.map { "$it" }, colors = mc.filter { it in "WUBRG" }.toSet().map { "$it" }, legalities = lg))
    private val real = listOf(
        c("Krenko, Mob Boss", "{2}{R}{R}", "Legendary Creature — Goblin Warrior", "{T}: Create X 1/1 red Goblin creature tokens, where X is the number of Goblins you control."),
        c("Meren of Clan Nel Toth", "{2}{B}{G}", "Legendary Creature — Human Shaman", "Whenever another creature you control dies, you get an experience counter.\nAt the beginning of your end step, choose target creature card in your graveyard. If that card's mana value is less than or equal to the number of experience counters you have, return it to the battlefield. Otherwise, put it into your hand."),
        c("Gisa and Geralf", "{2}{U}{B}", "Legendary Creature — Human Wizard", "When Gisa and Geralf enters, mill four cards.\nDuring each of your turns, you may cast a Zombie creature spell from your graveyard."),
        c("Goblin Chieftain", "{1}{R}{R}", "Creature — Goblin", "Haste\nOther Goblin creatures you control get +1/+1 and have haste."),
        c("Skirk Prospector", "{R}", "Creature — Goblin", "Sacrifice a Goblin: Add {R}."),
        c("Cultivate", "{2}{G}", "Sorcery", "Search your library for up to two basic land cards, reveal those cards, put one onto the battlefield tapped and the other into your hand, then shuffle."),
        c("Explosive Vegetation", "{3}{G}", "Sorcery", "Search your library for up to two basic land cards, put them onto the battlefield tapped, then shuffle."),
        c("Divination", "{2}{U}", "Sorcery", "Draw two cards."), c("Faithless Looting", "{R}", "Sorcery", "Draw two cards, then discard two cards.\nFlashback {2}{R} (You may cast this card from your graveyard for its flashback cost. Then exile it.)"),
        c("Phyrexian Arena", "{1}{B}{B}", "Enchantment", "At the beginning of your upkeep, you draw a card and you lose 1 life."), c("Lightning Bolt", "{R}", "Instant", "Lightning Bolt deals 3 damage to any target."),
        c("Llanowar Elves", "{G}", "Creature — Elf Druid", "{T}: Add {G}."), c("Bear Cub", "{1}{G}", "Creature — Bear", ""), c("Gravedigger", "{3}{B}", "Creature — Zombie", "When this creature enters, you may return target creature card from your graveyard to your hand."),
        c("Black Lotus", "{0}", "Artifact", "{T}, Sacrifice this artifact: Add three mana of any one color.", "", mapOf("vintage" to "restricted", "legacy" to "banned", "commander" to "banned", "modern" to "not_legal")),
        c("Mountain", "", "Basic Land — Mountain", "({T}: Add {R}.)", "R"), c("Forest", "", "Basic Land — Forest", "({T}: Add {G}.)", "G"), c("Coat of Arms", "{5}", "Artifact", "Each creature gets +1/+1 for each other creature on the battlefield that shares at least one creature type with it."),
    ).associateBy { keyOf(it.n) }
    private fun i(n: String) = real[keyOf(n)]!!

    @Test fun readsThemes() {
        assertTrue("t:Goblin" in i("Krenko, Mob Boss").themes); assertTrue("tokens" in i("Krenko, Mob Boss").themes); assertTrue("t:Zombie" in i("Gisa and Geralf").themes && "grave" in i("Gisa and Geralf").themes, "${i("Gisa and Geralf").themes}")
        assertTrue("grave" in i("Meren of Clan Nel Toth").themes && "sac" in i("Meren of Clan Nel Toth").themes, "${i("Meren of Clan Nel Toth").themes}"); assertFalse("t:Human" in i("Meren of Clan Nel Toth").themes)
        val k = mainThemes(i("Krenko, Mob Boss").themes); assertEquals("t:Goblin", k[0])
        assertTrue(synergy(k, i("Goblin Chieftain")) > synergy(k, i("Lightning Bolt")) + .8); assertTrue(synergy(k, i("Coat of Arms")) > .3); assertEquals(0.0, synergy(k, i("Divination")))
        assertTrue("down" in themesIn("Kaust, Eyes of the Glade", "{T}: Turn target face-down creature you control face up.").split(' ')); assertEquals(2, i("Divination").dn); assertEquals(0, i("Faithless Looting").dn); assertTrue(i("Phyrexian Arena").dr); assertEquals(0, i("Phyrexian Arena").dn); assertEquals(1, i("Cultivate").fl); assertEquals(2, i("Explosive Vegetation").fl)
        assertTrue(kindMatches("Zombie", "zombi") && kindMatches("Zombie", "Zombies") && kindMatches("Dinosaur", "dinosaurio") && kindMatches("Elf", "elves") && kindMatches("Elf", "elfos") && kindMatches("Equipment", "equipo") && !kindMatches("Goblin", "zombi"))
    }

    @Test fun formatRules() {
        val s = Store().addCard(Card("Lightning Bolt", q = 8)); fun r(d: Deck) = rulesOf(d, Index(s.putDeck(d)), real).issues.map { it.text }
        val ok = Deck("a", "A", "Modern", cards = listOf(DeckCard("Lightning Bolt", 4), DeckCard("Mountain", 56))); assertEquals(emptyList(), r(ok))
        assertTrue(r(ok.copy(cards = ok.cards + DeckCard("Lightning Bolt", 1, "S"))).single().startsWith("Máximo 4 copias"))
        assertTrue(r(ok.copy(cards = listOf(DeckCard("Mountain", 50)))).single().contains("Modern pide 60"))
        assertTrue(r(ok.copy(cards = ok.cards + DeckCard("Mountain", 16, "S"))).single().contains("el máximo es 15"))
        assertTrue(r(ok.copy(fmt = "Pauper")).any { it.startsWith("No son legales en Pauper") }); assertTrue(r(ok.copy(fmt = "Legacy", cards = ok.cards + DeckCard("Black Lotus"))).single().startsWith("Prohibidas en Legacy"))
        assertEquals(emptyList(), r(ok.copy(fmt = "Vintage", cards = ok.cards + DeckCard("Black Lotus")))); assertTrue(r(ok.copy(fmt = "Vintage", cards = ok.cards + DeckCard("Black Lotus", 2))).single().startsWith("Restringidas"))
        assertEquals(emptyList(), r(ok.copy(fmt = "Limitado", cards = listOf(DeckCard("Lightning Bolt", 7), DeckCard("Mountain", 33))))); assertEquals(emptyList(), r(ok.copy(fmt = "Otro", cards = listOf(DeckCard("Mountain", 3)))))
        // los formatos que no se conocen no marcan errores ni se pierden
        assertEquals(emptyList(), r(ok.copy(fmt = "Cubo", cards = listOf(DeckCard("Mountain", 3)))))
        assertTrue(Deck("b", "B", "Brawl").isMaybe(DeckCard("x", 1, "S"))); assertFalse(Deck("b", "B", "Modern").isMaybe(DeckCard("x", 1, "S")))
        assertEquals(FMTS.size, FMTS.map { it.id }.toSet().size); assertEquals(FMTS.count { it.key.isNotEmpty() }, FMTS.filter { it.key.isNotEmpty() }.map { it.code }.toSet().size)
    }

    /* ---------- una colección grande de mentira ---------- */
    private val rnd = Random(5); private val tribes = listOf("Goblin", "Zombie", "Elf", "Dragon")
    private val world: Map<String, Info> = HashMap(real).also { m ->
        for (n in 0 until 900) { val col = "WUBRG"[n % 5]; val t = tribes[n % 4]; val g = 1 + n % 6; val mc = "{${g - 1}}{$col}"
            val (ty, o) = when (n % 9) { 0, 1, 2 -> "Creature — $t" to "Other ${t}s you control get +1/+1."; 3 -> "Instant" to "Destroy target creature."; 4 -> "Sorcery" to "Draw two cards."; 5 -> "Artifact" to "{T}: Add {$col}."; 6 -> "Creature — Human" to "Flying"; 7 -> "Sorcery" to "Destroy all creatures."; else -> "Enchantment" to "Whenever you gain life, draw a card." }
            val k = c("Carta $n", mc, ty, o, "$col"); m[keyOf(k.n)] = k }
        for ((a, b) in listOf("WU", "UB", "BR", "RG", "GW").map { it[0] to it[1] }) for (n in 0 until 12) c("Doble $a$b $n", "", "Land", "{T}: Add {$a} or {$b}.", "$a$b").let { m[keyOf(it.n)] = it }
        for ((n, x) in listOf("Plains" to "W", "Island" to "U", "Swamp" to "B")) c(n, "", "Basic Land — $n", "({T}: Add {$x}.)", x).let { m[keyOf(n)] = it } }
    private val price = world.keys.associateWith { if (it in BASIC) .15 else listOf(.2, .5, 1.0, 3.0, 12.0, 60.0)[rnd.nextInt(6)] }
    private fun fit(ck: String, f: Fmt = COMMANDER, ci: String? = null, th: List<String>? = null): Fit { val c = if (ck.isEmpty()) Info("", ci!!) else world[keyOf(ck)]!!
        val fits = world.keys.filter { k -> world[k]!!.ci.all { it in c.ci } && k !in BASIC }; val pop = fits.filter { !world[it]!!.l }.shuffled(Random(3)); val t = th ?: mainThemes(c.themes)
        return Fit(if (ck.isEmpty()) "" else keyOf(ck), c, Profile(), emptyList(), pop, world, f, pop.filter { synergy(t, world[it]!!) > .8 }.take(150), t, fits.filter { world[it]!!.l }) }
    private fun store(n: Int) = Store().addCards(world.values.filter { !it.l }.shuffled(Random(9)).take(n).map { Card(it.n, q = 1) })

    @Test fun staysOnBudget() {
        val x = Index(store(200)); val f = fit("Gisa and Geralf"); val rate = 18.0; var last = -1.0
        for (b in listOf(Budget.Low, Budget.Mid, Budget.High, Budget.Free)) { val p = Purse(b, b.usd(rate)) { price[it] }; val d = buildDeck(3, x, f, purse = p); val cs = d.deck().cards
            assertEquals(100, cs.sumOf { it.q }, b.name); assertEquals(1, cs.count { it.s == "C" }); assertEquals(emptyList(), rulesOf(d.deck(), x, world).issues.map { it.text })
            val cost = cs.sumOf { c -> keyOf(c.n).let { k -> maxOf(0, c.q - (x.own[k] ?: 0)) * price[k]!! } } * rate; if (b.mxn != null) assertTrue(cost <= b.mxn!! + .01, "$b: $cost")
            // con límite, ninguna tierra de mil pesos
            if (b.mxn != null) cs.filter { world[keyOf(it.n)]!!.l }.forEach { assertTrue(price[keyOf(it.n)]!! * rate <= b.mxn!! * .04 + 5, it.n) }
            val syn = cs.count { f.syn(keyOf(it.n)) > .3 }; println("$b: $cost MXN, $syn del tema, ${cs.count { x.free(keyOf(it.n)) > 0 }} libres"); assertTrue(syn >= 15, "$b: $syn"); assertTrue(cs.any { x.free(keyOf(it.n)) > 0 }); last = maxOf(last, cost) }
        val own = buildDeck(2, x, f, purse = Purse(Budget.Own, 0.0) { price[it] }); assertEquals(100, own.deck().cards.sumOf { it.q }); assertTrue(own.cards.all { it.s == "C" || keyOf(it.n) in BASIC || x.free(keyOf(it.n)) > 0 })
        // de dos colores: las dobles entran y el maná queda repartido
        val two = buildDeck(2, x, f, purse = Purse(Budget.Mid, 3000 / rate) { price[it] }); assertTrue(two.cards.any { it.n.startsWith("Doble UB") }); assertTrue(two.cards.any { it.n == "Island" } && two.cards.any { it.n == "Swamp" })
    }

    @Test fun otherFormats() {
        val x = Index(store(300)); val rate = 18.0
        for (id in listOf("Modern", "Legacy", "Otro", "Limitado")) for (pace in Tempo.entries) { val fm = fmtOf(id); val b = if (id == "Limitado") Budget.Own else Budget.Low; val f = fit("", fm, "BR", listOf("t:Zombie")); val p = Purse(b, b.usd(rate)) { price[it] }
            val d = buildSixty("X", pace, x, f, p); val cs = d.deck().cards; assertEquals(fm.size, cs.sumOf { it.q }, "$id $pace"); assertEquals(emptyList(), rulesOf(d.deck(), x, world).issues.map { it.text }, "$id $pace"); assertEquals(id, d.deck().fmt)
            val cost = cs.sumOf { c -> keyOf(c.n).let { k -> maxOf(0, c.q - (x.own[k] ?: 0)) * price[k]!! } } * rate; assertTrue(id == "Limitado" || cost <= 1500.01, "$id $pace $cost"); if (id == "Limitado") assertTrue(cs.all { keyOf(it.n) in BASIC || it.q <= x.free(keyOf(it.n)) })
            if (id == "Modern") { val z = cs.sumOf { c -> if (f.syn(keyOf(c.n)) > .3) c.q else 0 }; println("$pace: $z del tema, $cost, tierras ${cs.sumOf { if (world[keyOf(it.n)]!!.l) it.q else 0 }}"); assertTrue(z >= 8) } }
        // la carta principal va aunque no sea del tema
        val f = fit("", fmtOf("Modern"), "R", listOf("t:Goblin")); val d = buildSixty("X", Tempo.Fast, x, f, Purse(Budget.Free, null) { price[it] }, "lightning bolt"); assertEquals(4, d.cards.first { it.n == "Lightning Bolt" }.q)
        // 60 cartas con comandante
        val br = fit("Krenko, Mob Boss", fmtOf("Otro")).let { Fit(it.ck, it.c, it.prof, emptyList(), it.pop, world, Fmt("Standard Brawl", "", ' ', 60, true, 1, 0, Lead.Walker, 24, "x"), it.themed, it.themes, it.duals) }; assertEquals(60, buildDeck(2, x, br).cards.sumOf { it.q })
    }

    @Test fun ideasLookAtThemes() {
        val x = Index(Store().addCards((0 until 900).filter { it % 4 == 1 && it % 9 < 3 && world[keyOf("Carta $it")]!!.ci in listOf("U", "B") }.map { Card("Carta $it") } + Card("Sol Ring"))); val info = world
        assertEquals("t:Zombie", freeThemes(x, info)[0]); val l = leadIdeas(x, info, listOf("krenko, mob boss", "gisa and geralf", "meren of clan nel toth"), emptyList()); assertEquals("Gisa and Geralf", l[0].n); assertTrue(l[0].good.size > 10 && !l[0].own)
        // si esas cartas venían en su mazo oficial, cuenta mucho menos
        val pre = listOf(PreDeck("Caja", m = listOf("Gisa and Geralf"), c = x.own.keys.map { "1 " + x.nameOf(it) })); assertTrue(leadIdeas(x, info, listOf("gisa and geralf"), pre)[0].score < l[0].score * .5)
        // no propone el comandante de un deck que ya tienes
        val y = Index(x.store.putDeck(Deck("z", "Z", cards = listOf(DeckCard("Gisa and Geralf", 1, "C"))))); assertTrue(leadIdeas(y, info, listOf("gisa and geralf"), emptyList()).isEmpty())
    }

    @Test fun robotPlays() {
        fun deck(lands: Int, other: String = "Goblin Chieftain") = Deck("a", "A", cards = listOf(DeckCard("Krenko, Mob Boss", 1, "C"), DeckCard("Mountain", lands), DeckCard("Lightning Bolt", 20), DeckCard("Skirk Prospector", 15), DeckCard(other, 64 - lands)))
        val th = listOf("t:Goblin"); var good = runGames(deck(37), world, th, 1); val time = measureTime { good = runGames(deck(37), world, th, 1000) }; println("1,000 partidas: $time · $good".take(400)); assertTrue(time.inWholeSeconds < 20)
        assertEquals(1000, good.games); assertEquals(good, runGames(deck(37), world, th, 1000)); val few = runGames(deck(18), world, th, 1000); val many = runGames(deck(60), world, th, 1000)
        assertTrue(few.screw > good.screw + .2 && few.score < good.score - 10, "${few.score} ${good.score}"); assertTrue(many.flood > good.flood + .2 && many.score < good.score, "${many.score}")
        assertTrue(good.cmdTurn!! in 4.0..6.5); assertTrue(good.cards.none { it.n == "Mountain" } && good.cards.all { it.cast <= it.seen }); assertEquals(2, good.log.size); assertEquals(SIM_TURNS, good.log[0].turns.size)
        // sin su color, las cartas se quedan en la mano
        val off = runGames(deck(37, "Divination"), world, th, 500); assertEquals(0, off.cards.first { it.n == "Divination" }.cast); assertTrue(off.color > .3)
        assertEquals(1, runGames(Deck("v", "V", "Modern", cards = listOf(DeckCard("Mountain", 3))), world, emptyList(), 1).games)
    }

    @Test fun adviceHelps() {
        val rate = 18.0; val x = Index(store(200)); val f = fit("Gisa and Geralf"); val base = world.values.filter { !it.l && it.ci in listOf("U", "B") && f.syn(keyOf(it.n)) == 0.0 && it.cmc >= 4 }.take(69).map { DeckCard(it.n) }
        val d = Deck("a", "A", cards = listOf(DeckCard("Gisa and Geralf", 1, "C"), DeckCard("Island", 15), DeckCard("Swamp", 15)) + base); val r = runGames(d, world, f.themes, 400)
        for (b in listOf(Budget.Own, Budget.Low, Budget.High, Budget.Free)) { val p = Purse(b, b.usd(rate)) { price[it] }; val a = advise(d, x, f, r, p, adviceCandidates(d, x, f, p)); assertTrue(a.changes.isNotEmpty(), b.name)
            if (b.mxn != null) assertTrue(a.cost * rate <= b.mxn!! + .01, "$b ${a.cost}"); if (b == Budget.Own) assertTrue(a.changes.all { it.cost == 0.0 && (it.into in BASIC || x.free(it.into) > 0) })
            val n = d.with(a.changes); assertEquals(d.cards.sumOf { it.q }, n.cards.sumOf { it.q }); assertTrue(rulesOf(n, x, world).issues.size <= rulesOf(d, x, world).issues.size); val s = runGames(n, world, f.themes, 400); println("$b: ${r.score} -> ${s.score}, ${a.changes.size} cambios, ${a.cost * rate} MXN"); assertTrue(s.score >= r.score - 1, "$b ${r.score} ${s.score}")
            // los mismos cambios hechos en el deck guardado
            val st = a.changes.fold(x.store.putDeck(d)) { z, c -> z.replaceIn("a", c.out, c.inName, c.q) }; assertEquals(100, st.decks["a"]!!.main().sumOf { it.q }) }
    }

    @Test fun takesFromTheChosenDeck() {
        var s = Store().addCard(Card("Sol Ring", q = 5)); for (n in 1..5) s = s.putDeck(Deck("d$n", "Mazo $n", cards = listOf(DeckCard("Sol Ring")))).build("d$n"); s = s.putDeck(Deck("z", "Nuevo", built = true, cards = listOf(DeckCard("Sol Ring"))))
        val u = Index(s).used["sol ring"]!!; assertEquals(5, u.size); assertEquals("Mazo 1, Mazo 2, Mazo 3 y 2 más", deckNames(u)); assertEquals("Mazo 1", deckNames(u.take(1)))
        val t = s.putCard("z", "sol ring", "d4"); assertEquals(1, t.decks["z"]!!.alloc["sol ring"]); assertNull(t.decks["d4"]!!.alloc["sol ring"]); assertEquals(1, t.decks["d1"]!!.alloc["sol ring"])
    }
}
