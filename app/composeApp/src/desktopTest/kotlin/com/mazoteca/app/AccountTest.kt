package com.mazoteca.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.mazoteca.app.data.*
import com.mazoteca.app.life.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import io.ktor.http.content.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class AccountTest {
    private val out = File("build/shots").apply { mkdirs() }
    private fun ComposeUiTest.shot(n: String) { waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    /** Un Drive de mentira con un solo archivo. */
    private class FakeDrive { var data: String? = null; var rev = ""; var who = "u1"; var status = 200; var writes = 0; var lastBody = "" }
    private val dr = FakeDrive()
    private fun sfc(n: String) = """{"name":"$n","set":"m10","set_name":"M10","collector_number":"1","finishes":["nonfoil"],"prices":{"usd":"2.00"},"type_line":"Instant"}"""
    private fun mock(local: Store? = null) {
        DesktopDir.dir = File(System.getProperty("java.io.tmpdir"), "mazo-acc-" + System.nanoTime()).apply { mkdirs() }
        local?.let { Files.write("mazoteca.json", json.encodeToString(Store.serializer(), it)) }
        FakeGoogle.silent = true
        DesktopHttp.client = HttpClient(MockEngine { r ->
            val u = r.url.toString().decodeURLPart(); val h = headersOf(HttpHeaders.ContentType, "application/json")
            when {
                "googleapis.com" in u && dr.status != 200 -> respond("{}", HttpStatusCode.fromValue(dr.status), h)
                "/about" in u -> respond("""{"user":{"permissionId":"${dr.who}","emailAddress":"${dr.who}@x.mx"}}""", headers = h)
                "/upload/" in u -> { dr.lastBody = (r.body as OutgoingContent.ByteArrayContent).bytes().decodeToString(); val p = dr.lastBody.split("\r\n"); dr.rev = Regex("\"rev\":\"(\\w+)\"").find(p[3])!!.groupValues[1]; dr.data = p[7]; dr.writes++; assertEquals(if (dr.writes == 1 && "\"parents\"" in p[3]) HttpMethod.Post else HttpMethod.Patch, r.method); respond("""{"id":"f"}""", headers = h) }
                "alt=media" in u -> respond(dr.data!!, headers = h)
                "drive/v3/files" in u -> respond(if (dr.data == null) """{"files":[]}""" else """{"files":[{"id":"f","modifiedTime":"2026-12-23T10:00:00Z","appProperties":{"rev":"${dr.rev}"}}]}""", headers = h)
                "/cards/search" in u && "Counter" in u -> respond("""{"data":[${sfc("Counterspell")}],"has_more":false}""", headers = h)
                "frankfurter" in u -> respond("""{"rates":{"MXN":18.5}}""", headers = h)
                else -> respond("""{"data":[]}""", HttpStatusCode.NotFound, h)
            }
        })
    }
    private fun ComposeUiTest.start() = setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
    private fun drive() = json.decodeFromString(Store.serializer(), dr.data!!)
    private fun ComposeUiTest.has(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.wait(f: () -> Boolean) = waitUntil(timeoutMillis = 15_000) { f() }
    private fun ComposeUiTest.tab(n: String) = onNode(hasText(n) and isSelectable()).performClick()
    @AfterTest fun clean() { DesktopHttp.client = null }

    @Test fun localKeepsCards() = runDesktopComposeUiTest(780, 1688) {
        mock(Store().addCard(Card("Sol Ring", q = 2))); start(); shot("a1-bienvenida")
        onNodeWithText("Usar sin cuenta").performClick(); waitForIdle(); tab("Más"); wait { has("Solo en este teléfono") }; shot("a2-mas-local")
        assertEquals(0, dr.writes); assertTrue("Sol Ring" in Files.read("mazoteca.json")!!)
    }

    @Test fun googleUploadsLocalThenEdits() = runDesktopComposeUiTest(780, 1688) {
        mock(Store().addCard(Card("Sol Ring", q = 2))); start()
        onNodeWithText("Entrar con Google").performClick(); wait { dr.writes == 1 }
        assertEquals(2, drive().cards.values.single().q); assertEquals("", Files.read("mazoteca.json"))
        tab("Más"); wait { has("Guardado en tu Google Drive") }; shot("a3-mas-google")
        // un deck nuevo vacío, y cartas por buscador: se suben solas
        tab("Decks"); onNodeWithText("+ Deck").performClick(); onNodeWithText("Nombre").performTextInput("Prueba"); onNodeWithText("Guardar").performScrollTo().performClick(); waitForIdle(); shot("b1-deck-vacio")
        onNodeWithText("+ Agregar cartas").performClick(); shot("b2-agregar-mias")
        onNodeWithContentDescription("Agregar Sol Ring").performClick(); waitForIdle(); onNodeWithContentDescription("Agregar Sol Ring").performClick(); onNodeWithContentDescription("Quitar Sol Ring").performClick()
        onNodeWithText("Todas las cartas").performClick(); onNode(hasSetTextAction()).performTextInput("Counter")
        wait { onAllNodesWithContentDescription("Agregar Counterspell").fetchSemanticsNodes().isNotEmpty() }; onNodeWithContentDescription("Agregar Counterspell").performClick(); shot("b3-agregar-todas")
        onNodeWithText("Listo").performClick(); waitForIdle(); onNodeWithText("Instantáneos · 1").assertExists(); onNodeWithText("Quitar o mover").performClick(); shot("b4-editar")
        onNodeWithText("Elegir comandante").performClick(); onNodeWithText("Counterspell").performClick(); waitForIdle(); onNodeWithContentDescription("Regresar").performClick(); waitForIdle(); onNodeWithText("Comandante · 1").assertExists()
        wait { dr.writes >= 2 && drive().decks.values.singleOrNull()?.cards?.map { it.n + it.q + it.s }?.sorted() == listOf("Counterspell1C", "Sol Ring1") }
    }

    @Test fun conflictAsksAndKeepsOther() = runDesktopComposeUiTest(780, 1688) {
        mock(Store().addCard(Card("Sol Ring", q = 2))); dr.data = json.encodeToString(Store.serializer(), Store().addCard(Card("Opt", q = 4))); dr.rev = "r0"; start()
        onNodeWithText("Entrar con Google").performClick(); wait { has("¿Cuál colección conservamos?") }; shot("a4-conflicto"); assertEquals(0, dr.writes)
        onNodeWithText("Usar la de Drive").performClick(); wait { "Opt" in (Files.read("mazoteca-g-u1.json") ?: "") }
        assertTrue("Sol Ring" in Files.read("respaldo-anterior.json")!!); assertEquals(0, dr.writes)
        // otra persona cambia Drive desde la web: al volver se actualiza sin preguntar
        dr.data = json.encodeToString(Store.serializer(), Store().addCard(Card("Brainstorm", q = 1))); dr.rev = "r1"
        tab("Más"); onNodeWithText("Guardar ahora").performClick(); wait { "Brainstorm" in Files.read("mazoteca-g-u1.json")!! }; assertEquals(0, dr.writes)
        // cerrar sesión no borra nada de Drive; la siguiente persona empieza limpia
        onNodeWithText("Cerrar sesión").performClick(); onAllNodesWithText("Cerrar sesión").onLast().performClick(); wait { has("Usar sin cuenta") }
        dr.data = null; dr.who = "u2"; onNodeWithText("Entrar con Google").performClick(); wait { dr.data != null }; assertTrue(drive().isEmpty())
    }

    @Test fun expiredAndOffline() = runDesktopComposeUiTest(780, 1688) {
        mock(); dr.data = json.encodeToString(Store.serializer(), Store().addCard(Card("Opt"))); dr.rev = "r0"; start()
        onNodeWithText("Entrar con Google").performClick(); wait { "Opt" in (Files.read("mazoteca-g-u1.json") ?: "") }; tab("Más")
        dr.status = 500; onNodeWithText("Guardar ahora").performClick(); wait { has("No se pudo conectar con Drive") }
        dr.status = 401; onNodeWithText("Guardar ahora").performClick(); wait { has("Vuelve a entrar con Google") }
        dr.status = 200; onNodeWithText("Entrar con Google").performClick(); wait { has("Guardado en tu Google Drive") }
        assertTrue("Opt" in Files.read("mazoteca-g-u1.json")!!)
    }

    @Test fun coinShowsWhatItLands() = runDesktopComposeUiTest(780, 1688) {
        mock(); Files.write("cuenta.json", "{\"kind\":\"local\"}"); start()
        tab("Vidas"); onNodeWithText("Empezar").performClick(); onNodeWithContentDescription("Tirar D20").performClick(); mainClock.advanceTimeBy(3000); waitForIdle()
        val got = mutableListOf<String>()
        repeat(3) { i ->
            onNodeWithText("Moneda").performClick(); mainClock.advanceTimeBy(3000); waitForIdle()
            val side = if (has("Salió cara")) "Cara" else "Cruz"; onNodeWithText(side).assertExists(); onNodeWithText(if (side == "Cara") "Cruz" else "Cara").assertDoesNotExist(); got += side
            if (i == 0) shot("c1-moneda")
        }
        onNodeWithText("Van ${got.count { it == "Cara" }} cara y ${got.count { it == "Cruz" }} cruz").assertExists()
    }

    @Test fun phrasesDoNotRepeat() {
        mock(); val a = PhraseBag(); val first = List(30) { a.next("life", DEATH_LINES) }; val b = PhraseBag(); val rest = List(DEATH_LINES.size - 30) { b.next("life", DEATH_LINES) }
        assertEquals(DEATH_LINES.toSet(), (first + rest).toSet()); assertTrue(DEATH_LINES.size >= 50)
    }
}
