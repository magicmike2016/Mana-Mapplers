package com.mazoteca.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*
import kotlinx.coroutines.*
import kotlin.math.roundToInt

private fun msg(e: Exception) = if (e is ScryfallError) e.message!! else e.message?.takeIf { it.isNotBlank() && !it.startsWith("HTTP") && "Exception" !in it && !it.contains("http", true) } ?: tr("No se pudo consultar. Revisa tu internet e intenta de nuevo.")
fun slug(n: String) = keyOf(n).replace(Regex("['’.,!?\"]"), "").replace(Regex("[^a-z0-9]+"), "-").trim('-')
fun edhrec(n: String) = "https://edhrec.com/average-decks/" + slug(n)
fun dec(v: Double, d: Int): String { val p = if (d == 1) 10 else 100; val r = (v * p).roundToInt(); return "${r / p}." + (r % p).toString().padStart(d, '0') }

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.surface).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
@Composable
private fun Head(t: String, sub: String? = null) = Column(Modifier.padding(top = 10.dp)) { Text(t, fontSize = 18.sp, fontWeight = FontWeight.Bold); sub?.let { Status(it) } }
@Composable
private fun Loading(t: String) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = Ink.acc, trackColor = Ink.surface); Status(t) }
@Composable
fun TopDeckCredit() { val u = LocalUriHandler.current; Text("Data provided by TopDeck.gg", Modifier.clickable { u.openUri("https://topdeck.gg") }.padding(vertical = 6.dp), color = Ink.acc, fontSize = 13.sp) }
@Composable
private fun Link(t: String, url: String) { val u = LocalUriHandler.current; TextButton(onClick = { u.openUri(url) }) { Text(t) } }
@Composable
fun CardLinks(app: AppState, nav: Nav, names: List<String>) = @OptIn(ExperimentalLayoutApi::class) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    val refs = names.map { CardRef(keyOf(it.replace(Regex(" \\(\\d+\\)$"), ""))) }
    names.forEachIndexed { i, n -> Text(n, Modifier.clip(RoundedCornerShape(8.dp)).clickable { app.names[refs[i].key] = n.replace(Regex(" \\(\\d+\\)$"), ""); nav.go(Route.CardView(refs[i].key, list = refs, start = i)) }.background(Ink.chip).padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 14.sp) }
}

/* ---------- reglas ---------- */
@Composable
fun RulesPanel(app: AppState, nav: Nav, d: Deck) {
    var err by remember { mutableStateOf(false) }; var tries by remember { mutableStateOf(0) }
    LaunchedEffect(d.cards.map { it.n }.toSet(), tries) { err = false; try { app.oracle.load(d.cards.map { it.n }) } catch (e: CancellationException) { throw e } catch (e: Exception) { err = true } }
    val r = remember(d, app.x, app.oracle.info) { commanderRules(d, app.x, app.oracle.info) }
    var open by rememberSaveable { mutableStateOf(true) }
    if (d.main().isEmpty()) return
    Panel {
        if (r.issues.isEmpty()) { if (r.pending) Status(if (err) tr("No se pudieron revisar las reglas sin internet.") else tr("Revisando las reglas de Commander…")) else Text(tr("✓ Cumple las reglas de Commander"), color = Ink.ok, fontWeight = FontWeight.Bold) }
        else {
            Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
                Text(tr("⚠ No cumple las reglas de Commander"), Modifier.weight(1f), color = Ink.hot, fontWeight = FontWeight.Bold)
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (open) tr("Ocultar detalles") else tr("Ver detalles"), tint = Ink.mut)
            }
            if (!open) Status(r.issues[0].text + if (r.issues.size > 1) tr(" Y {0} más.", r.issues.size - 1) else "")
            else r.issues.forEach { i -> Text("• " + i.text, fontSize = 14.sp); if (i.cards.isNotEmpty()) CardLinks(app, nav, i.cards) }
            if (r.pending) Status(if (err) tr("Faltan cartas por revisar: no hay conexión.") else tr("Sigo revisando el resto de las cartas…"))
        }
        if (err) TextButton(onClick = { tries++ }) { Text(tr("Reintentar")) }
    }
}

@Composable
fun CommanderPickScreen(app: AppState, nav: Nav, id: String) {
    val d = app.store.decks[id] ?: run { LaunchedEffect(Unit) { nav.back() }; return }
    val list = d.cards.filter { it.s != "S" }.filter { c -> app.oracle.info[keyOf(c.n)].let { c.s == "C" || it == null || it.miss || it.cmd || it.bg } }.filter { keyOf(it.n) !in BASIC }.sortedWith(compareByDescending<DeckCard> { it.s == "C" }.thenBy { it.n })
    Column(Modifier.fillMaxSize()) {
        Bar(tr("Elegir comandante"), nav.back)
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 30.dp)) {
            item { Status(tr("Toca la carta que es tu comandante. Si usas dos (Partner o Background), toca las dos.")); if (list.isEmpty()) Text(tr("No hay criaturas legendarias en la lista. Agrégala desde + Agregar cartas."), Modifier.padding(top = 12.dp)) }
            items(list) { c ->
                Row(Modifier.fillMaxWidth().clickable { app.change(if (c.s == "C") tr("{0} ya no es comandante.", c.n) else tr("{0}: ahora es comandante.", c.n)) { if (c.s == "C") it.moveInDeck(id, c.n, "C", "", c.q) else it.setCommander(id, c.n) } }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CardPic(app.imageFor(c.n), c.n, Modifier.width(46.dp)); Text(c.n, Modifier.weight(1f).padding(horizontal = 12.dp), fontWeight = FontWeight.SemiBold); Checkbox(c.s == "C", null)
                }
            }
        }
    }
}

