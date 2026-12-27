package com.mazoteca.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.mazoteca.app.data.*
import com.mazoteca.app.scan.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class ScanScreenTest {
    private val out = File("build/shots").apply { mkdirs() }
    private fun ComposeUiTest.shot(n: String) { waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    private fun card(n: String, set: String, num: String) = """{"name":"$n","set":"$set","set_name":"Edición $set","collector_number":"$num","finishes":["nonfoil","foil"],"prices":{"usd":"2.00","usd_foil":"9.00"},"lang":"en"}"""
    private fun saved() = json.decodeFromString(Store.serializer(), Files.read("mazoteca.json")!!)

    private fun mock() {
        DesktopDir.dir = File(System.getProperty("java.io.tmpdir"), "mazo-scan-" + System.nanoTime()).apply { mkdirs() }; Files.write("cuenta.json", "{\"kind\":\"local\"}")
        DesktopHttp.client = HttpClient(MockEngine { r ->
            val u = r.url.toString().decodeURLPart(); val h = headersOf(HttpHeaders.ContentType, "application/json")
            when {
                "card-names" in u -> respond("""{"data":["Damning Verdict","Sol Ring","Lightning Bolt","Krenko, Mob Boss","Genesis","Genesis Wave","Thranduil, the Elvenking","Command Tower // Command Tower","Command Tower"]}""", headers = h)
                "/sets" in u -> respond("""{"data":[{"code":"c21"},{"code":"ncc"},{"code":"lea"},{"code":"hob"},{"code":"fdn"},{"code":"ltc"}]}""", headers = h)
                "/cards/hob/246" in u -> respond(card("Thranduil, the Elvenking", "hob", "246").replace("\"lang\"", "\"artist\":\"James Bousema\",\"lang\""), headers = h)
                "/cards/hob/250" in u -> respond(card("Bilbo", "hob", "250").replace("\"lang\"", "\"artist\":\"Ana Ruiz\",\"lang\""), headers = h)
                "/cards/fdn/221" in u -> respond(card("Genesis Wave", "fdn", "221").replace("\"lang\"", "\"type_line\":\"Sorcery\",\"lang\""), headers = h)
                "/cards/ltc/301" in u -> respond(card("Command Tower", "ltc", "301"), headers = h)
                "/cards/search" in u && "Genesis" in u -> respond("""{"data":[${card("Genesis", "jud", "117").replace("\"lang\"", "\"type_line\":\"Creature — Incarnation\",\"lang\"")},${card("Genesis", "mh1", "166").replace("\"lang\"", "\"type_line\":\"Creature — Incarnation\",\"lang\"")}],"has_more":false}""", headers = h)
                "/cards/ncc/15" in u -> respond(card("Damning Verdict", "ncc", "15"), headers = h)
                "/cards/c21/263" in u -> respond(card("Sol Ring", "c21", "263"), headers = h)
                "fuzzy=Lightning" in u -> respond(card("Lightning Bolt", "clu", "141"), headers = h)
                "/cards/search" in u && "Damning" in u -> respond("""{"data":[${card("Damning Verdict", "ncc", "15")},${card("Damning Verdict", "c21", "99")}],"has_more":false}""", headers = h)
                "/cards/search" in u && "Sol Ring" in u -> respond("""{"data":[${card("Sol Ring", "c21", "263")},${card("Sol Ring", "ncc", "300")}],"has_more":false}""", headers = h)
                "/cards/search" in u && "Anillo" in u -> respond("""{"data":[${card("Sol Ring", "c21", "263")}],"has_more":false}""", headers = h)
                "/cards/search" in u && "Lightning" in u -> respond("""{"data":[${card("Lightning Bolt", "clu", "141")},${card("Lightning Bolt", "lea", "161")}],"has_more":false}""", headers = h)
                "/cards/collection" in u -> respond("""{"data":[]}""", headers = h)
                "frankfurter" in u -> respond("""{"rates":{"MXN":18.5}}""", headers = h)
                else -> respond("{}", HttpStatusCode.NotFound, h)
            }
        })
    }
    // renglones como los daría la cámara, dentro del marco
    private fun cam(name: String, vararg bottom: String) = listOf(OcrLine(name, .06f, .05f, .5f, .03f)) + bottom.mapIndexed { i, t -> OcrLine(t, .06f, .92f + i * .025f, .4f, .018f) }

    @AfterTest fun clean() { DesktopHttp.client = null; FakeCamera.lines = emptyList(); FakeCamera.quad = null; FakeCamera.state = CamState.On }

    @Test fun scanToCollectionThenDeck() = runDesktopComposeUiTest(780, 1688) {
        mock(); Files.write("mazoteca.json", json.encodeToString(Store.serializer(), Store().putDeck(Deck("k", "Krenko", cards = listOf(DeckCard("Krenko, Mob Boss", 1, "C"))))))
        setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
        shot("s0-inicio")
        onNodeWithContentDescription("Escanear cartas").performClick(); shot("s1-escaner"); Thread.sleep(500); waitForIdle()
        fun wait(t: String) = try { waitUntil(timeoutMillis = 15_000) { onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) { shot("zz-falla"); throw AssertionError("no apareció: $t") }
        FakeCamera.quad = Quad(Pt(.2f, .2f), Pt(.78f, .21f), Pt(.82f, .62f), Pt(.15f, .61f))
        val t0 = System.nanoTime(); FakeCamera.lines = cam("Damning Verdict", "015/093 R", "NCC • EN GABOLEPS")
        wait("Ver lista · 1"); println("ESCANEO ms: " + (System.nanoTime() - t0) / 1_000_000); shot("s2-encontrada"); onNodeWithText("Edición ncc · NCC #15").assertExists()
        // la misma carta quieta no se vuelve a sumar
        Thread.sleep(1200); waitForIdle(); onNodeWithText("Ver lista · 1").assertExists()
        // otra carta encima, con estrella de foil
        FakeCamera.lines = cam("Sol Ring", "263/409 U", "C21 ★ EN Mike"); wait("Ver lista · 2"); onNodeWithText("Edición c21 · C21 #263").assertExists()
        // carta vieja: solo nombre → menú de ediciones
        FakeCamera.lines = cam("Lightning Bolt", "Illus. Christopher Rush"); wait("¿Cuál edición es?"); shot("s4-elegir"); onNodeWithText("LEA #161").performClick(); wait("Ver lista · 3")
        // la quita, la vuelve a poner: suma otra copia; una en español también se reconoce
        FakeCamera.lines = emptyList(); Thread.sleep(900); FakeCamera.lines = cam("Anillo solar", "263/409 U"); wait("Ver lista · 4")
        onNodeWithText("Ver lista · 4").performClick(); waitForIdle(); shot("s5-lista"); onNodeWithText("4 cartas escaneadas").assertExists()
        onNodeWithContentDescription("Una más de Damning Verdict").performClick(); onNodeWithContentDescription("Quitar Lightning Bolt").performClick(); waitForIdle(); onNodeWithText("4 cartas escaneadas").assertExists()
        onNodeWithContentDescription("Editar Damning Verdict").performClick(); wait("C21 #99"); shot("s6-editar"); onNodeWithText("LP").performClick(); onNodeWithText("Listo").performClick(); waitForIdle()
        // a un deck nuevo y también a la colección
        onNodeWithText("Guardar en…").performClick(); waitForIdle(); onNodeWithText("Crear un deck nuevo").performClick(); onNode(hasSetTextAction()).performTextInput("Nuevo"); shot("s7-guardar"); onNodeWithText("Guardar 4 cartas").performScrollTo().performClick(); waitForIdle(); Thread.sleep(700)
        var s = saved(); val d = s.decks.values.first { it.name == "Nuevo" }; assertEquals(mapOf("Damning Verdict" to 2, "Sol Ring" to 2), d.cards.associate { it.n to it.q })
        assertEquals(setOf("Damning Verdict|NCC|15||2|LP", "Sol Ring|C21|263|foil|1|null", "Sol Ring|C21|263||1|null"), s.cards.values.map { "${it.n}|${it.s}|${it.c}|${it.f}|${it.q}|${it.cond}" }.toSet())
        // a un deck que ya existe, solo en el deck
        FakeCamera.lines = emptyList(); repeat(40) { mainClock.advanceTimeBy(48); Thread.sleep(40) }; FakeCamera.lines = cam("Damning Verdict", "015/093 R", "NCC • EN GABOLEPS"); wait("Ver lista · 1"); onNodeWithText("Ver lista · 1").performClick(); onNodeWithText("Guardar en…").performClick(); waitForIdle()
        onNodeWithText("Krenko").performClick(); onNodeWithText("Solo en el deck").performScrollTo().performClick(); onNodeWithText("Guardar 1 carta").performScrollTo().performClick(); waitForIdle(); Thread.sleep(700); s = saved()
        assertEquals(listOf("Krenko, Mob Boss", "Damning Verdict"), s.decks["k"]!!.cards.map { it.n }); assertEquals(4, s.cards.values.sumOf { it.q })
    }

    @Test fun specialCards() = runDesktopComposeUiTest(780, 1688) {
        mock(); setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
        onNodeWithContentDescription("Escanear cartas").performClick(); Thread.sleep(500); waitForIdle()
        fun wait(t: String) = try { waitUntil(timeoutMillis = 15_000) { onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) { shot("zz-falla"); throw AssertionError("no apareció: $t") }
        val t0 = System.nanoTime(); FakeCamera.lines = cam("LEGENDARY CREATURE - ELF NOBLE", "R 0246", "HOB★EN JAMES BOUSEMA"); wait("Ver lista · 1"); println("ESPECIAL ms: " + (System.nanoTime() - t0) / 1_000_000)
        onNodeWithText("Edición hob · HOB #246").assertExists(); assertTrue("\"f\":\"foil\"" in Files.read("escaneadas.json")!!)
        Thread.sleep(2000); waitForIdle(); onNodeWithText("Ver lista · 1").assertExists(); onAllNodesWithText("Buscando", substring = true).assertCountEquals(0)
        // otra especial encima, con el mismo renglón de arriba; y luego una normal
        FakeCamera.lines = cam("LEGENDARY CREATURE - HOBBIT", "R 0250", "HOB • EN ANA RUIZ"); wait("Ver lista · 2"); onNodeWithText("Edición hob · HOB #250").assertExists()
        FakeCamera.lines = cam("Damning Verdict", "015/093 R", "NCC • EN GABOLEPS"); wait("Ver lista · 3"); Thread.sleep(1000); waitForIdle(); onNodeWithText("Ver lista · 3").assertExists()
    }

    /** Lo que falló en el video: nombres que empiezan igual, copias de más e idioma equivocado. */
    @Test fun similarNamesAndQuickPile() = runDesktopComposeUiTest(780, 1688) {
        mock(); setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
        FakeCamera.quad = Quad(Pt(.2f, .2f), Pt(.78f, .21f), Pt(.82f, .62f), Pt(.15f, .61f)); onNodeWithContentDescription("Escanear cartas").performClick(); Thread.sleep(500); waitForIdle()
        fun pump(ms: Int) { val e = System.nanoTime() + ms * 1_000_000L; while (System.nanoTime() < e) { mainClock.advanceTimeBy(48); Thread.sleep(40) } }
        fun items() = Files.read("escaneadas.json") ?: ""
        fun wait(t: String) = try { waitUntil(timeoutMillis = 15_000) { t in items() } } catch (e: Throwable) { shot("zz-falla"); throw AssertionError("no apareció: $t en ${items()}") }
        val type = OcrLine("Sorcery", .06f, .57f, .3f, .03f)
        // primero solo alcanza a leer "Genesis", luego el nombre completo
        FakeCamera.lines = cam("Genesis", "R 0221") + type; pump(260); FakeCamera.lines = cam("Genesis Wave", "R 0221", "FDN • EN ANDI RUSU") + type; wait("\"Genesis Wave\""); assertFalse("\"n\":\"Genesis\"" in items())
        // si nunca se lee completo, el tipo de carta lo descarta y no se agrega nada equivocado
        FakeCamera.lines = emptyList(); pump(900); FakeCamera.lines = cam("Genesis") + type; pump(2500); waitForIdle(); assertFalse("\"n\":\"Genesis\"" in items()); onAllNodesWithText("¿Cuál edición es?", substring = true).assertCountEquals(0)
        // quieta varios segundos, con lecturas que van y vienen: una sola copia y en inglés
        FakeCamera.lines = emptyList(); pump(900); val t0 = System.nanoTime()
        repeat(12) { i -> FakeCamera.lines = if (i % 4 == 3) listOf(OcrLine("borrosa", .1f, .3f, .2f, .02f)) else cam(if (i % 3 == 1) "Sol Rinq" else "Sol Ring", "263/409 U", if (i % 2 == 1) "C21 IT EN Mike" else "C21 • EN Mike"); pump(250); if (i == 0) shot("s8-contorno") }
        wait("\"Sol Ring\""); assertEquals(1, Regex("Sol Ring").findAll(items()).count()); assertTrue(Regex("Sol Ring[^}]*\"q\":[2-9]").find(items()) == null, items()); assertFalse("\"lang\":\"it\"" in items())
        // pila rápida: cada carta a la vista menos de medio segundo, sin esperar a que responda la anterior
        val t1 = System.nanoTime(); for (c in listOf(cam("Damning Verdict", "015/093 R", "NCC • EN GABOLEPS"), cam("Thranduil, the Elvenking", "R 0246", "HOB • EN JAMES BOUSEMA"), cam("Command Tower", "C 0301", "LTC • EN DEREK"))) { FakeCamera.lines = c; pump(450) }
        wait("Damning Verdict"); wait("Thranduil"); wait("Command Tower"); println("PILA de 3 ms: " + (System.nanoTime() - t1) / 1_000_000)
    }

    @Test fun deniedCamera() = runDesktopComposeUiTest(780, 1688) {
        mock(); FakeCamera.state = CamState.Denied
        setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
        onNodeWithContentDescription("Escanear cartas").performClick(); onNodeWithText("Abrir ajustes").assertExists()
    }

    @Test fun tokensAndCommander() = runDesktopComposeUiTest(780, 1688) {
        mock(); setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
        onNode(hasText("Vidas") and isSelectable()).performClick(); shot("t0-preparar"); onNodeWithText("Empezar").performScrollTo().performClick(); waitForIdle()
        fun tokens(i: Int) = onAllNodes(hasClickLabel("Tokens de Jugador $i")).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        fun game() = json.decodeFromString(com.mazoteca.app.life.LifeGame.serializer(), Files.read("vidas.json")!!)
        tokens(1); waitForIdle(); onNodeWithText("👑 Monarca").performClick(); onNodeWithText("📖 Historia perdurable").performClick(); shot("t1-tokens"); onNodeWithContentDescription("Más ⚡ Energía").performScrollTo().performClick()
        onNode(hasSetTextAction()).performScrollTo().performTextInput("Zombi"); onNodeWithText("Agregar").performScrollTo().performClick(); waitForIdle()
        assertEquals(mapOf("monarca" to 1, "historia" to 1, "energia" to 1, "+Zombi" to 1), game().players[0].tokens); onAllNodes(isRoot()).onLast().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Escape) }; waitForIdle()
        tokens(2); waitForIdle(); onNodeWithText("👑 Monarca").performClick(); waitForIdle(); assertNull(game().players[0].tokens["monarca"]); assertEquals(1, game().players[1].tokens["monarca"])
        onAllNodes(isRoot()).onLast().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Escape) }; waitForIdle(); shot("t2-mesa")
    }
    private fun hasClickLabel(t: String) = SemanticsMatcher("onClick $t") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == t }

    @Test fun d20() = runDesktopComposeUiTest(780, 1688) {
        mock(); setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
        onNode(hasText("Vidas") and isSelectable()).performClick(); onNodeWithText("Empezar").performScrollTo().performClick(); shot("d1-mesa")
        onNodeWithContentDescription("Tirar D20").performClick(); mainClock.advanceTimeBy(3000); shot("d2-d20")
        onNodeWithText("¿Quién empieza? Todos tiran D20").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); mainClock.advanceTimeBy(3000); waitForIdle()
        onNodeWithText("Empieza Jugador", substring = true).assertExists(); shot("d3-empieza")
    }
}
