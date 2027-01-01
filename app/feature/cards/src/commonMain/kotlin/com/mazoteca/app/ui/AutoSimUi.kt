package com.mazoteca.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*
import kotlinx.coroutines.*
import kotlin.math.roundToInt
import kotlin.random.Random

/** Vive en la ruta: el resultado sigue ahí si abres una carta y regresas. */
class AutoModel(private val app: AppState, val id: String) {
    val deck get() = app.store.decks[id]
    var games by mutableStateOf("100"); var budget by mutableStateOf(savedBudget())
    var done by mutableStateOf(0); var total by mutableStateOf(0); var step by mutableStateOf<String?>(null); var err by mutableStateOf<String?>(null)
    var res by mutableStateOf<RunResult?>(null); var find by mutableStateOf<List<Finding>>(emptyList())
    var advice by mutableStateOf<Advice?>(null); var after by mutableStateOf<Int?>(null); var aStep by mutableStateOf<String?>(null); var aErr by mutableStateOf<String?>(null)
    var made by mutableStateOf(setOf<Change>()); private var ran: Deck? = null
    private var fit: Fit? = null; private var job: Job? = null; private var aJob: Job? = null
    /** El deck cambió después de simular: los números ya no son de esta lista. */
    val old get() = res != null && made.isEmpty() && ran?.cards != deck?.cards
    fun stop() { job?.cancel(); aJob?.cancel(); step = null; aStep = null }
    fun run() {
        val d = deck ?: return; val n = (games.toIntOrNull() ?: 0).coerceIn(1, MAX_GAMES); games = "$n"; stop(); res = null; err = null; advice = null; after = null; made = emptySet(); done = 0; total = n; fit = null; step = tr("Revisando las cartas…")
        job = app.scope.launch { try {
            app.oracle.load(d.cards.map { it.n }) { a, b -> step = tr("Revisando cartas: {0} de {1}…", a, b) }
            val info = app.oracle.info; val th = themesOf(d, info); val seed = nowMs() % 100_000; step = tr("Jugando…")
            val r = withContext(Dispatchers.Default) { val s = AutoSim(d, info, th); for (g in 0 until n) { s.play(Random(seed * 100_003 + g)); if (g % 10 == 9) { done = g + 1; yield() } }; s.result() }
            done = n; ran = d; val nums = numbersOf(d, info); find = findings(r, nums.gauges.first().n, nums.avg); res = r; step = null; advise()
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err = msg(e); step = null } }
    }
    private fun themesOf(d: Deck, info: Map<String, Info>): List<String> { val own = d.cards.filter { it.s == "C" }.flatMap { info[keyOf(it.n)]?.themes.orEmpty() }; return mainThemes(own.distinct(), 3).ifEmpty { deckThemes(d.main().mapNotNull { c -> info[keyOf(c.n)]?.let { it to c.q } }) } }
    fun advise() {
        val d = ran ?: return; val r = res ?: return; if (r.games < 20) return; aJob?.cancel(); advice = null; after = null; aErr = null; aStep = tr("Buscando cambios que convengan…")
        aJob = app.scope.launch { try {
            val p = app.purse(budget); val f = app.oracle.fitDeck(d, app.x.freeKeys().map { app.nameOf(it) }, cheapFor(p.max)) { aStep = it }; fit = f
            val x = app.x; val c = withContext(Dispatchers.Default) { adviceCandidates(d, x, f, p) }
            if (!p.own) app.priceAll(c.filter { (x.own[it] ?: 0) == 0 }) { a, b -> aStep = tr("Revisando precios: {0} de {1}…", a, b) }
            val a = withContext(Dispatchers.Default) { advise(d, x, f, r, p, c) }; advice = a
            // el mismo deck ya con los cambios, para ver si de verdad mejora
            if (a.changes.isNotEmpty()) { aStep = tr("Probando el deck con esos cambios…"); val info = app.oracle.info; app.oracle.load(a.changes.map { it.inName }); after = withContext(Dispatchers.Default) { runGames(d.with(a.changes), app.oracle.info.ifEmpty { info }, r.themes, maxOf(200, minOf(r.games, 500)), 11).score - runGames(d, info, r.themes, maxOf(200, minOf(r.games, 500)), 11).score } }
            aStep = null
        } catch (e: CancellationException) { throw e } catch (e: Exception) { aErr = msg(e); aStep = null } }
    }
    fun make(l: List<Change>) { val z = l; if (z.isEmpty()) return; app.change(if (z.size == 1) tr("{0} entra; {1} sale.", z[0].inName, z[0].outName) else tr("{0} cambios hechos en {1}.", z.size, deck?.name)) { s -> z.fold(s) { a, c -> a.replaceIn(id, c.out, c.inName, c.q) } }; made = made + z }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoSimScreen(app: AppState, nav: Nav, r: Route.AutoSim) {
    val m = remember(r) { r.model as? AutoModel ?: AutoModel(app, r.id).also { r.model = it } }; val d = m.deck ?: run { LaunchedEffect(Unit) { nav.back() }; return }; val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        Bar(tr("Simulación: {0}", d.name), { m.stop(); nav.back() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Status(tr("La app juega sola los primeros 8 turnos, muchas veces, y te dice si tu mazo fluye. Juega sin rival, así que no predice si vas a ganar."))
            Text(tr("¿Cuántas partidas?"), fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("1", "2", "100", "500", "1000").forEach { n -> Pill(if (n == "1000") "1,000" else n, m.games == n) { m.games = n } } }
            OutlinedTextField(m.games, { t -> m.games = t.filter { it.isDigit() }.take(4) }, Modifier.fillMaxWidth(), label = { Text(tr("O escribe otra cantidad, de 1 a 1,000")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done))
            if (m.step != null) { Text(if (m.done > 0) tr("{0} de {1} partidas", m.done, m.total) else m.step!!); LinearProgressIndicator({ if (m.total > 0) m.done.toFloat() / m.total else 0f }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Ink.acc, trackColor = Ink.surface); Secondary(tr("Cancelar")) { m.stop() } }
            else Primary(if (m.res == null) tr("Simular") else tr("Simular de nuevo"), Modifier.fillMaxWidth(), (m.games.toIntOrNull() ?: 0) > 0) { focus.clearFocus(); m.run() }
            m.err?.let { Text(it, color = Ink.hot) }
            m.res?.let { Result(app, nav, m, it, d) }
            Spacer(Modifier.height(30.dp))
        }
    }
}
private fun pct(v: Double) = "${(v * 100).roundToInt()}%"

@Composable
private fun Result(app: AppState, nav: Nav, m: AutoModel, r: RunResult, d: Deck) {
    if (m.old) Status(tr("Cambiaste el deck después de simular. Vuelve a simular para ver los números de hoy."), Ink.hot)
    if (r.games <= 2) r.log.forEachIndexed { i, g -> Head(tr("Partida {0}", i + 1), if (g.mulligans > 0) tr("Hiciste {0}.", plural(g.mulligans, "mulligan", "mulligans")) else tr("Te quedaste con la primera mano."))
        Panel { Status(tr("Mano inicial")); Text(g.hand.joinToString(), fontSize = 14.sp); g.turns.forEachIndexed { t, x -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text("${t + 1}", Modifier.width(18.dp), color = Ink.acc, fontWeight = FontWeight.Black); Text(x.ifEmpty { tr("Nada que jugar") }, fontSize = 14.sp) } } } }
    if (r.games < 20) { Status(tr("Con tan pocas partidas manda la suerte. Simula 100 o más para ver el promedio y las recomendaciones.")); return }
    Panel {
        Status(tr("Qué tan bien fluye")); Row(verticalAlignment = Alignment.Bottom) { Text("${r.score}", fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.Black, color = if (r.score >= 75) Ink.ok else if (r.score >= 55) Ink.acc else Ink.hot); Text(tr(" de 100"), color = Ink.mut, modifier = Modifier.padding(bottom = 6.dp)) }
        LinearProgressIndicator({ r.score / 100f }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Ink.acc, trackColor = Ink.chip)
        Status(if (r.score >= 75) tr("Casi siempre puedes jugar tus cartas a tiempo.") else if (r.score >= 55) tr("Funciona, pero se atora seguido.") else tr("Se atora en muchas partidas. Abajo te digo qué cambiar."))
    }
    Head(tr("Lo que vi")); m.find.forEach { f -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Text(if (f.good) "✓" else "⚠", color = if (f.good) Ink.ok else Ink.hot, fontWeight = FontWeight.Black); Text(f.text, fontSize = 15.sp) } }
    Panel { listOfNotNull(tr("Manos que te quedas sin mulligan") to pct(r.keep), tr("Tierras en la mesa en el turno 4") to dec(r.lands4, 1), tr("Hechizos por partida") to dec(r.cast, 1), (tr("Cartas de tu tema por partida") to dec(r.theme, 1)).takeIf { r.themes.isNotEmpty() }, tr("Tienes con qué quitar una amenaza al turno 5") to pct(r.removal)).forEach { (a, b) -> Row { Text(a, Modifier.weight(1f), fontSize = 14.sp); Text(b, fontWeight = FontWeight.Bold) } } }
    val stuck = r.cards.filter { it.seen >= maxOf(8, r.games / 40) && it.rate < .6 }.sortedBy { it.rate }.take(6)
    if (stuck.isNotEmpty()) { Head(tr("Las que más se te quedan en la mano")); Panel { stuck.forEach { c -> Row(Modifier.fillMaxWidth().clickable { nav.go(Route.CardView(c.k, fromDeck = d.id)) }.padding(vertical = 4.dp)) { Text(c.n, Modifier.weight(1f)); Text(tr("la juegas {0}", pct(c.rate)), color = Ink.hot, fontSize = 14.sp) } } } }

