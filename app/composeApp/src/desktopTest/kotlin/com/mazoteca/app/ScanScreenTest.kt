package com.mazoteca.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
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
                "/sets" in u -> respond("""{"data":[{"code":"c21"},{"code":"ncc"},{"code":"lea"}]}""", headers = h)
                "/cards/ncc/15" in u -> respond(card("Damning Verdict", "ncc", "15"), headers = h)
                "/cards/c21/263" in u -> respond(card("Sol Ring", "c21", "263"), headers = h)
                "fuzzy=Lightning" in u -> respond(card("Lightning Bolt", "clu", "141"), headers = h)
                "/cards/search" in u && "Lightning" in u -> respond("""{"data":[${card("Lightning Bolt", "clu", "141")},${card("Lightning Bolt", "lea", "161")}],"has_more":false}""", headers = h)
                "/cards/collection" in u -> respond("""{"data":[]}""", headers = h)
                "frankfurter" in u -> respond("""{"rates":{"MXN":18.5}}""", headers = h)
                else -> respond("{}", HttpStatusCode.NotFound, h)
            }
        })
    }
    // renglones como los daría la cámara, dentro del marco
    private fun cam(name: String, vararg bottom: String) = listOf(OcrLine(name, .15f, .14f, .4f, .02f)) + bottom.mapIndexed { i, t -> OcrLine(t, .15f, .645f + i * .012f, .3f, .01f) }

    @AfterTest fun clean() { DesktopHttp.client = null; FakeCamera.lines = emptyList(); FakeCamera.state = CamState.On }

    @Test fun scanToCollectionThenDeck() = runDesktopComposeUiTest(780, 1688) {
        mock(); Files.write("mazoteca.json", json.encodeToString(Store.serializer(), Store().putDeck(Deck("k", "Krenko", cards = listOf(DeckCard("Krenko, Mob Boss", 1, "C"))))))
        setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
        shot("s0-inicio")
        onNodeWithContentDescription("Escanear cartas").performClick(); shot("s1-escaner")
        FakeCamera.lines = cam("Damning Verdict", "015/093 R", "NCC • EN GABOLEPS")
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Guardar").fetchSemanticsNodes().isNotEmpty() }; shot("s2-encontrada")
        onNodeWithText("Edición ncc · NCC #15").assertExists()
        onNodeWithText("Foil").performClick(); onNodeWithText("Guardar").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("1 carta guardada").fetchSemanticsNodes().isNotEmpty() }
        // la misma carta quieta no se vuelve a ofrecer
        Thread.sleep(1200); waitForIdle(); onNodeWithText("Guardar").assertDoesNotExist()
        // cambia destino a Krenko y modo seguido
        onNodeWithContentDescription("Cambiar destino").performClick(); shot("s3-destino"); onAllNodesWithText("Krenko")[0].performClick(); waitForIdle()
        onNode(isToggleable()).performClick()
        FakeCamera.lines = cam("Sol Ring", "263/409 U", "C21 • EN Mike")
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("2 cartas guardadas").fetchSemanticsNodes().isNotEmpty() }
        // carta vieja: solo nombre → pide elegir edición aunque esté en modo seguido
        FakeCamera.lines = cam("Lightning Bolt", "Illus. Christopher Rush")
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("LEA #161").fetchSemanticsNodes().isNotEmpty() }; shot("s4-elegir")
        onNodeWithText("LEA #161").performClick(); onNodeWithText("Guardar").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("3 cartas guardadas").fetchSemanticsNodes().isNotEmpty() }; shot("s5-lista")
        Thread.sleep(600)
        val s = saved(); assertEquals(listOf("Damning Verdict|NCC|15|foil"), s.cards.values.map { "${it.n}|${it.s}|${it.c}|${it.f}" })
        assertEquals(listOf("Krenko, Mob Boss", "Sol Ring", "Lightning Bolt"), s.decks["k"]!!.cards.map { it.n })
        onNodeWithContentDescription("Quitar Sol Ring").performClick(); Thread.sleep(600); waitForIdle()
        assertEquals(listOf("Krenko, Mob Boss", "Lightning Bolt"), saved().decks["k"]!!.cards.map { it.n })
    }

    @Test fun deniedCamera() = runDesktopComposeUiTest(780, 1688) {
        mock(); FakeCamera.state = CamState.Denied
        setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
        onNodeWithContentDescription("Escanear cartas").performClick(); onNodeWithText("Abrir ajustes").assertExists()
    }

    @Test fun d20() = runDesktopComposeUiTest(780, 1688) {
        mock(); setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
        onNode(hasText("Vidas") and isSelectable()).performClick(); onNodeWithText("Empezar").performClick(); shot("d1-mesa")
        onNodeWithContentDescription("Tirar D20").performClick(); mainClock.advanceTimeBy(3000); shot("d2-d20")
        onNodeWithText("¿Quién empieza? Todos tiran D20").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); mainClock.advanceTimeBy(3000); waitForIdle()
        onNodeWithText("Empieza Jugador", substring = true).assertExists(); shot("d3-empieza")
    }
}
