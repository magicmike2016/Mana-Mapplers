package com.mazoteca.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*
import kotlinx.coroutines.*

/* ---------- arma tu mazo ---------- */

/** Cuánto se puede gastar en lo que falta. Se recuerda entre pantallas. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetPicker(app: AppState, sel: Budget, on: (Budget) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(tr("Presupuesto para lo que te falte"), fontWeight = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Budget.entries.forEach { b -> Pill(b.label, b == sel) { on(b); Files.write("presupuesto.txt", b.name) } } }
    Status(when (sel) { Budget.Own -> tr("No compras nada: usa solo tus cartas libres."); Budget.Free -> tr("Elige las mejores cartas sin ver el precio.")
        else -> { val m = sel.mxn!!; val r = app.rate; val v = if (!Money.usd) money(m) else r?.let { money(m / it) } ?: (m.toInt().toString() + " MXN"); tr("Hasta {0} en total, con precios de hoy. Lo que ya tienes no cuenta.", v) } })
}
fun savedBudget() = Files.read("presupuesto.txt")?.trim()?.let { n -> Budget.entries.firstOrNull { it.name == n } } ?: Budget.Low

/** Los cinco colores para tocar. */
@Composable
fun ColorPicker(sel: String, on: (String) -> Unit, none: Boolean = false) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    (if (none) "WUBRGC" else "WUBRG").forEach { c -> val s = c in sel; val n = COLOR_NAMES[c]!!
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).background((PIPS[c] ?: Ink.mut).copy(alpha = if (s) 1f else .28f)).then(if (s) Modifier.border(3.dp, Ink.ink, RoundedCornerShape(22.dp)) else Modifier).clickable(role = Role.Checkbox) { on(if (s) sel.replace("$c", "") else if (c == 'C') "C" else "WUBRG".filter { it in sel || it == c }) }.semantics { contentDescription = n; selected = s }, contentAlignment = Alignment.Center) {
            Text("$c", color = if (s) Color(0xFF14232A) else Ink.ink, fontWeight = FontWeight.Black, fontSize = 18.sp) } }
}

private object BuildCache { var list: List<CmdName>? = null }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuildScreen(app: AppState, nav: Nav, start: String = "") {
    var fid by rememberSaveable { mutableStateOf("Commander") }; val f = fmtOf(fid); var budget by rememberSaveable { mutableStateOf(savedBudget()) }
    var busy by remember { mutableStateOf(false) }; var step by remember { mutableStateOf("") }; var err by remember { mutableStateOf<String?>(null) }; val sc = rememberCoroutineScope()
    var check by remember { mutableStateOf<String?>(null) }; val x = app.x; val info = app.oracle.info
    LaunchedEffect(Unit) { try { check = ""; app.oracle.load(x.freeKeys().map { x.nameOf(it) }) { a, b -> check = tr("Revisando tu colección: {0} de {1} cartas…", a, b) } } catch (e: CancellationException) { throw e } catch (e: Exception) {}; check = null }
    fun run(f: suspend () -> Proposal) { if (busy) return; busy = true; err = null; sc.launch { try { nav.go(Route.View(f())) } catch (e: CancellationException) { throw e } catch (e: Exception) { err = msg(e) }; busy = false } }
    Column(Modifier.fillMaxSize()) {
        Bar(tr("Arma tu mazo"), nav.back)
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Text(tr("Formato"), fontWeight = FontWeight.Bold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FMTS.filter { it.id != "Otro" }.forEach { z -> Pill(tr(z.id), z.id == fid) { fid = z.id; err = null } } }; Status(f.about) }
            val foot: @Composable (Boolean, suspend () -> Proposal) -> Unit = { ready, make ->
                if (f.size != 40) BudgetPicker(app, budget) { budget = it }
                check?.let { if (it.isNotEmpty()) Status(it) }; err?.let { Text(it, color = Ink.hot) }
                if (busy) Loading(step) else Primary(tr("Armar deck"), Modifier.fillMaxWidth(), ready) { run(make) }
            }
            if (f.hasLead) LeadForm(app, f, start, budget, { step = it }, foot) else ColorForm(app, f, budget, { step = it }, foot)
            Spacer(Modifier.height(30.dp))
        }
    }
}

