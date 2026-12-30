package com.mazoteca.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.asSkiaBitmap
import com.mazoteca.app.data.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class ScreensTest {
    private val out = File(System.getProperty("shots") ?: "build/shots").apply { mkdirs() }

    private fun seed() {
        DesktopDir.dir = File(System.getProperty("java.io.tmpdir"), "mazoteca-shot-" + System.nanoTime()).apply { mkdirs() }; Files.write("cuenta.json", "{\"kind\":\"local\"}")
        var s = Store()
        listOf(Card("Sol Ring", "C21", "Commander 2021", "263", q = 2), Card("Sol Ring", "LEA", "Limited Edition Alpha", "270"), Card("Krenko, Mob Boss", "DDN", "Duel Decks", "1"),
            Card("Skullclamp", "C20", "Commander 2020", "1", "foil"), Card("Goblin Chieftain", q = 1), Card("Counterspell", q = 3), Card("Mountain", q = 10)).forEach { s = s.addCard(it) }
        s = s.putDeck(Deck("k", "Krenko", col = 0, cards = listOf(DeckCard("Krenko, Mob Boss", 1, "C"), DeckCard("Sol Ring"), DeckCard("Skullclamp"), DeckCard("Goblin Bombardment"), DeckCard("Mountain", 30)))).build("k")
        s = s.putDeck(Deck("a", "Control azul", col = 1, cards = listOf(DeckCard("Atraxa, Praetors' Voice", 1, "C"), DeckCard("Sol Ring"), DeckCard("Counterspell"), DeckCard("Skullclamp"))))
        Files.write("mazoteca.json", json.encodeToString(Store.serializer(), s))
        val now = nowMs()
        Files.write("precios.json", """{"C21/263":{"u":1.8,"f":9.5,"t":$now},"LEA/270":{"u":1200,"t":$now},"n:skullclamp":{"u":2.4,"f":6,"t":$now},"C20/1":{"u":2.4,"f":6,"t":$now},"n:krenko, mob boss":{"u":3.1,"t":$now},"DDN/1":{"u":3.1,"t":$now},"n:goblin bombardment":{"u":7.9,"t":$now},"n:mountain":{"u":0.2,"t":$now},"n:goblin chieftain":{"u":0.6,"t":$now},"n:counterspell":{"u":1.2,"t":$now},"n:atraxa, praetors' voice":{"u":4,"t":$now}}""")
        Files.write("fx.txt", "18.5"); Files.write("fx-t.txt", now.toString())
    }

    private fun ComposeUiTest.tab(n: String) = onNode(hasText(n) and isSelectable()).performClick()
    private fun ComposeUiTest.shot(name: String) {
        waitForIdle()
        val bmp = onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()
        File(out, "$name.png").writeBytes(Image.makeFromBitmap(bmp).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    @Test fun screens() = runDesktopComposeUiTest(780, 1688) {
        seed()
        setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }
        shot("1-inicio")
        tab("Colección"); shot("2-coleccion")
        onAllNodesWithText("C21 #263", substring = true)[0].performClick(); shot("3-carta")
        val pos = Regex("\\d+ de \\d+"); fun at() = onAllNodes(SemanticsMatcher("pos") { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { pos.matches(it.text) } == true })[0].fetchSemanticsNode().config[SemanticsProperties.Text][0].text
        val p0 = at()
        onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(600f, 600f), androidx.compose.ui.geometry.Offset(150f, 600f), 200) }; waitForIdle()
        val p1 = at(); kotlin.test.assertEquals(p0.substringBefore(" ").toInt() + 1, p1.substringBefore(" ").toInt()); shot("3b-carta-siguiente")
        onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(150f, 1300f), androidx.compose.ui.geometry.Offset(600f, 1300f), 200) }; waitForIdle()
        kotlin.test.assertEquals(p0, at())
        onNodeWithContentDescription("Regresar").performClick()
        tab("Decks"); shot("4-decks")
        onNodeWithText("Krenko", useUnmergedTree = true).performClick(); shot("5-deck")
        onNodeWithContentDescription("Regresar").performClick()
        tab("Más"); shot("6-mas")
        onNodeWithText("Faltantes").performScrollTo().performClick(); shot("7-faltantes")
        onNodeWithContentDescription("Regresar").performClick()
        tab("Vidas"); shot("8-vidas-setup")
        onNodeWithText("Empezar").performClick(); shot("9-vidas")
        onAllNodesWithContentDescription("Quitar vida a Jugador 1")[0].performClick()
        repeat(4) { onAllNodesWithContentDescription("Quitar vida a Jugador 2")[0].performTouchInput { longClick() } }
        shot("10-vidas-muerte")
        onNodeWithContentDescription("Menú de la partida").performClick(); shot("11-menu")
    }
}