/* ---------- lista que todavía no es tuya ---------- */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProposalScreen(app: AppState, nav: Nav, p: Proposal) {
    val x = app.x; val d = remember(p) { p.deck() }; val m = remember(p, x) { x.match(needOf(d)) }; val total = p.cards.sumOf { it.q }
    LaunchedEffect(p) { p.cards.forEach { app.names[keyOf(it.n)] = it.n }; app.refreshPrices(p.cards.map { Card(it.n) }) }
    fun save(build: Boolean) { val id = newId(); app.change(tr("{0}: guardado en tus decks.", p.name)) { it.addProposal(p, id) }; nav.tab(Tab.Decks); nav.go(Route.DeckView(id, build)) }
    val rows = d.cards.map { c -> val k = keyOf(c.n); if (x.free(k) >= c.q) Triple(0, c, tr("Libre")) else x.used[k]?.let { u -> Triple(1, c, tr("En ") + u.joinToString { it.deck.name }) } ?: Triple(2, c, if ((x.own[k] ?: 0) > 0) tr("Te faltan copias") else tr("No la tienes")) }
        .sortedWith(compareByDescending<Triple<Int, DeckCard, String>> { it.second.s == "C" }.thenBy { it.first }.thenBy { it.second.n })
    val refs = rows.map { CardRef(keyOf(it.second.n)) }
    Column(Modifier.fillMaxSize()) {
        Bar(p.name, nav.back)
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 30.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Status(p.from)
                    Text(tr("{0} libres, {1} en otros decks y {2} que no tienes, de {3}.", m.free, m.busy, m.miss, m.total), fontWeight = FontWeight.Bold)
                    if (p.fmt == "Commander" && total != 100) Status(tr("La lista tiene {0}; Commander pide 100.", plural(total, tr("carta"), tr("cartas"))), Ink.hot)
                    app.valueOf(d.main())?.let { (v, b) -> Text(tr("Vale {0}", money(v)) + if (b > .5) tr(" · Por comprar {0}", money(b)) else tr(" · Ya tienes todas")) }
                    if (p.note.isNotEmpty()) Status(p.note)
                    if (x.decks.any { it.name.equals(p.name, true) }) Status(tr("Ya tienes un deck con este nombre. Se guardará como otro."), Ink.hot)
                    Primary(tr("Pasar a mis decks"), Modifier.fillMaxWidth()) { save(false) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Secondary(tr("Pasar y armar"), Modifier.weight(1f)) { save(true) }; Secondary(tr("Análisis"), Modifier.weight(1f)) { nav.go(Route.Analysis(p)) } }
                    FlowRow { TextButton(onClick = { shareText(p.name, shareLink(d)) }) { Text(tr("Compartir enlace")) }; TextButton(onClick = { shareText(p.name, deckText(d)) }) { Text(tr("Compartir texto")) }
                        p.cards.firstOrNull { it.s == "C" }?.let { Link(tr("Lista en EDHREC"), edhrec(it.n)) }; if (p.url.startsWith("https://")) Link(tr("Fuente de la lista"), p.url) }
                    if (p.credit) TopDeckCredit()
                }
            }
            itemsIndexed(rows) { i, (o, c, t) ->
                val k = keyOf(c.n); val tag = if (c.s == "C") tr(" · comandante") else if (c.s == "S") tr(" · posibles") else if (k in p.must) tr(" · imprescindible") else if (k in p.sug) tr(" · sugerida") else ""
                Row(Modifier.fillMaxWidth().clickable { nav.go(Route.CardView(k, list = refs, start = i)) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${c.q}", Modifier.width(28.dp), color = Ink.mut); Column(Modifier.weight(1f)) { Text(c.n, fontWeight = FontWeight.SemiBold); Status(t + tag, if (o == 0) Ink.ok else if (o == 1) Ink.hot else Ink.mut) }; app.mxn(app.oneUsd(k))?.let { Status(it) }
                }
                HorizontalDivider(color = Ink.line)
            }
        }
    }
}