/** Precios de hoy de lo que podría entrar: con tope, primero hay que saber cuánto cuesta cada una. */
private suspend fun price(app: AppState, f: Fit, p: Purse, step: (String) -> Unit) {
    if (p.max == null || p.own) return
    val l = (f.pct.keys + f.official + f.classic + f.pop + f.themed + f.duals + listOf(f.ck, "sol ring", "arcane signet", "command tower", "plains", "island", "swamp", "mountain", "forest", "wastes")).filter { it.isNotEmpty() }.distinct().filter { (app.x.own[it] ?: 0) == 0 }
    app.priceAll(l.sortedByDescending { f.score(it) }.take(560)) { a, b -> step(tr("Revisando precios: {0} de {1}…", a, b)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.LeadForm(app: AppState, f: Fmt, start: String, budget: Budget, step: (String) -> Unit, foot: @Composable (Boolean, suspend () -> Proposal) -> Unit) {
    var cmd by rememberSaveable { mutableStateOf(start) }; var picked by rememberSaveable { mutableStateOf(start) }; var br by rememberSaveable { mutableStateOf(2) }; var sug by remember { mutableStateOf<List<String>>(emptyList()) }
    val x = app.x; val info = app.oracle.info; val focus = LocalFocusManager.current; val rules = f === COMMANDER
    var only by rememberSaveable { mutableStateOf(false) }; var uSel by rememberSaveable { mutableStateOf(0) }; var unis by remember { mutableStateOf<Pair<String, List<Universe>>?>(null) }; var uErr by remember { mutableStateOf<String?>(null) }
    val none = tr("No encontré en qué colección salió ese comandante. Revisa el nombre en inglés.")
    // al elegir comandante se buscan las colecciones donde salió
    LaunchedEffect(only, cmd, picked) { uErr = null; if (!only || cmd.trim().length < 3 || unis?.first == keyOf(cmd)) return@LaunchedEffect; if (cmd != picked) delay(900)
        try { val k = keyOf(cmd); val l = app.oracle.universes(cmd.trim()); if (unis != null) uSel = 0; unis = k to l; if (l.isEmpty()) uErr = none } catch (e: CancellationException) { throw e } catch (e: Exception) { uErr = msg(e) } }
    var pop by remember { mutableStateOf(BuildCache.list) }
    LaunchedEffect(Unit) { if (pop == null) try { pop = app.oracle.commanders(); BuildCache.list = pop } catch (e: CancellationException) { throw e } catch (e: Exception) {} }
    val own = remember(x, info, pop, f) { val p = pop.orEmpty().associate { keyOf(it.name) to it.decks }; x.freeKeys().filter { info[it]?.let { i -> i.canLead(f) && i.legal(f).let { l -> l == Legal.Yes || l == Legal.Restricted } } == true }.sortedWith(compareByDescending<String> { p[it] ?: 0 }.thenBy { it }) }
    LaunchedEffect(cmd) { if (cmd.trim().length < 3 || cmd == picked) { sug = emptyList(); return@LaunchedEffect }; delay(300); val t = keyOf(cmd)
        sug = (own.map { x.nameOf(it) } + if (rules) pop.orEmpty().map { it.name } else emptyList()).distinct().filter { t in keyOf(it) }.take(6).ifEmpty { try { app.sf.autocomplete(cmd).take(6) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() } } }
    OutlinedTextField(cmd, { cmd = it }, Modifier.fillMaxWidth(), label = { Text(if (f.lead == Lead.Oath) tr("Planeswalker, en inglés") else tr("Comandante, en inglés")) }, singleLine = true, keyboardOptions = DoneKey)
    sug.forEach { s -> Text(s, Modifier.fillMaxWidth().clickable { picked = s; cmd = s }.padding(vertical = 10.dp), fontWeight = FontWeight.SemiBold) }
    if (own.isNotEmpty()) { Text(tr("Comandantes que ya tienes libres"), fontWeight = FontWeight.Bold); LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(own.take(40)) { k -> val n = x.nameOf(k); Column(Modifier.width(92.dp).clickable { picked = n; cmd = n }.then(if (keyOf(cmd) == k) Modifier.border(3.dp, Ink.acc, CardShape) else Modifier)) { CardPic(app.imageFor(n), n, Modifier.fillMaxWidth()); Text(n, fontSize = 12.sp, maxLines = 2, lineHeight = 15.sp, overflow = TextOverflow.Ellipsis) } } } }
    if (rules) { Text("Bracket", fontWeight = FontWeight.Bold)
        BRACKETS.forEachIndexed { i, (n, t) -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (br == i + 1) Ink.acc.copy(alpha = .16f) else Ink.surface).clickable { br = i + 1 }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(br == i + 1, null); Column(Modifier.padding(start = 12.dp)) { Text("${i + 1}. $n", fontWeight = FontWeight.Bold); Status(t) } } }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (only) Ink.acc.copy(alpha = .16f) else Ink.surface).toggleable(only, role = Role.Switch) { only = it }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(tr("Solo cartas de su misma colección"), fontWeight = FontWeight.Bold); Status(tr("Para Universes Beyond, como Marvel o Fallout. Usa las cartas que salieron en esa colección y en sus decks de Commander.")) }; Switch(only, null) }
        if (only && cmd.trim().length >= 3) { val l = unis?.takeIf { it.first == keyOf(cmd) }?.second
            if (uErr != null) Text(uErr!!, color = Ink.hot) else if (l == null) Status(tr("Buscando su colección…")) else if (l.size == 1) Status(tr("Colección: {0}", l[0].name), Ink.ok)
            else if (l.size > 1) { Text(tr("¿De cuál colección?"), fontWeight = FontWeight.Bold); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { l.forEachIndexed { i, u -> Pill(u.name, i == uSel) { uSel = i } } } } }
    }
    foot(cmd.isNotBlank()) {
        focus.clearFocus(); sug = emptyList(); step(tr("Buscando el comandante…")); app.oracle.load(listOf(cmd)); val c = app.oracle.info[keyOf(cmd)]
        if (c == null || c.miss) throw Exception(tr("No encontré esa carta. Escribe el nombre en inglés.")); if (!c.canLead(f)) throw Exception(tr("{0} no puede ser comandante.", c.n)); if (c.legal(f).let { it == Legal.Banned || it == Legal.No }) throw Exception(tr("{0} no es legal en {1}.", c.n, tr(f.id)))
        var u: Universe? = null; var pool: List<String>? = null
        if (only && rules) { step(tr("Buscando su colección…")); val k = keyOf(cmd); val l = unis?.takeIf { it.first == k }?.second ?: app.oracle.universes(c.n).also { uSel = 0; unis = k to it }
            u = l.getOrNull(uSel) ?: l.firstOrNull() ?: throw Exception(none); step(tr("Buscando las cartas de {0}…", u.name)); pool = app.oracle.pool(u, c.ci) }
        val purse = app.purse(budget); val fit = app.oracle.fit(c.n, app.x.freeKeys().map { app.nameOf(it) }, pool, f, cheapFor(purse.max)) { step(it) }; price(app, fit, purse, step)
        step(tr("Armando…")); val s = app.x; withContext(Dispatchers.Default) { buildDeck(br, s, fit, pool?.toSet(), u?.name ?: "", purse) }
    }
    Status(tr("Primero busca cartas que vayan con el tema de tu comandante, tuyas o no, y cuida tu presupuesto.") + if (rules) " " + tr("Respeta los Game Changers y el maná rápido de cada bracket, según las reglas del 14 de diciembre de 2026. No detecta combos: abre Análisis antes de jugar en brackets 1 a 3.") else ""); if (rules) TopDeckCredit()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.ColorForm(app: AppState, f: Fmt, budget: Budget, step: (String) -> Unit, foot: @Composable (Boolean, suspend () -> Proposal) -> Unit) {
    var cols by rememberSaveable { mutableStateOf("") }; var pace by rememberSaveable { mutableStateOf(Tempo.Mid) }; var theme by rememberSaveable { mutableStateOf("") }; var key by rememberSaveable { mutableStateOf("") }
    val x = app.x; val info = app.oracle.info; val limited = f.size == 40; val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Text(tr("Colores"), fontWeight = FontWeight.Bold); ColorPicker(cols, { if (it.length <= 3) cols = it }); Status(tr("Uno a tres. Con dos es más fácil que salga bien el maná.")) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Text(tr("Ritmo"), fontWeight = FontWeight.Bold); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Tempo.entries.forEach { p -> Pill(p.label, p == pace) { pace = p } } }; Status(pace.about) }
    val ths = remember(x, info, cols, f) { val k = x.freeKeys().filter { n -> info[n]?.let { i -> !i.miss && i.legal(f) == Legal.Yes && (cols.isEmpty() || i.ci.all { it in cols }) } == true }; deckThemes(k.map { info[it]!! to 1 }, 10) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Text(tr("Tema"), fontWeight = FontWeight.Bold); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(tr("El que mejor quede"), theme.isEmpty()) { theme = "" }; ths.forEach { t -> Pill(themeName(t).replaceFirstChar { it.uppercase() }, theme == t) { theme = t } } }; Status(tr("Son los temas que más se repiten en tus cartas libres de esos colores.")) }
    if (!limited) OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text(tr("Carta principal, en inglés (opcional)")) }, singleLine = true, keyboardOptions = DoneKey)
    foot(cols.isNotEmpty() || key.isNotBlank()) {
        focus.clearFocus(); var ci = cols; var kk: String? = null; var th = if (theme.isEmpty()) emptyList() else listOf(theme)
        if (key.isNotBlank() && !limited) { step(tr("Buscando la carta…")); app.oracle.load(listOf(key)); val c = app.oracle.info[keyOf(key)]; if (c == null || c.miss) throw Exception(tr("No encontré esa carta. Escribe el nombre en inglés.")); if (c.legal(f).let { it == Legal.Banned || it == Legal.No }) throw Exception(tr("{0} no es legal en {1}.", c.n, tr(f.id)))
            kk = keyOf(c.n); ci = "WUBRG".filter { it in ci || it in c.ci }; if (th.isEmpty()) th = mainThemes(c.themes + c.kinds.filter { c.cr && it != "Human" }.map { "t:$it" }, 3) }
        val free = app.x.freeKeys(); step(tr("Revisando tu colección…")); app.oracle.load(free.map { app.nameOf(it) })
        if (th.isEmpty()) th = deckThemes(free.mapNotNull { k -> app.oracle.info[k]?.takeIf { i -> !i.miss && i.legal(f) == Legal.Yes && i.ci.all { it in ci } }?.let { it to 1 } }, 2)
        val purse = app.purse(if (limited) Budget.Own else budget)
        val fit = if (limited) Fit("", Info("", ci), Profile(), emptyList(), emptyList(), app.oracle.info, f, emptyList(), th) else app.oracle.fitColors(ci, th, f, emptyList(), cheapFor(purse.max)) { step(it) }
        kk?.let { if (!purse.own) app.priceAll(listOf(it)) }; price(app, fit, purse, step); step(tr("Armando…")); val s = app.x
        val name = (th.firstOrNull()?.let { themeName(it).replaceFirstChar { c -> c.uppercase() } + " " } ?: "") + tr(f.id); withContext(Dispatchers.Default) { buildSixty(name, pace, s, fit, purse, kk) }
    }
    if (limited) Status(tr("Usa solo tus cartas libres, como si fueran las de tus sobres."))
}