    Head(tr("Cambios recomendados")); BudgetPicker(app, m.budget) { m.budget = it; m.advise() }
    m.aErr?.let { Text(it, color = Ink.hot); Secondary(tr("Reintentar")) { m.advise() } }; m.aStep?.let { Loading(it) }
    val a = m.advice ?: return; fun did(c: Change) = c in m.made && d.cards.any { keyOf(it.n) == c.into && it.s == "" } // si se deshizo, se puede volver a hacer
    val left = a.changes.filter { !did(it) }
    if (a.changes.isEmpty()) { Text(tr("Con ese presupuesto no encontré cambios que mejoren claramente tu deck."), color = Ink.ok); return }
    Text((if (a.cost > 0) tr("{0} por {1} en total.", plural(a.changes.size, tr("cambio"), tr("cambios")), app.mxn(a.cost) ?: "") else tr("{0} sin gastar nada.", plural(a.changes.size, tr("cambio"), tr("cambios")))), fontWeight = FontWeight.Bold)
    m.after?.let { v -> Status(if (v >= 2) tr("Lo simulé con esos cambios y fluye mejor: sube {0} puntos.", v) else if (v <= -2) tr("Ojo: con esos cambios baja {0} puntos en fluidez. Gana en tema, pero revísalos antes.", -v) else tr("Lo simulé con esos cambios y fluye igual: lo que ganas es que las cartas se ayudan más."), if (v >= 2) Ink.ok else if (v <= -2) Ink.hot else Ink.mut) }
    if (left.size > 1) Primary(tr("Hacer los {0} cambios", left.size), Modifier.fillMaxWidth()) { m.make(left) }
    a.changes.forEach { c -> Panel {
        val n = if (c.q > 1) " ×${c.q}" else ""
        Status(tr("Saca") + n, Ink.hot); CardLinks(app, nav, listOf(c.outName)); Status(c.whyOut.replaceFirstChar { it.uppercase() })
        Status(tr("Mete") + n, Ink.ok); CardLinks(app, nav, listOf(c.inName)); Status(c.whyIn.replaceFirstChar { it.uppercase() })
        if (c.into !in BASIC) Status(if (c.free) tr("La tienes libre") else if (c.cost > 0) tr("Cuesta {0}", app.mxn(c.cost) ?: "") else tr("La tienes en otro deck"), if (c.free) Ink.ok else Ink.acc)
        if (did(c)) Text(tr("✓ Hecho"), color = Ink.ok, fontWeight = FontWeight.Bold) else Secondary(tr("Hacer el cambio")) { m.make(listOf(c)) } } }
    if (d.f.hasLead) Status(tr("Las que salen se quedan en Posibles cartas."))
}