/* ---------- análisis ---------- */
class AnalysisModel(private val app: AppState, private val id: String?, private val p: Proposal?) {
    private var run: Job? = null
    /** Las cartas que ya se analizaron; si el deck cambia se vuelve a revisar. */
    private var seen: List<DeckCard>? = null
    fun ensure() { if (seen != deck?.cards) start() }
    val deck get() = if (id != null) app.store.decks[id] else p?.deck()
    var busy by mutableStateOf(true); var err by mutableStateOf<String?>(null)
    var sb by mutableStateOf<SbResult?>(null); var sbErr by mutableStateOf<String?>(null)
    var useCol by mutableStateOf(true); var swaps by mutableStateOf<Swaps?>(null); var optErr by mutableStateOf<String?>(null); private var job: Job? = null
    fun start() { run?.cancel(); job?.cancel(); seen = deck?.cards; run = app.scope.launch {
        busy = true; err = null; sb = null; sbErr = null; val d = deck ?: return@launch
        try { app.oracle.load(d.cards.map { it.n }) } catch (e: CancellationException) { throw e } catch (e: Exception) { err = msg(e); busy = false; return@launch }
        busy = false
        launch { try { sb = app.oracle.combos(d) } catch (e: CancellationException) { throw e } catch (e: Exception) { sbErr = msg(e) } }
        if (id != null && d.fmt == "Commander") compare()
    } }
    fun compare() { job?.cancel(); swaps = null; optErr = null; job = app.scope.launch {
        val d = deck ?: return@launch
        try {
            val cmd = d.cards.firstOrNull { it.s == "C" } ?: throw Exception(tr("Elige al comandante del deck para poder comparar cartas."))
            val cand = swapCandidates(d, app.x, useCol); val f = app.oracle.fit(cmd.n, cand.map { app.nameOf(it) } + d.main().map { it.n }); val x = app.x
            swaps = withContext(Dispatchers.Default) { swapsFor(d, x, f, cand) }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { optErr = msg(e) }
    } }
    fun swap(s: Swap) { val i = id ?: return; app.change(tr("{0} entra; {1} pasa a posibles cartas.", s.inName, s.outName)) { it.swap(i, s.out, s.inName) }; seen = deck?.cards; swaps = swaps?.let { w -> w.copy(list = w.list.filter { it.out != s.out && it.into != s.into }) } }
}
private val SBTAG get() = mapOf("R" to "Ruthless", "S" to "Spicy", "P" to "Powerful", "O" to "Oddball", "C" to "Core", "E" to "Exhibition", "B" to tr("con cartas prohibidas"))

@Composable
fun AnalysisScreen(app: AppState, nav: Nav, r: Route.Analysis) {
    val m = remember(r) { r.model as? AnalysisModel ?: AnalysisModel(app, null, r.p).also { r.model = it } }
    Column(Modifier.fillMaxSize()) { Bar(tr("Análisis: {0}", r.p.name), nav.back); AnalysisBody(app, nav, m, false) }
}

/** Se usa como pantalla (listas por guardar) y como pestaña de tus decks ([own]). */
@Composable
fun AnalysisBody(app: AppState, nav: Nav, m: AnalysisModel, own: Boolean) {
    val d = m.deck ?: return; val info = app.oracle.info
    LaunchedEffect(m, d.cards) { m.ensure() }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (m.err != null) { Text(m.err!!, color = Ink.hot); Secondary(tr("Reintentar")) { m.start() }; return@Column }
            if (m.busy) { Loading(tr("Revisando las cartas…")); return@Column }
            val n = remember(d, info) { numbersOf(d, info) }; val b = remember(d, info, m.sb) { bracketOf(d.main(), info, m.sb) }
            Status("${plural(n.total, tr("carta"), tr("cartas"))}" + (d.cards.firstOrNull { it.s == "C" }?.let { tr(" · Comandante: {0}", it.n) } ?: ""))
            if (d.fmt == "Commander" && n.total != 100) Status(tr("Commander pide 100 cartas."), Ink.hot)
            Panel { Status(tr("Bracket estimado")); Text(b.label, fontSize = 20.sp, fontWeight = FontWeight.Black); Status(b.why + if (m.sb == null) (if (m.sbErr == null) tr(" Revisando combos…") else tr(" Sin datos de combos: revísalos tú.")) else ""); if (b.gc.isNotEmpty()) { Status("Game Changers:"); CardLinks(app, nav, b.gc) } }
            Head("Combos", tr("Según Commander Spellbook"))
            val cs = m.sb?.combos.orEmpty().filter { it.relevant || it.borderlineRelevant || it.definitelyTwoCard || it.arguablyTwoCard }.sortedWith(compareByDescending<SbCombo> { it.definitelyTwoCard }.thenBy { it.names.size })
            when { m.sbErr != null -> Status(m.sbErr!!); m.sb == null -> Loading(tr("Buscando combos…")); cs.isEmpty() -> Text(tr("No encontramos combos conocidos en este deck."), color = Ink.ok) }
            cs.take(12).forEach { c -> Panel { if (c.definitelyTwoCard) Status(tr("Dos cartas"), Ink.hot) else if (c.arguablyTwoCard) Status(tr("Casi de dos cartas")); CardLinks(app, nav, c.names)
                val pr = c.combo?.produces.orEmpty().mapNotNull { it.feature?.name?.ifEmpty { null } }.take(3); if (pr.isNotEmpty()) Status(tr("Logra: ") + pr.joinToString()); c.combo?.id?.let { Link(tr("Cómo funciona"), "https://commanderspellbook.com/combo/$it/") } } }
            if (cs.size > 12) Status(tr("Y {0} más.", cs.size - 12))
            m.sb?.bracketTag?.let { Status(tr("Commander Spellbook etiqueta el deck como {0}.", SBTAG[it] ?: it)) }
            if (own && d.fmt == "Commander") {
                Head(tr("Mejora tu deck"), tr("Con tus posibles cartas y tu colección"))
                Row(verticalAlignment = Alignment.CenterVertically) { Text(tr("Incluir cartas libres de mi colección"), Modifier.weight(1f)); Switch(m.useCol, { m.useCol = it; m.compare() }) }
                val s = m.swaps
                when { m.optErr != null -> { Text(m.optErr!!, color = Ink.hot); if (d.cards.none { it.s == "C" }) Secondary(tr("Elegir comandante")) { nav.go(Route.CommanderPick(d.id)) } else Secondary(tr("Reintentar")) { m.compare() } }
                    s == null -> Loading(tr("Comparando tus cartas…"))
                    s.checked == 0 -> Status(tr("Agrega cartas a Posibles cartas en el deck") + (if (m.useCol) "" else tr(" o activa la opción de arriba")) + tr(" y aquí te digo cuáles conviene meter."))
                    s.list.isEmpty() -> Text(tr("No hay más cambios que mejoren claramente lo que ya tienes."), color = Ink.ok) }
                s?.list?.forEach { w -> Panel {
                    Status(tr("Saca"), Ink.hot); CardLinks(app, nav, listOf(w.outName)); Status(w.whyOut); Status(tr("Mete"), Ink.ok); CardLinks(app, nav, listOf(w.inName)); Status(w.whyIn + if (w.side) tr("; de tus posibles cartas") else tr("; libre en tu colección"))
                    Secondary(tr("Hacer el cambio")) { m.swap(w) } } }
                if (s != null && s.list.isNotEmpty()) Status(tr("Comparo qué tanto se juega cada carta con este comandante{0}, su popularidad y lo que le falta al deck. La que sale se queda en Posibles cartas.", if (s.decks > 0) tr(" en {0}", plural(s.decks, tr("deck de torneo"), tr("decks de torneo"))) else ""))
                if (s != null && s.decks > 0) TopDeckCredit()
            }
            Head(tr("Curva de maná"), tr("Sin tierras ni comandante. Promedio {0}", dec(n.avg, 2)))
            val mx = maxOf(1, n.curve.max())
            Row(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = tr("Curva de maná: ") + n.curve.mapIndexed { i, v -> "${if (i == 7) tr("7 o más") else "$i"}: ${v}" }.joinToString() }, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                n.curve.forEachIndexed { i, v -> Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Status(if (v > 0) "$v" else ""); Box(Modifier.fillMaxWidth().height((100f * v / mx).dp).clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)).background(Ink.acc)); Status(if (i == 7) "7+" else "$i") } }
            }
            Head(tr("Lo básico de un deck"))
            Panel { n.gauges.forEach { g -> Row { Text(g.label, Modifier.weight(1f)); Text("${g.n}", color = if (g.low || g.high) Ink.hot else Ink.ok, fontWeight = FontWeight.Bold) } } }
            val tips = n.gauges.filter { it.low || it.high }.map { tr("{0} en {1} ({2}). {3}", if (it.low) tr("Poco") else tr("Demasiado"), it.label.lowercase(), it.n, it.tip) } + if (n.avg > 3.6) listOf(tr("Curva alta (promedio {0}). Más cartas baratas te ayudan a jugar desde los primeros turnos.", dec(n.avg, 1))) else emptyList()
            if (tips.isEmpty()) Text(tr("Va bien balanceado en lo básico."), color = Ink.ok) else tips.forEach { Text("• $it", fontSize = 14.sp) }
            Status(tr("El conteo de ramp, robo y removal se hace leyendo el texto de cada carta; puede fallar en cartas raras."))
            Head(tr("Tipos de carta")); Panel { n.types.forEach { (l, v) -> Row { Text(l, Modifier.weight(1f)); Text("$v", fontWeight = FontWeight.Bold) } } }
            if (n.colors.isNotEmpty()) { Head(tr("Colores"), tr("Cartas que piden cada color")); Row(Modifier.fillMaxWidth().height(18.dp).clip(CircleShape)) { n.colors.forEach { (c, v) -> Box(Modifier.weight(v.toFloat()).fillMaxHeight().background(PIPS[c] ?: Ink.mut)) } }; Status(n.colors.joinToString(" · ") { (c, v) -> "${COLOR_NAMES[c]?.replaceFirstChar { it.uppercase() }} $v" }) }
            if (n.missing > 0) Status(tr("{0} en Scryfall y no se cuentan.", plural(n.missing, tr("carta no se encontró"), tr("cartas no se encontraron"))))
            Spacer(Modifier.height(30.dp))
        }
}

