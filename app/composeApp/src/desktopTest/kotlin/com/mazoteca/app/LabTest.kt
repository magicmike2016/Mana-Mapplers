package com.mazoteca.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.mazoteca.app.data.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.serialization.json.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.*

/** Recorre todo lo que vino de la web con servidores de mentira. */
@OptIn(ExperimentalTestApi::class)
class LabTest {
    private val out = File("build/shots").apply { mkdirs() }
    private fun ComposeUiTest.shot(n: String) { waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    private val types = mapOf("Krenko, Mob Boss" to "Legendary Creature — Goblin", "Goblin Chieftain" to "Creature — Goblin", "Lightning Bolt" to "Instant", "Mountain" to "Basic Land — Mountain", "Counterspell" to "Instant", "Skirk Prospector" to "Creature — Goblin", "Impact Tremors" to "Enchantment")
    private fun card(n: String, i: Int = 1) = buildJsonObject { put("name", n); put("set", "tst"); put("set_name", "Colección de prueba"); put("collector_number", "$i"); put("cmc", 2); put("type_line", types[n] ?: "Artifact"); put("mana_cost", if (n == "Mountain") "" else "{1}{R}"); put("oracle_text", if (n == "Mountain") "({T}: Add {R}.)" else if (n == "Lightning Bolt") "Deals 3 damage to any target." else "Add {R}."); putJsonArray("color_identity") { if (n == "Counterspell") add("U") else if (n !in listOf("Sol Ring", "Skullclamp")) add("R") }; putJsonObject("prices") { put("usd", "1.50") }; putJsonObject("legalities") { put("commander", "legal") } }
    private var offline = false; private var combos = 0; private var pools = 0
    private fun mock(s: Store) {
        DesktopDir.dir = File(System.getProperty("java.io.tmpdir"), "mazo-lab-" + System.nanoTime()).apply { mkdirs() }; Files.write("cuenta.json", "{\"kind\":\"local\"}"); Files.write("mazoteca.json", json.encodeToString(Store.serializer(), s))
        val h = headersOf(HttpHeaders.ContentType, "application/json")
        DesktopHttp.client = HttpClient(MockEngine { r ->
            val u = r.url.toString().decodeURLPart(); val b = (r.body as? io.ktor.http.content.TextContent)?.text ?: (r.body as? io.ktor.http.content.OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString() ?: ""
            if (offline) throw java.io.IOException("sin red")
            fun ok(t: String) = respond(t, headers = h)
            when {
                "/cards/collection" in u -> { val ids = json.parseToJsonElement(b).jsonObject["identifiers"]!!.jsonArray.map { it.jsonObject }; val known = ids.mapNotNull { it["name"]?.jsonPrimitive?.content }.filter { it != "Cartainventada" && !it.startsWith("Este texto") }
                    ok(buildJsonObject { put("data", JsonArray(known.map { card(it) } + ids.filter { "set" in it }.map { card("Sol Ring") })) }.toString()) }
                "e:c21" in u || "e:tst" in u -> ok(buildJsonObject { put("data", JsonArray(listOf("Sol Ring", "Opt", "Lightning Bolt", "Skullclamp").mapIndexed { i, n -> card(n, 260 + i) })) }.toString())
                u.endsWith("/sets") -> ok("""{"data":[{"code":"msh","name":"Marvel Super Heroes","released_at":"2026-06-01","set_type":"expansion"},{"code":"msc","name":"Marvel Commander","parent_set_code":"msh","released_at":"2026-06-01","set_type":"commander"},{"code":"tmsh","name":"Fichas","parent_set_code":"msh","set_type":"token"},{"code":"c21","name":"Commander 2021","released_at":"2021-04-01","set_type":"commander"}]}""")
                "unique=prints" in u && "Krenko" in u -> ok(buildJsonObject { put("data", JsonArray(listOf("msc", "c21").map { c -> JsonObject(card("Krenko, Mob Boss") + ("set" to JsonPrimitive(c))) })) }.toString())
                "e:msh or e:msc" in u -> { pools++; assertFalse("tmsh" in u); assertTrue("id<=r" in u, u); ok(buildJsonObject { put("data", JsonArray(listOf("Skirk Prospector", "Goblin Chieftain").map { card(it) })) }.toString()) }
                "id<=" in u -> ok(buildJsonObject { put("data", JsonArray(listOf("Skirk Prospector", "Impact Tremors", "Lightning Bolt").map { card(it) })) }.toString())
                "/cards/named" in u && "Cartainventada" in u -> respond("{}", HttpStatusCode.NotFound, h)
                "/cards/named" in u -> ok(card(u.substringAfter("=").replace("+", " ")).toString())
                "/cards/autocomplete" in u -> ok("""{"data":["Lightning Bolt"]}""")
                "commander_profile" in u -> ok("""{"decks":12,"cards":[{"k":"lightning bolt","n":"Lightning Bolt","p":0.9},{"k":"skirk prospector","n":"Skirk Prospector","p":0.7},{"k":"impact tremors","n":"Impact Tremors","p":0.4}]}""")
                "commander_list" in u -> ok("""[{"name":"Krenko, Mob Boss","decks":12}]""")
                "top_commanders" in u -> ok("""[{"commander":"Krenko, Mob Boss","decks":12,"decks_total":20,"win_rate":28.5,"free_avg":3.2,"cards_avg":80.1,"has_commander":true,"best_deck":"abc","best_free":4}]""")
                "data_status" in u -> ok("""{"decks":500,"from":"2026-10-01","to":"2026-12-20"}""")
                "get_deck" in u -> ok("""{"id":"abc","commander":"Krenko, Mob Boss","event":"Torneo","date":"2026-12-01","url":"https://topdeck.gg/x","wins":3,"losses":1,"draws":0,"cards":[{"n":"Krenko, Mob Boss","q":1,"s":"C"},{"n":"Sol Ring","q":1,"s":""},{"n":"Mountain","q":98,"s":""}]}""")
                "commander-decks.json" in u -> ok("""[{"n":"Goblins de caja","s":"Prueba","d":"2024-01-01","u":"https://magic.wizards.com/x","m":["Krenko, Mob Boss"],"c":["1 Sol Ring","1 Goblin Chieftain","97 Mountain"]}]""")
                "estimate-bracket" in u -> { combos++; assertTrue("Krenko, Mob Boss" in b); ok("""{"bracketTag":"C","combos":[{"definitelyTwoCard":true,"relevant":true,"combo":{"id":"1-2","uses":[{"card":{"name":"Skullclamp"}},{"card":{"name":"Sol Ring"}}],"produces":[{"feature":{"name":"Infinite mana"}}]}}]}""") }
                "frankfurter" in u -> ok("""{"rates":{"MXN":18.5}}""")
                else -> respond("{}", HttpStatusCode.NotFound, h)
            }
        })
    }
    private fun seed(): Store { var s = Store()
        listOf(Card("Sol Ring", "C21", "Commander 2021", "260", q = 2), Card("Krenko, Mob Boss", "DDN", "Duel Decks", "1"), Card("Skullclamp", "C21", "Commander 2021", "263"), Card("Goblin Chieftain", "M12", "Magic 2012", "10"), Card("Lightning Bolt", "M10", "Magic 2010", "146"), Card("Counterspell", q = 1), Card("Cartainventada"), Card("Mountain", q = 40)).forEach { s = s.addCard(it) }
        s = s.putDeck(Deck("k", "Goblins", cards = listOf(DeckCard("Krenko, Mob Boss", 1, "C"), DeckCard("Sol Ring"), DeckCard("Skullclamp"), DeckCard("Counterspell"), DeckCard("Mountain", 30)))).build("k")
        return s.putDeck(Deck("o", "Otro", col = 2, cards = listOf(DeckCard("Skullclamp"), DeckCard("Opt")))) }
    private fun ComposeUiTest.start() = setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
    private fun ComposeUiTest.has(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.wait(t: String) = try { waitUntil(timeoutMillis = 20_000) { has(t) } } catch (e: Throwable) { shot("zz-falla"); throw AssertionError("no apareció: $t") }
    private fun ComposeUiTest.tab(n: String) = onNode(hasText(n) and isSelectable()).performClick()
    private fun ComposeUiTest.tap(t: String) = onAllNodesWithText(t).onFirst().let { n -> runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    private fun ComposeUiTest.back() { onNodeWithContentDescription("Regresar").performClick(); waitForIdle() }
    private fun saved(): Store { Thread.sleep(700); return json.decodeFromString(Store.serializer(), Files.read("mazoteca.json")!!) }
    @AfterTest fun clean() { DesktopHttp.client = null; DesktopPick.text = null }

    @Test fun deckTools() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tab("Decks"); wait("⚠ Revisa reglas"); shot("e0-decks"); tap("Goblins")
        wait("de reglas · Ver"); shot("e1-deck"); tap("Información"); wait("⚠ No cumple las reglas"); wait("Fuera de la identidad"); shot("e2-reglas")
        // análisis: bracket, combos, cambios
        tap("Análisis"); wait("Dos cartas"); wait("Hacer el cambio"); shot("e3-analisis"); assertTrue(has("4 · High-Power"))
        tap("Hacer el cambio"); val s = saved().decks["k"]!!; assertTrue(s.cards.any { it.n == "Lightning Bolt" && it.s == "" } && s.cards.any { it.s == "S" }, "${s.cards}")
        onNodeWithText("Curva de maná").performScrollTo(); shot("e4-curva"); val c0 = combos; onAllNodesWithText("Skullclamp").onFirst().let { it.performScrollTo(); it.performClick() }; wait("Comandantes que la usan"); back(); wait("Curva de maná"); assertEquals(c0, combos)
        tap("Información"); tap("Ideas para completar"); wait("Para conseguir"); shot("e5-ideas"); mainClock.advanceTimeBy(9000); waitForIdle(); onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Agregar Impact Tremors")); onNodeWithContentDescription("Agregar Impact Tremors").performClick(); waitForIdle(); assertTrue(saved().decks["k"]!!.cards.any { it.n == "Impact Tremors" }); back(); mainClock.advanceTimeBy(9000); waitForIdle()
        // seleccionar varias y mandarlas a otro deck
        tap("Cartas"); tap("Seleccionar"); onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Seleccionar Mountain")); onNodeWithContentDescription("Seleccionar Mountain").performClick(); shot("e6-seleccion")
        tap("A otro deck"); shot("e7-destino"); tap("Al deck"); assertEquals(30, saved().decks["o"]!!.cards.first { it.n == "Mountain" }.q)
        // comandante
        onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Terminar")); tap("Terminar"); onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Cambiar")); tap("Cambiar"); shot("e8-comandante"); tap("Krenko, Mob Boss"); assertTrue(saved().decks["k"]!!.cards.none { it.s == "C" })
    }

    @Test fun deckView() = runDesktopComposeUiTest(780, 1688) {
        val junk = "Este texto no es una carta y se coló al pegar la lista"
        mock(seed().let { s -> s.copy(decks = s.decks + ("k" to s.decks["k"]!!.let { it.copy(cards = it.cards + DeckCard(junk, 2024)) })) }); start(); tab("Decks"); tap("Goblins"); wait("En el deck"); wait("de reglas · Ver"); shot("l1-deck")
        val list = onNode(hasScrollToNodeAction())
        assertTrue(onAllNodesWithContentDescription("Costo: 1, rojo").fetchSemanticsNodes().isNotEmpty())
        // de un toque se va el renglón completo, no de uno en uno
        list.performScrollToNode(hasText("No reconocidas")); list.performScrollToNode(hasText(junk)); shot("l2-raro"); tap("Quitar"); assertTrue(saved().decks["k"]!!.cards.none { it.n == junk }); assertFalse(has("No reconocidas"))
        mainClock.advanceTimeBy(9000); waitForIdle()
        list.performScrollToNode(hasContentDescription("Una más de Sol Ring")); onNodeWithContentDescription("Una más de Sol Ring").performClick(); waitForIdle(); assertEquals(2, saved().decks["k"]!!.cards.first { it.n == "Sol Ring" }.q)
        repeat(2) { onNodeWithContentDescription("Quitar Sol Ring").performClick(); waitForIdle() }; assertTrue(saved().decks["k"]!!.cards.none { it.n == "Sol Ring" }); mainClock.advanceTimeBy(9000); waitForIdle()
        list.performScrollToNode(hasText("Por tipo")); tap("Por tipo"); tap("Por precio"); assertFalse(has("Instantáneos")); shot("l3-precio")
        // mantener presionada una carta empieza la selección
        list.performScrollToNode(hasContentDescription("Una más de Counterspell")); onNodeWithText("Counterspell").performTouchInput { longClick() }; waitForIdle(); wait("1 seleccionada"); tap("A posibles"); assertEquals("S", saved().decks["k"]!!.cards.first { it.n == "Counterspell" }.s)
    }

    @Test fun keyboardCloses() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tab("Decks"); tap("Goblins"); tap("Añade cartas"); val f = onNode(hasSetTextAction())
        f.performClick(); f.performTextInput("i"); f.assertIsFocused(); onNodeWithContentDescription("Agregar Lightning Bolt").performClick(); waitForIdle(); f.assertIsNotFocused()
        f.performClick(); f.assertIsFocused(); onNode(hasScrollToNodeAction()).performTouchInput { swipeUp(durationMillis = 200) }; waitForIdle(); f.assertIsNotFocused()
        f.performClick(); f.assertIsFocused(); onNodeWithText("Van a:").performClick(); waitForIdle(); f.assertIsNotFocused()
        f.performClick(); f.performImeAction(); waitForIdle(); f.assertIsNotFocused()
        // tocar el propio campo no lo cierra
        f.performClick(); waitForIdle(); f.assertIsFocused()
    }