/* ---------- comandantes que aprovechan lo que tienes ---------- */
private object LeadCache { var sig = ""; var spin = 0; var cands: List<String> = emptyList(); var list: List<LeadIdea>? = null }

@Composable
fun LeadIdeas(app: AppState, nav: Nav) {
    val x = app.x; val sig = remember(x) { x.freeKeys().joinToString("|") + "§" + x.decks.size }
    var spin by remember { mutableStateOf(LeadCache.spin) }; var own by rememberSaveable { mutableStateOf(false) }; var list by remember { mutableStateOf(LeadCache.list.takeIf { LeadCache.sig == sig }) }; var step by remember { mutableStateOf(tr("Revisando tu colección…")) }; var err by remember { mutableStateOf<String?>(null) }; var tries by remember { mutableStateOf(0) }
    LaunchedEffect(sig, spin, tries) {
        if (list != null && LeadCache.sig == sig && LeadCache.spin == spin) return@LaunchedEffect; err = null
        try { val s = app.x
            app.oracle.load(s.freeKeys().map { s.nameOf(it) }) { a, b -> step = tr("Revisando tu colección: {0} de {1} cartas…", a, b) }
            val info0 = app.oracle.info; val th = withContext(Dispatchers.Default) { freeThemes(s, info0, 10) }; val from = (spin * 3) % maxOf(1, th.size); val some = (th.drop(from) + th.take(from)).take(5)
            var c = if (LeadCache.sig == sig) LeadCache.cands else emptyList()
            var bad: ScryfallError? = null
            some.forEach { t -> step = tr("Buscando comandantes de {0}…", themeName(t)); try { c = (c + app.oracle.leaders(t) { l -> l.forEach { k -> app.remember(k); app.names[keyOf(k.name)] = k.name } }).distinct() } catch (e: ScryfallError) { bad = e } }
            if (c.isEmpty()) bad?.let { throw it }
            val pre = app.oracle.preconsOrNone(); val mine = s.freeKeys().filter { app.oracle.info[it]?.cmd == true }; val info = app.oracle.info
            val r = withContext(Dispatchers.Default) { leadIdeas(s, info, c, pre, spin).filter { !it.own } + leadIdeas(s, info, mine, pre, spin) }
            LeadCache.sig = sig; LeadCache.spin = spin; LeadCache.cands = c; LeadCache.list = r; list = r
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err = msg(e) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Head(tr("Comandantes para tus cartas libres"), tr("Según el tema de tus cartas, no solo las que más se repiten. Las que te sobraron de un mazo oficial cuentan menos."))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(tr("No los tengo"), !own) { own = false }; Pill(tr("Ya los tengo"), own) { own = true } }
        val l = list?.filter { it.own == own }
        when { err != null -> { Text(err!!, color = Ink.hot); Secondary(tr("Reintentar")) { tries++ } }; l == null -> Loading(step); l.isEmpty() -> Status(if (own) tr("Ninguno de tus comandantes libres se junta bien con tus cartas libres.") else tr("Agrega más cartas a tu colección para poder darte ideas.")) }
        l?.forEach { i -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ink.surface).clickable(role = Role.Button) { nav.go(Route.Build(i.n)) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CardPic(app.imageFor(i.n), i.n, Modifier.width(64.dp).clickable { nav.go(Route.CardView(i.k)) })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { Text(i.n, fontWeight = FontWeight.Bold); Status(i.themes.take(3).joinToString(" · ") { themeName(it) }, Ink.acc)
                Status(tr("{0} van con él: {1}…", plural(i.good.size, tr("carta libre"), tr("cartas libres")), i.good.take(3).joinToString { app.nameOf(it) })); if (!i.own) app.mxn(app.oneUsd(i.k))?.let { Status(it) } } } }
        if (l != null) Secondary(tr("Ver otras ideas"), Modifier.fillMaxWidth()) { list = null; spin++ }
    }
}