/* ---------- ideas para completar un deck ---------- */
class IdeasModel(private val app: AppState, private val id: String) {
    var started = false; var res by mutableStateOf<Ideas?>(null); var err by mutableStateOf<String?>(null); var step by mutableStateOf(tr("Buscando ideas…"))
    fun start() { err = null; res = null; app.scope.launch { try {
        val d = app.store.decks[id] ?: return@launch; val cmd = d.cards.firstOrNull { it.s == "C" } ?: throw Exception(tr("Este deck no tiene comandante marcado."))
        val f = app.oracle.fit(cmd.n, app.x.freeKeys().map { app.nameOf(it) }) { step = it }; val x = app.x
        res = withContext(Dispatchers.Default) { ideasFor(d, x, f) }; app.refreshPrices((res!!.own + res!!.buy).map { Card(it.n) })
    } catch (e: CancellationException) { throw e } catch (e: Exception) { err = msg(e) } } }
    fun add(i: Idea) { app.change(tr("{0}: agregada a {1}.", i.n, app.store.decks[id]?.name)) { it.addToDeck(id, i.n, 1) }; res = res?.let { r -> r.copy(own = r.own - i, buy = r.buy - i) } }
}
@Composable
fun DeckIdeasScreen(app: AppState, nav: Nav, r: Route.DeckIdeas) {
    val m = remember(r) { r.model as? IdeasModel ?: IdeasModel(app, r.id).also { r.model = it } }; LaunchedEffect(m) { if (!m.started) { m.started = true; m.start() } }; val d = app.store.decks[r.id] ?: run { LaunchedEffect(Unit) { nav.back() }; return }
    val s = app.x.stat(d); val lack = if (d.built) s.total - s.have else s.busy + s.miss; val res = m.res
    fun LazyGridScope.section(t: String, l: List<Idea>, buy: Boolean, none: String) {
        item(span = { GridItemSpan(maxLineSpan) }) { Column { SectionTitle("$t · ${l.size}"); if (l.isEmpty()) Status(none) } }
        itemsIndexed(l) { n, i -> Column { CardPic(app.imageFor(i.n), i.n, Modifier.fillMaxWidth().clickable { nav.go(Route.CardView(i.k, list = l.map { CardRef(it.k) }, start = n)) }); Text(i.n, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(i.why, color = Ink.mut, fontSize = 12.sp, lineHeight = 15.sp, minLines = 2, maxLines = 2); if (buy) app.mxn(app.oneUsd(i.k))?.let { Status(it) }
            OutlinedButton(onClick = { m.add(i) }, contentPadding = PaddingValues(6.dp), modifier = Modifier.fillMaxWidth().semantics { contentDescription = tr("Agregar {0}", i.n) }) { Text(tr("+ Agregar"), fontSize = 13.sp) } } }
    }
    Column(Modifier.fillMaxSize()) {
        Bar(tr("Ideas para {0}", d.name), nav.back)
        LazyVerticalGrid(GridCells.Adaptive(108.dp), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 30.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Status((if (lack > 0) tr("Le {0}. ", if (lack == 1) tr("falta 1 carta") else tr("faltan {0} cartas", lack)) else "") + tr("Cartas que van con tu comandante y aún no están en la lista."))
                if (m.err != null) { Text(m.err!!, color = Ink.hot); if (d.cards.none { it.s == "C" }) Secondary(tr("Elegir comandante")) { nav.go(Route.CommanderPick(d.id)) }; Secondary(tr("Reintentar")) { m.start() } } else if (res == null) Loading(m.step) } }
            if (res != null) { section(tr("Ya las tienes libres"), res.own, false, tr("No tienes cartas libres que vayan con este comandante.")); section(tr("Para conseguir"), res.buy, true, tr("Sin sugerencias por ahora."))
                item(span = { GridItemSpan(maxLineSpan) }) { Column { Status(tr("Basado en {0}mazos oficiales y popularidad en Scryfall.", if (res.decks > 0) plural(res.decks, tr("deck de torneo"), tr("decks de torneo")) + ", " else "")); if (res.decks > 0) TopDeckCredit() } } }
        }
    }
}

