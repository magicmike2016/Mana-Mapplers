package com.mazoteca.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.mazoteca.app.data.*
import com.mazoteca.app.ui.Filter
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.serialization.json.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.*

/** Las pantallas nuevas de la 0.13, de punta a punta con servidores de mentira. */
@OptIn(ExperimentalTestApi::class)
class BrainScreensTest {
    private val out = File("build/shots").apply { mkdirs() }
    private fun ComposeUiTest.shot(n: String) { waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    private class C(val n: String, val mc: String, val type: String, val o: String, val ci: String, val usd: Double)
    private val cards = (listOf(
        C("Krenko, Mob Boss", "{2}{R}{R}", "Legendary Creature — Goblin Warrior", "{T}: Create X 1/1 red Goblin creature tokens, where X is the number of Goblins you control.", "R", 5.0),
        C("Muxus, Goblin Grandee", "{4}{R}{R}", "Legendary Creature — Goblin Noble", "When Muxus enters, reveal the top six cards of your library. Put all Goblin creature cards onto the battlefield.", "R", 3.0),
        C("Gisa, Glorious Resurrector", "{2}{B}{B}", "Legendary Creature — Human Wizard", "If a creature an opponent controls would die, exile it instead. Whenever a Zombie you control dies, draw a card.", "B", 2.0),
        C("Sol Ring", "{1}", "Artifact", "{T}: Add {C}{C}.", "", 1.5), C("Arcane Signet", "{2}", "Artifact", "{T}: Add one mana of any color in your commander's color identity.", "", 1.0), C("Lightning Bolt", "{R}", "Instant", "Lightning Bolt deals 3 damage to any target.", "R", 1.2),
        C("Fury Storm Azorius", "{W}{U}", "Instant", "Counter target spell.", "WU", 1.0), C("Ancient Copper Dragon", "{4}{R}{R}", "Creature — Elder Dragon", "Flying", "R", 70.0), C("Cavern of Gold", "", "Land", "{T}: Add one mana of any color.", "", 65.0),
        C("Mountain", "", "Basic Land — Mountain", "({T}: Add {R}.)", "R", .1), C("Swamp", "", "Basic Land — Swamp", "({T}: Add {B}.)", "B", .1))
        + (1..60).map { C("Goblin $it", "{${it % 4}}{R}", "Creature — Goblin", if (it % 3 == 0) "Other Goblins you control get +1/+1." else "Haste", "R", .5 + it % 5) } + (1..14).map { C("Zombie $it", "{${it % 4}}{B}", "Creature — Zombie", "Other Zombies you control get +1/+1.", "B", .5) }
        + (1..14).map { C("Draw $it", "{2}{R}", "Sorcery", "Draw two cards.", "R", .4) } + (1..14).map { C("Burn $it", "{1}{R}", "Instant", "Destroy target creature.", "R", .4) } + (1..14).map { C("Rock $it", "{2}", "Artifact", "{T}: Add {C}.", "", .4) } + (1..25).map { C("Plain $it", "{${2 + it % 5}}{R}", "Creature — Ogre", "Trample", "R", .3) }).associateBy { keyOf(it.n) }
    private fun j(c: C) = buildJsonObject { put("name", c.n); put("set", "tst"); put("set_name", "Prueba"); put("collector_number", "${1 + cards.keys.indexOf(keyOf(c.n))}"); put("cmc", Cost(c.mc).total); put("type_line", c.type); put("mana_cost", c.mc); put("oracle_text", c.o); putJsonArray("color_identity") { c.ci.forEach { add("$it") } }; putJsonArray("colors") { c.mc.filter { it in "WUBRG" }.toSet().forEach { add("$it") } }; putJsonObject("prices") { put("usd", "${c.usd}") }; putJsonObject("legalities") { for (f in listOf("commander", "modern", "legacy", "vintage")) put(f, "legal"); put("pauper", "not_legal") } }
    private val asked = java.util.Collections.synchronizedList(ArrayList<String>())
    private fun mock(s: Store) {
        DesktopDir.dir = File(System.getProperty("java.io.tmpdir"), "mazo-brain-" + System.nanoTime()).apply { mkdirs() }; Files.write("cuenta.json", "{\"kind\":\"local\"}"); Files.write("mazoteca.json", json.encodeToString(Store.serializer(), s)); Files.write("fx.txt", "18.0"); Files.write("fx-t.txt", "${nowMs()}"); Filter.last = Filter()
        val h = headersOf(HttpHeaders.ContentType, "application/json"); fun list(l: Collection<C>) = buildJsonObject { put("data", JsonArray(l.map(::j))) }.toString()
        DesktopHttp.client = HttpClient(MockEngine { r -> val u = r.url.toString().decodeURLQueryComponent(plusIsSpace = true); val b = (r.body as? io.ktor.http.content.TextContent)?.text ?: ""; asked += u
            when {
                "/cards/collection" in u -> { val ids = json.parseToJsonElement(b).jsonObject["identifiers"]!!.jsonArray.map { it.jsonObject }; val got = ids.mapNotNull { i -> i["name"]?.jsonPrimitive?.content?.let { cards[keyOf(it)] } ?: i["collector_number"]?.jsonPrimitive?.content?.toIntOrNull()?.let { n -> cards.values.elementAtOrNull(n - 1) } }
                    respond(buildJsonObject { put("data", JsonArray(got.map(::j))); putJsonArray("not_found") { ids.filter { i -> i["name"]?.jsonPrimitive?.content?.let { keyOf(it) !in cards } == true }.forEach { add(it) } } }.toString(), headers = h) }
                "is:commander" in u -> respond(list(cards.values.filter { "Legendary" in it.type && (if ("t:goblin" in u) "Goblin" in it.o else if ("t:zombie" in u) "Zombie" in it.o else false) }), headers = h)
                "id<=" in u -> { val ci = u.substringAfter("id<=").substringBefore(" ").uppercase(); val max = Regex("usd<=([\\d.]+)").find(u)?.groupValues?.get(1)?.toDouble() ?: 999.0; respond(list(cards.values.filter { c -> c.ci.all { it in ci } && "Basic" !in c.type && c.usd <= max && ("t:goblin" !in u || "Goblin" in c.type + c.o) }), headers = h) }
                "/cards/named" in u -> cards[keyOf(u.substringAfter("exact=").trim())]?.let { respond(j(it).toString(), headers = h) } ?: respond("{}", HttpStatusCode.NotFound, h)
                "commander_profile" in u -> respond("""{"decks":0,"cards":[]}""", headers = h); "commander_list" in u || "top_commanders" in u || "commander-decks" in u -> respond("[]", headers = h); "/cards/autocomplete" in u -> respond("""{"data":[]}""", headers = h)
                else -> respond("{}", HttpStatusCode.NotFound, h) } })
    }
    private fun seed(): Store { var s = Store().addCards((1..25).map { Card("Goblin $it", "TST", "Prueba", "${1 + cards.keys.indexOf("goblin $it")}") } + (1..12).map { Card("Zombie $it") } + listOf(Card("Sol Ring", q = 6), Card("Lightning Bolt"), Card("Fury Storm Azorius"), Card("Ancient Copper Dragon"), Card("Mountain", q = 60), Card("Cavern of Gold")))
        for (n in 1..5) s = s.putDeck(Deck("d$n", "Mazo $n", col = n, cards = listOf(DeckCard("Sol Ring")))).build("d$n")
        return s.putDeck(Deck("k", "Goblins", cards = listOf(DeckCard("Krenko, Mob Boss", 1, "C"), DeckCard("Mountain", 30), DeckCard("Sol Ring", 2)) + (1..25).map { DeckCard("Plain $it") } + (1..14).map { DeckCard("Burn $it") } + (26..53).map { DeckCard("Goblin $it") } )).build("k") }
    private fun ComposeUiTest.start() = setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
    private fun ComposeUiTest.has(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.wait(t: String) = try { waitUntil(timeoutMillis = 30_000) { has(t) } } catch (e: Throwable) { shot("zz-falla"); throw AssertionError("no apareció: $t") }
    private fun ComposeUiTest.tab(n: String) { onNode(hasText(n) and isSelectable()).performClick(); waitForIdle() }
    private fun ComposeUiTest.tap(t: String) { onAllNodesWithText(t).onFirst().let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun ComposeUiTest.back() { onNodeWithContentDescription("Regresar").performClick(); waitForIdle() }
    private fun saved(): Store { Thread.sleep(700); return json.decodeFromString(Store.serializer(), Files.read("mazoteca.json")!!) }
    @AfterTest fun clean() { DesktopHttp.client = null; Filter.last = Filter() }

    @Test fun manyDecks() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tab("Decks"); onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Goblins")); tap("Goblins"); val l = onNode(hasScrollToNodeAction()); l.performScrollToNode(hasText("Mazo 3 y 2 más", substring = true)); shot("u1-tres"); assertFalse(has("Mazo 4"))
        onNodeWithContentDescription("Traer Sol Ring").performClick(); wait("¿De qué deck la sacas?"); wait("Mazo 5"); shot("u2-cual"); tap("Mazo 4"); val s = saved(); assertNull(s.decks["d4"]!!.alloc["sol ring"]); assertEquals(1, s.decks["d1"]!!.alloc["sol ring"]); assertEquals(2, s.decks["k"]!!.alloc["sol ring"])
        mainClock.advanceTimeBy(9000); waitForIdle(); l.performScrollToNode(hasText("Sol Ring")); tap("Sol Ring"); wait("Está en 6 decks"); onNodeWithText("La pide, pero le falta").performScrollTo(); shot("u3-todos"); for (n in 1..5) assertTrue(has("Mazo $n"))
    }

    @Test fun filters() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tab("Colección"); tap("Filtros"); wait("Goblin 25"); shot("v1-filtros"); tap("Goblin 25"); tap("Ver 25 cartas"); wait("Quitar filtros"); assertFalse(has("Zombie 1")); shot("v2-trasgos")
        tap("Quitar filtros"); tap("Filtros"); onNodeWithContentDescription("blanco").performClick(); onNodeWithContentDescription("azul").performClick(); waitForIdle(); wait("Azorius"); shot("v3-azorius"); tap("Ver 1 carta"); wait("Filtros · 1")
        tap("Quitar filtros"); tap("Filtros"); onNode(hasSetTextAction() and hasText("Zombie, dinosaurio, equipo…")).performTextInput("zombi"); waitForIdle(); tap("Zombie 12"); tap("Ver 12 cartas"); tap("Quitar filtros")
        tap("Más caras primero"); waitUntil(timeoutMillis = 20_000) { has("$1,260 MXN") }; shot("v4-caras"); val ys = listOf("$1,260 MXN", "$1,170 MXN").map { onAllNodesWithText(it).onFirst().fetchSemanticsNode().positionInRoot }; assertTrue(ys[0].y < ys[1].y || ys[0].x < ys[1].x)
    }

    @Test fun ideas() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tap("Ideas"); wait("Muxus, Goblin Grandee"); shot("w1-ideas"); assertTrue(has("Gisa, Glorious Resurrector")); assertFalse(has("Krenko, Mob Boss")); assertTrue(has("Goblin")); tap("Muxus, Goblin Grandee"); wait("Presupuesto para lo que te falte"); onNode(hasSetTextAction()).assertTextContains("Muxus, Goblin Grandee")
    }

