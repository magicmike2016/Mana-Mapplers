package com.mazoteca.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.mazoteca.app.data.*
import com.mazoteca.app.life.*
import com.mazoteca.app.life.Match
import com.mazoteca.app.scan.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.serialization.builtins.ListSerializer
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.*

/** Buscador de Inicio, precios en el tiempo, historial de partidas y librería guardada. */
@OptIn(ExperimentalTestApi::class)
class NewsTest {
    private val out = File("build/shots").apply { mkdirs() }
    private fun ComposeUiTest.shot(n: String) { waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    private fun res(n: String) = NewsTest::class.java.getResourceAsStream("/$n")!!.readBytes()
    private val asked = java.util.Collections.synchronizedList(ArrayList<String>())
    private fun mock(lib: Boolean = true) {
        DesktopDir.dir = File(System.getProperty("java.io.tmpdir"), "mazo-new-" + System.nanoTime()).apply { mkdirs() }; Files.write("cuenta.json", "{\"kind\":\"local\"}"); asked.clear()
        DesktopHttp.client = HttpClient(MockEngine { r -> val u = r.url.toString().decodeURLPart(); val h = headersOf(HttpHeaders.ContentType, "application/json"); asked += u
            when { u.endsWith("manifest.json") && lib -> respond(res("mini.json"), headers = h); u.endsWith("libreria.bin") && lib -> respond(res("mini.bin"))
                "frankfurter" in u -> respond("""{"rates":{"MXN":18.5}}""", headers = h); "/cards/collection" in u -> respond("""{"data":[{"name":"Sol Ring","set":"c21","collector_number":"263","type_line":"Artifact","prices":{"usd":"2.00","usd_foil":"9.00"}}]}""", headers = h)
                "lang:es" in u -> respond("""{"data":[{"name":"Sol Ring","set":"c21","set_name":"Commander 2021","collector_number":"263","type_line":"Artifact"}]}""", headers = h)
                else -> respond("{}", HttpStatusCode.NotFound, h) } })
    }
    @AfterTest fun clean() { DesktopHttp.client = null }
    private fun ComposeUiTest.start() = setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
    private fun ComposeUiTest.wait(t: String) = try { waitUntil(timeoutMillis = 15_000) { onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) { shot("zz-falla"); throw AssertionError("no apareció: $t") }
    private fun store() = json.decodeFromString(Store.serializer(), Files.read("mazoteca.json")!!)

    @Test fun libraryFile() {
        val m = json.decodeFromString(LibInfo.serializer(), res("mini.json").decodeToString()); val b = res("mini.bin"); val l = Library.open(b, m.raw)!!
        assertEquals(m.prints, l.size); val c = l.print("c21", "263")!!; assertEquals("Sol Ring", c.name); assertEquals("Commander 2021", c.set_name); assertEquals("2021-04-23", c.released_at); assertTrue(c.img("small")!!.startsWith("https://cards.scryfall.io/small/front/")); assertEquals("Artifact", c.type_line)
        assertTrue(l.prints("Sol Ring").size > 80); assertTrue(l.prints("Fire // Ice").isNotEmpty()); assertTrue(l.has("Delver of Secrets")); assertEquals(listOf("Sol Ring", "Solemn Simulacrum", "Solitude"), l.search("sol").map { it.name }.sorted()); assertEquals("Lightning Bolt", l.search("bolt")[0].name)
        // un archivo cortado o de otro tamaño no se usa
        assertNull(Library.open(b.copyOf(b.size / 2), m.raw)); assertNull(Library.open(b, m.raw - 1)); assertNull(Library.open(ByteArray(50), 10))
    }

    @Test fun homeSearch() = runDesktopComposeUiTest(780, 1688) {
        mock(); Files.write("mazoteca.json", json.encodeToString(Store.serializer(), Store().addCard(Card("Sol Ring", "C21", "Commander 2021", "263", q = 2)).putDeck(Deck("k", "Krenko", cards = listOf(DeckCard("Krenko, Mob Boss", 1, "C"))))))
        start(); onNode(hasSetTextAction()).performTextInput("sol"); wait("Solitude"); wait("Tienes 2"); Thread.sleep(900); shot("n1-buscar")
        assertTrue(asked.none { "cards/search" in it }, "$asked")
        onAllNodesWithText("+ Deck")[0].performClick(); waitForIdle(); shot("n2-deck"); onNodeWithText("Al deck").performClick(); waitForIdle(); Thread.sleep(600); assertEquals(listOf("Krenko, Mob Boss", "Sol Ring"), store().decks["k"]!!.cards.map { it.n })
        onAllNodesWithText("+ Deck")[1].performClick(); waitForIdle(); onNodeWithText("Crear un deck nuevo").performClick(); onAllNodes(hasSetTextAction()).onLast().performTextInput("Blanco"); onNodeWithText("Crear y agregar").performClick(); waitForIdle(); Thread.sleep(600); assertEquals(1, store().decks.values.first { it.name == "Blanco" }.cards.size)
        // en español se pregunta a Scryfall
        onNode(hasSetTextAction()).performTextReplacement("anillo solar"); wait("Artifact"); onNodeWithText("Sol Ring").assertExists()
        onAllNodesWithText("+ Colección")[0].performClick(); waitForIdle(); onNodeWithText("Krenko").assertDoesNotExist(); onNodeWithContentDescription("Regresar").performClick(); waitForIdle()
        onNodeWithContentDescription("Borrar búsqueda").performClick(); waitForIdle(); onNodeWithText("Mis decks").assertExists(); shot("n0-inicio")
    }

    @Test fun pricesOverTime() = runDesktopComposeUiTest(780, 1688) {
        mock(false); val t = today(); val c = Card("Sol Ring", "C21", "Commander 2021", "263", q = 2); Files.write("mazoteca.json", json.encodeToString(Store.serializer(), Store().addCard(c)))
        Files.write("precios-dia-mazoteca.json", json.encodeToString(PriceLog.serializer(), PriceLog((25 downTo 1).map { DayValue(t - it, 2.4 + (it * 7 % 5) * .1, 18.2, 2) }, mapOf("C21/263" to listOf(t - 25, 120, t - 6, 160)))))
        start(); wait("Tu colección vale"); wait("en 7 días"); onNodeWithText("Tu colección vale").performScrollTo().performClick(); wait("Las que más subieron"); shot("n3-precios"); onNodeWithText("▲ $15 MXN").assertExists()
        val l = json.decodeFromString(PriceLog.serializer(), Files.read("precios-dia-mazoteca.json")!!); assertEquals(t, l.days.last().d); assertEquals(4.0, l.days.last().v); assertEquals(listOf(t - 25, 120, t - 6, 160, t, 200), l.cards["C21/263"])
        onNodeWithText("Sol Ring").performClick(); wait("Precio en el tiempo"); onNodeWithText("Precio en el tiempo").performScrollTo(); shot("n4-carta")
    }
    @Test fun logStaysSmall() {
        var l = PriceLog(); for (d in 20000..20400) l = l.record(d, mapOf("A/1" to (1.0 + d % 9 to 1), "B/2" to (5.0 to 3)), 18.0)
        assertTrue(l.days.size in 100..125, "${l.days.size}"); assertEquals(20000, l.days[0].d); assertEquals(20400, l.days.last().d); assertTrue(l.cards["A/1"]!!.size / 2 < 125); assertEquals(listOf(20000, 500), l.cards["B/2"]); assertEquals(l, l.record(20400, mapOf("A/1" to (1.0 + 20400 % 9 to 1), "B/2" to (5.0 to 3)), 18.0))
        assertEquals("27 dic 2026", dayText(20814, true)); assertEquals("29 feb", dayText(19782)); assertEquals(5.0, l.at("B/2", 10))
    }

    @Test fun matchHistory() = runDesktopComposeUiTest(780, 1688) {
        mock(false); Files.write("partidas.json", json.encodeToString(ListSerializer(Match.serializer()), listOf(Match(nowMs() - 86_400_000L, 95, listOf(Seat("Miguel", "Krenko, Mob Boss", 12), Seat("Ana", "Atraxa, Praetors' Voice", 0, "life"), Seat("Leo", null, 0, "cmd")), 0))))
        Files.write("vidas.json", json.encodeToString(LifeGame.serializer(), LifeGame(40, listOf(Player("miguel", 3, commander = "Krenko, Mob Boss"), Player("Ana", 1, commander = "Atraxa, Praetors' Voice")), at = nowMs() - 40 * 60_000)))
        start(); onNode(hasText("Vidas") and isSelectable()).performClick(); waitForIdle(); onNodeWithContentDescription("Quitar vida a Ana").performClick(); mainClock.advanceTimeBy(4000); wait("¿Quién ganó?"); shot("n5-ganador"); onNodeWithText("Guardar partida").performClick(); waitForIdle()
        val l = Matches.load(); assertEquals(2, l.size); assertEquals(0, l[0].win); assertEquals(40, l[0].min); assertEquals("life", l[0].seats[1].by); onNodeWithText("Contador de vidas").assertExists(); onNodeWithText("miguel").assertExists()
        onNodeWithText("Historial").performClick(); wait("Ganó 2 de 2"); shot("n6-historial"); onNodeWithText("Comandantes").performClick(); wait("Ganó 0 de 2"); onAllNodesWithContentDescription("Borrar partida")[0].performClick(); onNodeWithText("Borrar").performClick(); waitForIdle(); assertEquals(1, Matches.load().size)
        // al volver no reaparece la partida ya guardada; empieza otra desde el menú
        onNodeWithContentDescription("Regresar").performClick(); waitForIdle(); onNodeWithText("Empezar").performScrollTo().performClick(); waitForIdle(); onNodeWithContentDescription("Menú de la partida").performClick(); waitForIdle(); onNodeWithText("Terminar partida").performClick(); waitForIdle(); onNodeWithText("Guardar partida").assertIsNotEnabled(); onNodeWithText("Empate o sin ganador").performClick(); onNodeWithText("Guardar partida").performClick(); waitForIdle(); assertEquals(-1, Matches.load()[0].win)
    }

    @Test fun appLock() = runDesktopComposeUiTest(780, 1688) {
        mock(false); Files.write("mazoteca.json", json.encodeToString(Store.serializer(), Store().addCard(Card("Sol Ring", "C21", "Commander 2021", "263")))); DeviceLock.ok = false; Files.write("candado.txt", "1")
        start(); waitForIdle(); onNodeWithText("Está bloqueada para cuidar tu colección.").assertExists(); onNodeWithText("Inicio").assertDoesNotExist(); shot("n7-candado")
        DeviceLock.ok = true; onNodeWithText("Desbloquear").performClick(); waitForIdle(); onNodeWithText("Inicio").assertExists()
        // al salir se tapa; si vuelve pronto no pide nada
        runOnIdle { DesktopLife.pause(); DesktopLife.stop() }; waitForIdle(); onNodeWithText("Está bloqueada para cuidar tu colección.").assertDoesNotExist(); onAllNodesWithText("Mazoteca").assertCountEquals(2)
        runOnIdle { DesktopLife.resume() }; waitForIdle(); onAllNodesWithText("Mazoteca").assertCountEquals(1)
        onNodeWithText("Más").performClick(); waitForIdle(); onNodeWithText("Seguridad").performScrollTo(); shot("n8-seguridad"); DeviceLock.ok = false; onAllNodes(isToggleable()).onFirst().performScrollTo().performClick(); waitForIdle(); onNodeWithText("No se pudo comprobar que eres tú. No cambió nada.").assertExists(); assertEquals("1", Files.read("candado.txt"))
        DeviceLock.ok = true; onAllNodes(isToggleable()).onFirst().performScrollTo().performClick(); waitForIdle(); assertEquals("0", Files.read("candado.txt"))
    }
    @Test fun damagedFileIsRescued() {
        mock(false); val s = Store().addCard(Card("Sol Ring", "C21", "Commander 2021", "263", q = 3)); val t = json.encodeToString(Store.serializer(), s)
        Files.write("mazoteca.json", t); assertEquals(s, Vault.load("mazoteca.json")); Files.write("mazoteca.json", t.take(40)); assertEquals(s, Vault.load("mazoteca.json")); assertTrue(Vault.rescued); Vault.rescued = false
        assertEquals(t.take(40), Files.read("mazoteca.json.danado")); assertEquals(s, Vault.load("mazoteca.json")); assertFalse(Vault.rescued)
        // vacío a propósito (al pasar a una cuenta de Google) no es un daño
        Files.write("mazoteca.json", ""); assertTrue(Vault.load("mazoteca.json").isEmpty()); assertFalse(Vault.rescued)
    }
}