/* ---------- ideas de comandantes ---------- */
@Composable
private fun TopRows(app: AppState, nav: Nav, rows: List<TopRow>, card: Boolean) {
    var busy by remember { mutableStateOf<String?>(null) }; var err by remember { mutableStateOf<String?>(null) }; val sc = rememberCoroutineScope()
    err?.let { Text(it, color = Ink.hot) }
    rows.forEach { t -> val w = t.win_rate
        Row(Modifier.fillMaxWidth().clickable(enabled = busy == null && t.best_deck != null) { busy = t.commander; err = null; sc.launch { try {
            val k = app.oracle.deck(t.best_deck!!); if (k.cards.isEmpty()) throw Exception()
            nav.go(Route.View(Proposal(k.commander.split(" + ").joinToString(" y ") { it.split(",")[0] }, k.cards.map { DeckCard(it.n, it.q, if (it.s == "C") "C" else "") }, tr("{0}. {1}, {2}. {3} ganadas, {4} perdidas, {5} empatadas.", k.commander, k.event ?: "", k.date ?: "", k.wins ?: 0, k.losses ?: 0, k.draws ?: 0), url = k.url?.takeIf { it.startsWith("https://topdeck.gg/") } ?: "", credit = true)))
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err = tr("No se pudo abrir el deck. Intenta de nuevo.") }; busy = null } }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(t.commander, fontWeight = FontWeight.SemiBold); if (t.has_commander == true) Status(tr("Tienes libre al comandante"), Ink.ok)
                Status((if (card) tr("La usa en {0} de {1} ({2}%)", t.decks, plural(t.decks_total, tr("deck"), tr("decks")), if (t.decks_total > 0) 100 * t.decks / t.decks_total else 0) else plural(t.decks, tr("deck de torneo"), tr("decks de torneo"))) + if (w != null && t.decks >= 5) tr(". Gana {0}% de sus partidas", w.roundToInt()) else "") }
            if (busy == t.commander) CircularProgressIndicator(Modifier.size(22.dp), color = Ink.acc) else Column(horizontalAlignment = Alignment.End) { Text("${t.best_free ?: 0}", color = Ink.ok, fontWeight = FontWeight.Bold); Status(tr("libres")) }
        }
        HorizontalDivider(color = Ink.line) }
}
/** Se conserva mientras la app está abierta, para no consultar cada vez. */
private object IdeasCache { var sig = ""; var rows: List<TopRow>? = null; var info: DataStatus? = null }