    @Test fun cheapDeck() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tap("Arma tu mazo"); onNode(hasSetTextAction()).performTextInput("Krenko, Mob Boss"); waitForIdle(); onNodeWithText("Barato").performScrollTo(); shot("x1-presupuesto"); tap("Armar deck"); wait("Pasar a mis decks"); shot("x2-barato"); assertTrue(has("Presupuesto: barato")); assertTrue(has("Tema: Goblin")); assertTrue(asked.any { "usd<=" in it })
        tap("Pasar a mis decks"); val d = saved().decks.values.first { it.name == "Krenko B2" }; assertEquals(100, d.cards.sumOf { it.q }); assertTrue(d.cards.count { it.n.startsWith("Goblin") } >= 25, "${d.cards}"); assertEquals("Commander", d.fmt)
    }

    @Test fun modernDeck() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tap("Arma tu mazo"); tap("Modern"); wait("Ritmo"); shot("x3-modern"); onNodeWithContentDescription("rojo").performClick(); tap("Agresivo"); tap("Armar deck"); wait("Pasar a mis decks"); shot("x4-modern"); tap("Pasar a mis decks"); val d = saved().decks.values.first { it.fmt == "Modern" }; assertEquals(60, d.cards.sumOf { it.q }); assertTrue(d.cards.all { it.n == "Mountain" || it.q <= 4 })
        wait("Cartas"); tap("Información"); wait("✓ Cumple las reglas de Modern"); shot("x5-reglas"); tap("Análisis"); wait("Curva de maná"); assertFalse(has("Bracket estimado")); back(); tab("Decks"); tap("+ Deck"); tap("Pauper"); wait("solo comunes"); shot("x6-formatos")
    }

    @Test fun autoSim() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tab("Más"); tap("Simulador de partida"); tap("Automática"); tap("Goblins"); wait("¿Cuántas partidas?"); shot("y1-cuantas"); tap("1"); tap("Simular"); wait("Partida 1"); shot("y2-una"); assertFalse(has("Qué tan bien fluye"))
        tap("1,000"); tap("Simular de nuevo"); wait("Qué tan bien fluye"); shot("y3-mil"); wait("Cambios recomendados"); try { waitUntil(timeoutMillis = 60_000) { has("en total.") || has("sin gastar nada") } } catch (e: Throwable) { shot("zz-falla"); throw e }; waitUntil(timeoutMillis = 30_000) { has("Lo simulé") || has("Ojo: con esos cambios") }
        onNodeWithText("Cambios recomendados").performScrollTo(); shot("y4-cambios"); onAllNodesWithText("Hacer el cambio").onFirst().performScrollTo(); shot("y5-cambio"); val a = saved().decks["k"]!!.cards; onAllNodesWithText("Hacer el cambio").onFirst().performClick(); waitForIdle(); wait("✓ Hecho"); val b = saved().decks["k"]!!; assertNotEquals(a, b.cards); assertEquals(100, b.main().sumOf { it.q })
        onNodeWithText("Solo lo que tengo").performScrollTo().performClick(); waitUntil(timeoutMillis = 60_000) { has("sin gastar nada") || has("no encontré cambios") }; shot("y6-gratis")
    }
}
