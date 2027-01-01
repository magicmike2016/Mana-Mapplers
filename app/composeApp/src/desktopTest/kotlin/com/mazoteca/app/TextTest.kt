package com.mazoteca.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.mazoteca.app.data.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.*

/** Idiomas y reportes de fallas. */
@OptIn(ExperimentalTestApi::class)
class TextTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val out = File("build/shots").apply { mkdirs() }
    private val sent = java.util.Collections.synchronizedList(ArrayList<String>()); private var status = HttpStatusCode.NoContent
    private fun mock(lang: String) {
        DesktopDir.dir = File(System.getProperty("java.io.tmpdir"), "mazo-txt-" + System.nanoTime()).apply { mkdirs() }; Files.write("cuenta.json", "{\"kind\":\"local\"}"); DesktopLang.code = lang; Lang.choose(""); Money.choose("")
        val s = Store().addCards(listOf(Card("Sol Ring", "C21", "Commander 2021", "263", q = 2), Card("Krenko, Mob Boss", "DDN", "Duel Decks", "52"), Card("Forest", "HOB", "The Hobbit", "193", q = 4))).putDeck(Deck("k", "Goblins", cards = listOf(DeckCard("Krenko, Mob Boss", 1, "C"), DeckCard("Sol Ring"), DeckCard("Lightning Bolt"), DeckCard("Forest", 3)))).putDeck(Deck("b", "Built", cards = listOf(DeckCard("Sol Ring", 2)))).build("b")
        Files.write("mazoteca.json", json.encodeToString(Store.serializer(), s)); Files.write("fx.txt", "18.5"); sent.clear()
        DesktopHttp.client = HttpClient(MockEngine { r -> val u = r.url.toString(); val h = headersOf(HttpHeaders.ContentType, "application/json")
            when { "report_crash" in u -> { sent += (r.body as io.ktor.http.content.TextContent).text; respond("", status) }
                "/cards/collection" in u -> respond("""{"data":[{"name":"Sol Ring","set":"c21","collector_number":"263","type_line":"Artifact","prices":{"usd":"2.00"}},{"name":"Krenko, Mob Boss","set":"ddn","collector_number":"52","type_line":"Legendary Creature — Goblin","prices":{"usd":"4.50"}},{"name":"Lightning Bolt","set":"clu","collector_number":"1","type_line":"Instant","prices":{"usd":"1.25"}},{"name":"Forest","set":"hob","collector_number":"193","type_line":"Basic Land — Forest","prices":{"usd":"0.25"}}]}""", headers = h)
                else -> respond("{}", HttpStatusCode.NotFound, h) } })
    }
    @AfterTest fun clean() { DesktopHttp.client = null; DesktopLang.code = "es"; Lang.choose(""); Money.choose(""); Crashes.choose(Crashes.Choice.Ask); Crashes.drop() }
    private fun ComposeUiTest.shot(n: String) { waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    private fun ComposeUiTest.start() = setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { App() } }

    @Test fun everyTextHasATranslation() {
        val lit = Regex("""tr\((?:if \([^"]*\) )?"((?:[^"\\]|\\.)*)"(?:\) else "((?:[^"\\]|\\.)*)")?"""); val missing = sortedSetOf<String>(); var n = 0
        val code = root.walkTopDown().onEnter { it.name != "build" && it.name != ".gradle" }.filter { it.extension == "kt" && "Main/" in it.path && it.name != "Text.kt" }
        val holes = Regex("\\{\\d\\}"); DesktopLang.code = "en"; Lang.choose("")
        for (f in code) for (m in lit.findAll(f.readText())) for (g in m.groupValues.drop(1)) { val es = g.replace("\\\"", "\""); if (es.isEmpty() || es == "$" + "i") continue; n++; if (!hasEnglish(es)) missing += es else assertTrue(holes.findAll(tr(es)).map { it.value }.toSet().all { it in es }, es) }
        assertTrue(n > 1000, "$n"); assertEquals(sortedSetOf(), missing)
    }
    /** Los textos que viven en listas (formatos, temas, presupuestos, filtros) no pasan por la búsqueda de arriba. */
    @Test fun listsHaveTranslation() {
        DesktopLang.code = "es"; Lang.choose(""); val l = FMTS.flatMap { listOf(it.about, tr(it.id)) } + themeIds().map { themeName(it) } + Budget.entries.map { it.label } + Tempo.entries.flatMap { listOf(it.label, it.about) } + com.mazoteca.app.ui.Sort.entries.map { it.label } + com.mazoteca.app.ui.ColorMode.entries.flatMap { listOf(it.label, it.about) }
        val names = FMTS.map { it.id } - setOf("Limitado", "Otro"); assertEquals(emptyList(), l.filter { it !in names && !hasEnglish(it) })
    }
    @Test fun fillsTheBlanks() {
        DesktopLang.code = "es"; assertEquals("Tienes 3 de {1}", tr("Tienes {0} de {1}", 3, "{1}")); assertEquals("Ganó 2 de 5", tr("Ganó {0} de {1}", 2, 5)); assertEquals("$1,234 MXN", money(1234.4))
        DesktopLang.code = "en"; assertEquals("Won 2 of 5", tr("Ganó {0} de {1}", 2, 5)); assertEquals("$2.50 USD", money(2.5)); assertEquals("$1,234 USD", money(1234.4)); assertEquals("27 Dec 2026", dayText(20814, true)); assertEquals("texto nuevo", tr("texto nuevo"))
        DesktopLang.code = "fr"; assertTrue(Lang.en); Lang.choose("es"); assertFalse(Lang.en); assertEquals("es", Files.read("idioma.txt")); assertFalse(Money.usd); Money.choose("USD"); assertTrue(Money.usd)
    }
    @Test fun versionMatches() { val g = File(root, "composeApp/build.gradle.kts").readText(); val p = File(root, "iosApp/iosApp/Info.plist").readText(); assertTrue("versionName = \"$APP_VERSION\"" in g); assertTrue("<string>$APP_VERSION</string>" in p) }

    /** Recorre la app en inglés y busca palabras en español que se hayan escapado. */
    @Test fun englishTour() = runDesktopComposeUiTest(780, 1688) {
        mock("en"); start(); waitForIdle(); Thread.sleep(1200); val bad = sortedSetOf<String>()
        val es = Regex("[áéíóúñ¿¡]|\\b(el|la|los|las|del|tu|tus|una?|con|para|sin|que|cartas?|libres?|faltan?|armado|buscar|agregar|guardar|quitar|mazo|colección)\\b", RegexOption.IGNORE_CASE)
        fun look(where: String) { waitForIdle(); fun go(n: SemanticsNode) { (n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()).forEach { t -> if (es.containsMatchIn(t) && t !in setOf("Español", "MTG México") && "MTG México" !in t) bad += "$where: $t" }; n.children.forEach(::go) }
            onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::go) }
        fun tap(t: String) { onAllNodesWithText(t).onFirst().let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
        fun back() { onNodeWithContentDescription("Back").performClick(); waitForIdle() }
        look("inicio"); shot("t1-home"); onNode(hasText("Collection") and isSelectable()).performClick(); look("coleccion"); shot("t2-collection")
        onNode(hasText("Decks") and isSelectable()).performClick(); look("decks"); tap("Goblins"); Thread.sleep(500); look("deck"); shot("t3-deck"); tap("Info"); look("info"); tap("Analysis"); Thread.sleep(500); look("analisis"); shot("t4-analysis"); back(); tap("+ Deck"); look("nuevo deck"); back()
        onNode(hasText("Life") and isSelectable()).performClick(); look("vidas"); shot("t5-life"); tap("Start"); look("partida"); onNodeWithContentDescription("Game menu").performClick(); look("menu"); tap("Dice and coin"); look("dados"); onNodeWithText("Roll D20", useUnmergedTree = true).assertExists()
        if (bad.isNotEmpty()) fail(bad.joinToString("\n"))
    }
    @Test fun englishTourMore() = runDesktopComposeUiTest(780, 1688) {
        mock("en"); start(); waitForIdle(); Thread.sleep(900); val bad = sortedSetOf<String>(); val es = Regex("[áéíóúñ¿¡]|\\b(el|la|los|las|del|tu|tus|una?|con|para|sin|que|cartas?|libres?|faltan?|mazo)\\b", RegexOption.IGNORE_CASE)
        fun look(where: String) { waitForIdle(); fun go(n: SemanticsNode) { (n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()).forEach { t -> if (es.containsMatchIn(t) && t != "Español" && "MTG México" !in t) bad += "$where: $t" }; n.children.forEach(::go) }; onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::go) }
        onNode(hasText("More") and isSelectable()).performClick(); look("mas"); shot("t6-more")
        for (t in listOf("Build your deck", "Commander ideas", "Game simulator", "Conflicts", "Missing", "Extras", "Import and backup", "Prices over time", "Match history")) { onAllNodesWithText(t).onFirst().performScrollTo().performClick(); waitForIdle(); Thread.sleep(250); look(t); if (t == "Missing") shot("t7-missing"); onNodeWithContentDescription("Back").performClick(); waitForIdle() }
        // cambiar a español se ve al momento
        onNodeWithText("Español").performScrollTo(); shot("t8-language"); onNodeWithText("Español").performClick(); waitForIdle(); onNodeWithText("Seguridad").assertExists(); onNodeWithText("Pesos").performScrollTo().assertExists()
        if (bad.isNotEmpty()) fail(bad.joinToString("\n"))
    }

    @Test fun crashReportAsksFirst() = runDesktopComposeUiTest(780, 1688) {
        mock("es"); val secret = "carta \"Mi carta secreta\" de miguel@gmail.com en https://x.com/a?b=1 /data/user/0/mazoteca.json"
        Files.write("falla.json", json.encodeToString(CrashReport.serializer(), Crashes.report(IllegalStateException(secret)).copy(screen = "Scan")))
        start(); waitForIdle(); onNodeWithText("La app se cerró por un error").assertExists(); assertEquals(0, sent.size); onNodeWithText("Ver qué se envía").performClick(); waitForIdle(); shot("t9-crash")
        onNodeWithText("Enviar").performClick(); waitUntil(timeoutMillis = 5000) { sent.size == 1 }; waitForIdle(); onNodeWithText("La app se cerró por un error").assertDoesNotExist()
        val b = sent[0]; assertTrue("IllegalStateException" in b && "Scan" in b && APP_VERSION in b, b); for (x in listOf("secreta", "miguel", "a?b=1", "/data/user")) assertFalse(x in b, "$x: $b"); assertEquals("", Files.read("falla.json")); assertEquals(Crashes.Choice.Ask, Crashes.choice)
        // una falla nueva se anota al momento; si dijo que no, no se guarda nada
        DesktopCrash.save(RuntimeException("otra")); assertTrue("RuntimeException" in Files.read("falla.json")!!); runOnIdle { Crashes.choose(Crashes.Choice.Never) }; assertEquals("", Files.read("falla.json")); DesktopCrash.save(RuntimeException("otra")); assertEquals("", Files.read("falla.json"))
    }
    @Test fun alwaysSendsWithoutAsking() = runDesktopComposeUiTest(780, 1688) {
        mock("es"); Crashes.choose(Crashes.Choice.Always); Files.write("falla.json", json.encodeToString(CrashReport.serializer(), Crashes.report(IllegalStateException("x")))); start(); waitUntil(timeoutMillis = 5000) { sent.size == 1 }; onNodeWithText("La app se cerró por un error").assertDoesNotExist()
    }
}