@Composable
fun IdeasScreen(app: AppState, nav: Nav) {
    val x = app.x; val free = remember(x) { x.freeKeys() }; val sig = free.joinToString("|")
    var rows by remember { mutableStateOf(IdeasCache.rows.takeIf { IdeasCache.sig == sig }) }; var err by remember { mutableStateOf(false) }; var tries by remember { mutableStateOf(0) }
    var pre by remember { mutableStateOf<List<PreDeck>?>(null) }; var preErr by remember { mutableStateOf<String?>(null) }
    var q by rememberSaveable { mutableStateOf("") }; var card by rememberSaveable { mutableStateOf("") }; var n by rememberSaveable { mutableStateOf(20) }
    LaunchedEffect(sig, tries) { if (free.isEmpty() || rows != null && IdeasCache.sig == sig) return@LaunchedEffect; rows = null; err = false; try { val r = app.oracle.top(free); IdeasCache.info = IdeasCache.info ?: app.oracle.status(); IdeasCache.rows = r; IdeasCache.sig = sig; rows = r } catch (e: CancellationException) { throw e } catch (e: Exception) { err = true } }
    LaunchedEffect(tries) { if (pre == null) try { pre = app.oracle.precons(); preErr = null } catch (e: CancellationException) { throw e } catch (e: Exception) { preErr = msg(e) } }
    val list = remember(pre, x, q) { val t = keyOf(q); pre.orEmpty().filter { d -> t.isEmpty() || t in d.txt || d.need.keys.any { t in it } }.map { it to x.match(it.need) }.sortedWith(compareByDescending<Pair<PreDeck, Match>> { it.second.free.toDouble() / maxOf(1, it.second.total) }.thenByDescending { it.first.d }) }
    Column(Modifier.fillMaxSize()) {
        Bar(tr("Ideas de Commander"), nav.back)
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 30.dp)) {
            item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Primary(tr("Arma tu mazo con un comandante"), Modifier.fillMaxWidth()) { nav.go(Route.Build) }
                Head(tr("Top de torneos con tus cartas libres"), tr("Para comparar se envían al servidor los nombres de tus cartas libres; no se guardan."))
                when { free.isEmpty() -> Status(tr("Agrega cartas a tu colección para ver qué comandantes puedes armar.")); err -> { Text(tr("No se pudo consultar el top."), color = Ink.hot); Secondary(tr("Reintentar")) { tries++ } }; rows == null -> Loading(tr("Comparando con los decks de torneo…")); rows!!.isEmpty() -> Status(tr("Ningún deck de torneo coincide con tus cartas libres todavía.")) }
                rows?.let { TopRows(app, nav, it, false); IdeasCache.info?.let { i -> if ((i.decks ?: 0) > 0) Status(tr("{0} decks, del {1} al {2}.", i.decks, i.from, i.to)) }; TopDeckCredit() }
                Head(tr("¿Qué comandantes usan una carta?"))
                OutlinedTextField(card, { card = it }, Modifier.fillMaxWidth(), label = { Text(tr("Carta, en inglés")) }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { if (card.isNotBlank()) nav.go(Route.TopFor(card.trim())) }), trailingIcon = { IconButton(onClick = { if (card.isNotBlank()) nav.go(Route.TopFor(card.trim())) }) { Icon(Icons.Default.Search, tr("Buscar comandantes")) } })
                Head(tr("Decks oficiales que más se parecen a lo que tienes"), tr("Como salieron de la caja. Revisa las cartas prohibidas actuales antes de jugar."))
                OutlinedTextField(q, { q = it; n = 20 }, Modifier.fillMaxWidth(), label = { Text(tr("Buscar por carta, comandante o deck")) }, singleLine = true, keyboardOptions = DoneKey)
                if (preErr != null) { Text(preErr!!, color = Ink.hot); Secondary(tr("Reintentar")) { tries++ } } else if (pre == null) Loading(tr("Cargando listas…")) else if (list.isEmpty()) Status(tr("Ningún deck oficial coincide. Prueba con el nombre en inglés."))
            } }
            items(list.take(n), key = { it.first.n + it.first.s }) { (d, m) ->
                Column(Modifier.fillMaxWidth().clickable { nav.go(Route.View(Proposal(d.n, d.cards, "${d.m.joinToString(" y ")}. ${d.s}, ${d.d.take(4)}", url = d.u))) }.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row { Column(Modifier.weight(1f)) { Text(d.n, fontWeight = FontWeight.SemiBold); Status("${d.m.joinToString(" y ")}. ${d.s}, ${d.d.take(4)}") }; Text(tr("{0} de {1}", m.free, m.total), color = if (m.free > 0) Ink.ok else Ink.mut, fontWeight = FontWeight.Bold) }
                    LinearProgressIndicator({ m.free.toFloat() / maxOf(1, m.total) }, Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), color = Ink.acc, trackColor = Ink.surface)
                }
                HorizontalDivider(color = Ink.line)
            }
            if (list.size > n) item { Secondary(tr("Mostrar más ({0})", list.size - n), Modifier.padding(top = 12.dp)) { n += 40 } }
        }
    }
}

@Composable
fun TopForScreen(app: AppState, nav: Nav, r: Route.TopFor) {
    val k = keyOf(r.card); var rows by remember(r) { mutableStateOf(r.rows) }; var err by remember { mutableStateOf(false) }; var tries by remember { mutableStateOf(0) }
    LaunchedEffect(tries) { if (rows != null || k in BASIC) return@LaunchedEffect; err = false; try { rows = app.oracle.top(app.x.freeKeys(), k, 20); r.rows = rows } catch (e: CancellationException) { throw e } catch (e: Exception) { err = true } }
    Column(Modifier.fillMaxSize()) {
        Bar(tr("Comandantes con esta carta"), nav.back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(app.nameOf(k).let { if (it == k) r.card else it }, fontSize = 20.sp, fontWeight = FontWeight.Bold); Status(tr("En decks de torneo recientes. “Libres” son las cartas que ya tienes disponibles del deck que más se te parece."))
            when { k in BASIC -> Text(tr("Las tierras básicas las usa casi cualquier deck. Prueba con otra carta.")); err -> { Text(tr("No se pudo consultar."), color = Ink.hot); Secondary(tr("Reintentar")) { tries++ } }; rows == null -> Loading(tr("Buscando…"))
                rows!!.isEmpty() -> { Text(tr("Ningún deck de torneo guardado usa esta carta. Puede ser más casual.")); Link(tr("Buscarla en EDHREC"), "https://edhrec.com/cards/" + slug(r.card)) } else -> { TopRows(app, nav, rows!!, true); TopDeckCredit() } }
            Spacer(Modifier.height(30.dp))
        }
    }
}