    @Test fun sameCollection() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tap("Arma tu mazo"); wait("Bracket"); onNode(hasSetTextAction()).performTextInput("Krenko, Mob Boss"); tap("Solo cartas de su misma colección"); wait("¿De cuál colección?"); onNodeWithText("Commander 2021").assertExists(); tap("Marvel Super Heroes"); shot("m1-coleccion")
        onAllNodesWithText("Armar deck").onFirst().let { it.performScrollTo(); it.performClick() }; wait("Solo lleva cartas que salieron en Marvel Super Heroes"); shot("m2-propuesta"); assertEquals(1, pools); tap("Pasar a mis decks"); waitForIdle()
        val d = saved().decks.values.first { it.name == "Krenko B2" }; assertEquals(100, d.cards.sumOf { it.q }); assertEquals(setOf("Krenko, Mob Boss", "Goblin Chieftain", "Skirk Prospector", "Mountain"), d.cards.map { it.n }.toSet())
    }

    @Test fun foldSets() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tab("Colección"); tap("Por colección"); wait("Ocultar todas"); shot("p1-colecciones"); assertTrue(has("C21 #260"))
        onNodeWithContentDescription("Ocultar Commander 2021").performClick(); waitForIdle(); assertFalse(has("C21 #260")); assertTrue(has("Commander 2021")); assertEquals("C21", Files.read("plegadas.txt"))
        tap("Ocultar todas"); shot("p2-plegadas"); assertFalse(has("M10 #146")); assertTrue(has("Magic 2010")); onNode(hasSetTextAction()).performTextInput("bolt"); waitForIdle(); assertTrue(has("M10 #146")); onNode(hasSetTextAction()).performTextClearance(); waitForIdle(); tap("Mostrar todas"); assertTrue(has("C21 #260"))
    }

    @Test fun alreadyHave() = runDesktopComposeUiTest(780, 1688) {
        val junk = "Este texto no es una carta"
        mock(seed().let { s -> s.copy(decks = s.decks + ("k" to s.decks["k"]!!.let { it.copy(cards = it.cards + listOf(DeckCard("Opt", 3), DeckCard("Arcane Signet"), DeckCard("Impact Tremors"), DeckCard("Goblin Bombardment", 1, "S"), DeckCard(junk))) })) }); start(); tab("Decks"); tap("Goblins"); wait("de reglas · Ver"); wait("5 cartas no están en tu colección · Ya las tengo"); shot("n1-faltan")
        val list = onNode(hasScrollToNodeAction())
        fun chip(n: String) { val m = hasContentDescription("Ya tengo $n, agregar a mi colección"); list.performScrollToNode(m); onNode(m).performClick(); waitForIdle(); mainClock.advanceTimeBy(9000); waitForIdle() }
        chip("Opt"); saved().let { assertEquals(3, it.cards.values.first { c -> c.n == "Opt" }.q); assertEquals(3, it.decks["k"]!!.alloc["opt"]) }
        chip("Goblin Bombardment"); saved().let { assertEquals(1, it.cards.values.first { c -> c.n == "Goblin Bombardment" }.q); assertNull(it.decks["k"]!!.alloc["goblin bombardment"]) }
        list.performScrollToNode(hasText("Ya las tengo", substring = true)); onNodeWithText("2 cartas no están", substring = true).performClick(); wait("¿Cuáles ya tienes?"); shot("n2-cuales"); onNodeWithText("1 Impact Tremors").performClick(); tap("Agregar a mi colección")
        saved().let { assertEquals(1, it.decks["k"]!!.alloc["arcane signet"]); assertTrue(it.cards.values.none { c -> c.n == "Impact Tremors" || c.n == junk }) }; wait("1 carta no está")
        tap("Información"); tap("Desarmar"); mainClock.advanceTimeBy(9000); onAllNodes(hasText("Armar con", substring = true)).onFirst().performClick(); wait("Ya las tengo"); tap("Ya las tengo"); tap("Armar con lo que hay")
        saved().let { assertEquals(1, it.decks["k"]!!.alloc["impact tremors"]); assertTrue(it.cards.values.none { c -> c.n == junk }) }
    }

    @Test fun buildAndTake() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tap("Arma tu mazo"); wait("Bracket"); shot("f1-armar")
        onNode(hasSetTextAction()).performTextInput("Krenko, Mob Boss"); tap("3. Clash"); onAllNodesWithText("Armar deck").onFirst().let { it.performScrollTo(); it.performClick() }
        wait("Pasar a mis decks"); shot("f2-propuesta"); assertTrue(has("Bracket 3")); tap("Pasar y armar"); wait("Armar con lo que hay"); shot("f3-tomar")
        tap("Todas"); tap("Armar con lo que hay"); val s = saved(); val n = s.decks.values.first { it.name == "Krenko B3" }; assertTrue(n.built && n.alloc["krenko, mob boss"] == 1); assertNull(s.decks["k"]!!.alloc["krenko, mob boss"])
    }

    @Test fun ideasAndTournament() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tap("Ideas"); wait("Comandantes para tus cartas libres"); tap("Torneos"); wait("Tienes libre al comandante"); shot("g1-ideas"); tap("Krenko, Mob Boss"); wait("3 ganadas"); shot("g2-torneo"); back()
        tap("Mazos oficiales"); wait("Goblins de caja"); tap("Goblins de caja"); wait("Pasar a mis decks"); back(); tap("Torneos")
        onAllNodes(hasSetTextAction()).onFirst().performTextInput("Sol Ring"); onNodeWithContentDescription("Buscar comandantes").performClick(); wait("La usa en 12 de 20"); shot("g3-carta")
    }

    @Test fun collectionTools() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tab("Colección"); waitForIdle(); tap("Por colección"); shot("h1-por-coleccion"); onNode(hasScrollToNodeAction() and hasAnyDescendant(hasText("Commander 2021"))).performScrollToNode(hasText("Commander 2021")); onAllNodesWithText("Ver álbum").onFirst().performClick(); wait("Tienes 2 de 4"); shot("h2-album")
        tap("Me faltan"); waitForIdle(); shot("h3-faltan"); back()
        onNodeWithText("Seleccionar").performScrollTo().performClick(); tap("Todas"); waitForIdle(); shot("h4-seleccion")
        onAllNodesWithText("Todas").onLast().performClick(); waitForIdle(); tap("A un deck"); onAllNodesWithText("Al deck").onLast().performClick(); waitForIdle(); assertTrue(saved().decks.values.any { it.cards.size >= 8 })
    }

    @Test fun importsAndShare() = runDesktopComposeUiTest(780, 1688) {
        mock(Store()); DesktopPick.text = "Name,Quantity,Set code,Binder Name,Binder Type\n\"Krenko, Mob Boss\",1,DDN,Caja,binder\nSol Ring,1,C21,Goblins,deck\n"; start(); tab("Más"); tap("Importar y respaldo"); tap("Elegir archivo CSV"); wait("2 cartas en el archivo"); shot("i1-csv"); tap("Importar"); waitForIdle(); val s = saved(); mainClock.advanceTimeBy(9000); waitForIdle(); assertEquals(2, s.cards.size); assertTrue(s.decks.values.single().built)
        val link = shareLink(Deck("z", "Compartido", cards = listOf(DeckCard("Krenko, Mob Boss", 1, "C"), DeckCard("Opt", 2))))
        tap("Importar y respaldo"); onNode(hasSetTextAction()).performTextInput("Mira $link"); tap("Agregar a mi colección"); wait("Deck compartido contigo"); shot("i2-compartido"); tap("Pasar a mis decks"); assertTrue(saved().decks.values.any { it.name == "Compartido" })
    }

    @Test fun offlineSaysSo() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); offline = true; start(); tap("Ideas"); tap("Torneos"); wait("No se pudo consultar el top"); back(); tab("Decks"); tap("Goblins"); wait("de reglas · Ver"); tap("Análisis"); waitUntil(timeoutMillis = 40_000) { has("No se pudo conectar con Scryfall") }; offline = false; tap("Reintentar"); wait("Bracket estimado")
    }

    @Test fun wrongName() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); tab("Colección"); onNode(hasSetTextAction()).performTextInput("cartainv"); waitForIdle(); onNodeWithText("Libre").performClick(); wait("No encontré esta carta"); tap("Corregir nombre"); onNode(hasSetTextAction()).performTextReplacement("lightn"); wait("Lightning Bolt"); waitUntil(timeoutMillis = 9000) { onAllNodesWithText("Lightning Bolt").fetchSemanticsNodes().isNotEmpty() }; tap("Lightning Bolt"); waitUntil(timeoutMillis = 9000) { !has("Corregir nombre") }; val s = saved(); assertTrue(s.cards.values.none { it.n == "Cartainventada" }); assertEquals(2, s.cards.values.filter { it.n == "Lightning Bolt" }.sumOf { it.q })
    }

    @Test fun simulator() = runDesktopComposeUiTest(780, 1688) {
        val d = Deck("m", "Goblins", cards = listOf(DeckCard("Krenko, Mob Boss", 1, "C"), DeckCard("Mountain", 60), DeckCard("Goblin Chieftain", 39))); mock(Store().putDeck(d)); start()
        tab("Más"); tap("Simulador de partida"); tap("Goblins"); wait("Tu mano inicial"); shot("j1-mano"); repeat(3) { tap("Mulligan") }; wait("Mulligan 3 de 3"); onNodeWithText("Mulligan").assertDoesNotExist(); shot("j2-mulligan")
        tap("Quedarme"); wait("Elige 2 cartas para el fondo"); val h = onAllNodes(hasClickAction() and (hasContentDescription("Mountain") or hasContentDescription("Goblin Chieftain") or hasText("Mountain") or hasText("Goblin Chieftain"))); h[0].performClick(); h[1].performClick(); tap("Mandar al fondo (2 de 2)"); wait("Turno 1 de 8"); assertTrue(has("Mano · 6"))
        // atrás pregunta antes de perder la partida
        DesktopBack.press(); waitForIdle(); wait("Simulación en curso"); tap("Seguir jugando")
        for (t in 1..8) { wait("Turno $t de 8")
            if (has("Puedes jugar una tierra")) { onAllNodes(hasClickAction() and hasAnyAncestor(hasScrollAction()) and (hasContentDescription("Mountain") or hasText("Mountain"))).onLast().let { it.performScrollTo(); it.performClick() }; waitForIdle(); if (has("Jugar tierra")) tap("Jugar tierra") }
            if (t == 3) { onAllNodes(hasClickAction() and (hasContentDescription("Krenko, Mob Boss") or hasText("Krenko, Mob Boss"))).onFirst().let { it.performScrollTo(); it.performClick() }; waitForIdle(); shot("j3-carta"); if (has("Lanzar por 2")) tap("Lanzar por 2") else tap("Lanzar sin pagar"); shot("j4-mesa") }
            tap(if (t == 8) "Terminar y ver resumen" else "Siguiente turno")
            if (has("al final del turno te quedas") || has("Al final del turno te quedas")) { tap("No tengo límite") } }
        wait("Así te fue en 8 turnos"); assertTrue(has("Tu comandante salió en el turno 3")); shot("j6-resumen"); tap("Otra partida"); wait("Tu mano inicial")
    }

    @Test fun backButton() = runDesktopComposeUiTest(780, 1688) {
        mock(seed()); start(); waitForIdle(); assertTrue(DesktopBack.all.isEmpty(), "en Inicio, atrás sí sale")
        tab("Vidas"); waitForIdle(); tap("Empezar"); DesktopBack.press(); wait("Salir al menú principal"); shot("k1-menu"); tap("Seguir jugando"); assertFalse(has("Salir al menú principal"))
        DesktopBack.press(); wait("Reiniciar vidas"); tap("Nueva partida (jugadores y comandantes)"); wait("Vidas iniciales"); DesktopBack.press(); waitForIdle(); assertFalse(has("Vidas iniciales")); DesktopBack.press(); wait("Salir al menú principal"); tap("Salir al menú principal"); wait("Mis decks")
        tab("Más"); waitForIdle(); DesktopBack.press(); wait("Mis decks")
    }
}