/* ---------- arma tu mazo ---------- */
private object BuildCache { var list: List<CmdName>? = null }
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuildScreen(app: AppState, nav: Nav) {
    var cmd by rememberSaveable { mutableStateOf("") }; var br by rememberSaveable { mutableStateOf(2) }; var busy by remember { mutableStateOf(false) }; var step by remember { mutableStateOf("") }; var err by remember { mutableStateOf<String?>(null) }; var check by remember { mutableStateOf<String?>(null) }
    var sug by remember { mutableStateOf<List<String>>(emptyList()) }; var picked by rememberSaveable { mutableStateOf("") }
    val sc = rememberCoroutineScope(); val x = app.x; val info = app.oracle.info; val focus = LocalFocusManager.current
    var only by rememberSaveable { mutableStateOf(false) }; var uSel by rememberSaveable { mutableStateOf(0) }; var unis by remember { mutableStateOf<Pair<String, List<Universe>>?>(null) }; var uErr by remember { mutableStateOf<String?>(null) }
    val none = tr("No encontré en qué colección salió ese comandante. Revisa el nombre en inglés.")
    // al elegir comandante se buscan las colecciones donde salió
    LaunchedEffect(only, cmd, picked) { uErr = null; if (!only || cmd.trim().length < 3 || unis?.first == keyOf(cmd)) return@LaunchedEffect; if (cmd != picked) delay(900)
        try { val k = keyOf(cmd); val l = app.oracle.universes(cmd.trim()); if (unis != null) uSel = 0; unis = k to l; if (l.isEmpty()) uErr = none } catch (e: CancellationException) { throw e } catch (e: Exception) { uErr = msg(e) } }
    var pop by remember { mutableStateOf(BuildCache.list) }
    LaunchedEffect(Unit) { if (pop == null) try { pop = app.oracle.commanders(); BuildCache.list = pop } catch (e: CancellationException) { throw e } catch (e: Exception) {}
        try { check = ""; app.oracle.load(x.freeKeys().map { x.nameOf(it) }) { a, b -> check = tr("Revisando tu colección: {0} de {1} cartas…", a, b) } } catch (e: CancellationException) { throw e } catch (e: Exception) {}; check = null }
    val own = remember(x, info, pop) { val p = pop.orEmpty().associate { keyOf(it.name) to it.decks }; x.freeKeys().filter { info[it]?.let { i -> i.cmd && i.ok } == true }.sortedWith(compareByDescending<String> { p[it] ?: 0 }.thenBy { it }) }
    LaunchedEffect(cmd) { if (cmd.trim().length < 3 || cmd == picked) { sug = emptyList(); return@LaunchedEffect }; delay(300); val t = keyOf(cmd)
        sug = (own.map { x.nameOf(it) } + pop.orEmpty().map { it.name }).distinct().filter { t in keyOf(it) }.take(6).ifEmpty { try { app.sf.autocomplete(cmd).take(6) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() } } }
    fun run() { if (busy || cmd.isBlank()) return; focus.clearFocus(); busy = true; err = null; sug = emptyList(); step = tr("Buscando el comandante…"); sc.launch { try {
        app.oracle.load(listOf(cmd)); val c = app.oracle.info[keyOf(cmd)]
        if (c == null || c.miss) throw Exception(tr("No encontré esa carta. Escribe el nombre en inglés.")); if (!c.cmd) throw Exception(tr("{0} no puede ser comandante.", c.n)); if (!c.ok) throw Exception(tr("{0} está prohibida en Commander.", c.n))
        var u: Universe? = null; var pool: List<String>? = null
        if (only) { step = tr("Buscando su colección…"); val k = keyOf(cmd); val l = unis?.takeIf { it.first == k }?.second ?: app.oracle.universes(c.n).also { uSel = 0; unis = k to it }
            u = l.getOrNull(uSel) ?: l.firstOrNull() ?: throw Exception(none); step = tr("Buscando las cartas de {0}…", u.name); pool = app.oracle.pool(u, c.ci) }
        val f = app.oracle.fit(c.n, app.x.freeKeys().map { app.nameOf(it) }, pool) { step = it }; step = tr("Armando…"); val s = app.x; val p = withContext(Dispatchers.Default) { buildDeck(br, s, f, pool?.toSet(), u?.name ?: "") }; nav.go(Route.View(p))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { err = msg(e) }; busy = false } }
    Column(Modifier.fillMaxSize()) {
        Bar(tr("Arma tu mazo"), nav.back)
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Status(tr("El deck usa primero tus cartas libres, agrega las imprescindibles aunque no las tengas, y completa 100 con sugeridas."))
            OutlinedTextField(cmd, { cmd = it }, Modifier.fillMaxWidth(), label = { Text(tr("Comandante, en inglés")) }, singleLine = true, keyboardOptions = DoneKey)
            sug.forEach { s -> Text(s, Modifier.fillMaxWidth().clickable { picked = s; cmd = s }.padding(vertical = 10.dp), fontWeight = FontWeight.SemiBold) }
            if (own.isNotEmpty()) { Text(tr("Comandantes que ya tienes libres"), fontWeight = FontWeight.Bold); LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(own.take(40)) { k -> val n = x.nameOf(k); Column(Modifier.width(92.dp).clickable { picked = n; cmd = n }.then(if (keyOf(cmd) == k) Modifier.border(3.dp, Ink.acc, CardShape) else Modifier)) { CardPic(app.imageFor(n), n, Modifier.fillMaxWidth()); Text(n, fontSize = 12.sp, maxLines = 2, lineHeight = 15.sp, overflow = TextOverflow.Ellipsis) } } } }
            check?.let { if (it.isNotEmpty()) Status(it) }
            Text("Bracket", fontWeight = FontWeight.Bold)
            BRACKETS.forEachIndexed { i, (n, t) -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (br == i + 1) Ink.acc.copy(alpha = .16f) else Ink.surface).clickable { br = i + 1 }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(br == i + 1, null); Column(Modifier.padding(start = 12.dp)) { Text("${i + 1}. $n", fontWeight = FontWeight.Bold); Status(t) } } }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (only) Ink.acc.copy(alpha = .16f) else Ink.surface).toggleable(only, role = Role.Switch) { only = it }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(tr("Solo cartas de su misma colección"), fontWeight = FontWeight.Bold); Status(tr("Para Universes Beyond, como Marvel o Fallout. Usa las cartas que salieron en esa colección y en sus decks de Commander.")) }; Switch(only, null) }
            if (only && cmd.trim().length >= 3) { val l = unis?.takeIf { it.first == keyOf(cmd) }?.second
                if (uErr != null) Text(uErr!!, color = Ink.hot) else if (l == null) Status(tr("Buscando su colección…")) else if (l.size == 1) Status(tr("Colección: {0}", l[0].name), Ink.ok)
                else if (l.size > 1) { Text(tr("¿De cuál colección?"), fontWeight = FontWeight.Bold); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { l.forEachIndexed { i, u -> Pill(u.name, i == uSel) { uSel = i } } } } }
            err?.let { Text(it, color = Ink.hot) }
            if (busy) Loading(step) else Primary(tr("Armar deck"), Modifier.fillMaxWidth(), cmd.isNotBlank()) { run() }
            Status(tr("Respeta los Game Changers y el maná rápido de cada bracket, según las reglas del 14 de diciembre de 2026. No detecta combos: abre Análisis antes de jugar en brackets 1 a 3.")); TopDeckCredit(); Spacer(Modifier.height(30.dp))
        }
    }
}

/* ---------- álbum de una colección ---------- */
class AlbumModel(private val app: AppState, private val code: String) {
    var started = false; var cards by mutableStateOf<List<SfCard>>(emptyList()); var busy by mutableStateOf(true); var err by mutableStateOf<String?>(null)
    fun start() { busy = true; err = null; cards = emptyList(); app.scope.launch { try { app.sf.set(code) { p -> p.forEach { app.names[keyOf(it.name)] = it.name }; cards = cards + p }; if (cards.isEmpty()) err = tr("Scryfall no tiene cartas de esa colección en papel.") } catch (e: CancellationException) { throw e } catch (e: Exception) { err = msg(e) }; busy = false } }
}
@Composable
fun AlbumScreen(app: AppState, nav: Nav, r: Route.Album) {
    val m = remember(r) { r.model as? AlbumModel ?: AlbumModel(app, r.code).also { r.model = it } }; LaunchedEffect(m) { if (!m.started) { m.started = true; m.start() } }; var f by rememberSaveable { mutableStateOf("all") }
    val own = remember(app.store) { val a = HashMap<String, Int>(); for (c in app.store.cards.values) if (c.s.equals(r.code, true)) (if (c.c.isNotEmpty()) "#" + c.c else keyOf(c.n)).let { a[it] = (a[it] ?: 0) + c.q }; a }
    fun has(c: SfCard) = (own["#" + c.collector_number] ?: 0) + (own[keyOf(c.name)] ?: 0)
    val all = m.cards; val got = all.count { has(it) > 0 }; val list = all.filter { f == "all" || (has(it) > 0) == (f == "have") }; val cost = all.filter { has(it) == 0 }.sumOf { it.prices.usd?.toDoubleOrNull() ?: 0.0 }
    val refs = remember(list.size, f, own) { list.map { CardRef(keyOf(it.name), if (has(it) > 0) "${r.code.uppercase()}|${it.collector_number}|" else null, "${it.set}/${it.collector_number}", it.img()) } }
    Column(Modifier.fillMaxSize()) {
        Bar(tr("Álbum: {0}", all.firstOrNull()?.set_name ?: r.code), nav.back)
        LazyVerticalGrid(GridCells.Adaptive(96.dp), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 30.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (all.isNotEmpty()) { Text(tr("Tienes {0} de {1} ({2}%)", got, all.size, 100 * got / all.size), fontSize = 20.sp, fontWeight = FontWeight.Bold); LinearProgressIndicator({ got.toFloat() / all.size }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Ink.acc, trackColor = Ink.surface); if (cost > 0) app.mxn(cost)?.let { Status(tr("Completarla costaría ≈ {0}", it)) } }
                if (m.busy) Loading(tr("Cargando las cartas de la colección…")); m.err?.let { Text(it, color = Ink.hot); Secondary(tr("Reintentar")) { m.start() } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(tr("Todas"), f == "all") { f = "all" }; Pill(tr("Me faltan"), f == "miss") { f = "miss" }; Pill(tr("Las tengo"), f == "have") { f = "have" } } } }
            itemsIndexed(list, key = { _, c -> c.collector_number }) { i, c -> val h = has(c)
                Column(Modifier.clickable { nav.go(Route.CardView(refs[i].key, refs[i].group, list = refs, start = i)) }) { CardPic(c.img("small"), c.name, Modifier.fillMaxWidth(), dim = h == 0); Status("#${c.collector_number}" + if (h > 0) " · ×$h" else "", if (h > 0) Ink.ok else Ink.mut); if (h == 0) Status(app.mxn(c.prices.usd?.toDoubleOrNull()) ?: tr("Falta"), Ink.hot) } }
        }
    }
}

/* ---------- corregir nombre ---------- */
@Composable
fun RenameScreen(app: AppState, nav: Nav, k: String) {
    val old = app.nameOf(k); var n by rememberSaveable { mutableStateOf(old) }; var sug by remember { mutableStateOf<List<String>>(emptyList()) }; var err by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }; val sc = rememberCoroutineScope()
    LaunchedEffect(n) { if (n.length < 3) return@LaunchedEffect; delay(300); sug = try { app.sf.autocomplete(n).take(8).ifEmpty { listOfNotNull(app.sf.fuzzy(n)?.name) } } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() } }
    fun save(v: String) { busy = true; err = null; sc.launch { try { val c = app.sf.named(v) ?: throw Exception(tr("Esa carta no existe en Scryfall. Elige una de las sugerencias.")); app.change(tr("Nombre corregido: {0}.", c.name)) { it.renameCard(k, c.name) }; nav.back(); nav.back() } catch (e: CancellationException) { throw e } catch (e: Exception) { err = msg(e) }; busy = false } }
    Column(Modifier.fillMaxSize()) { Bar(tr("Corregir nombre"), nav.back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Status(tr("No encontramos “{0}” en Scryfall. Escribe el nombre en inglés y elige una de las cartas sugeridas.", old)); OutlinedTextField(n, { n = it }, Modifier.fillMaxWidth(), label = { Text(tr("Nombre correcto")) }, singleLine = true, keyboardOptions = DoneKey); err?.let { Text(it, color = Ink.hot) }
            if (busy) Loading(tr("Revisando en Scryfall…")) else sug.forEach { s -> Text(s, Modifier.fillMaxWidth().clickable { save(s) }.padding(vertical = 12.dp), fontWeight = FontWeight.SemiBold) } } }
}
