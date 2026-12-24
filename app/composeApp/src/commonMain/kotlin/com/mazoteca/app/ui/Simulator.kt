package com.mazoteca.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*
import com.mazoteca.app.life.ModalSheet
import kotlinx.coroutines.*
import kotlin.random.Random

/** Vive en la ruta: si abres la ficha de una carta y regresas, la partida sigue igual. */
class SimModel(private val app: AppState, val id: String) {
    var started = false; val rnd = Random(nowMs())
    val deck get() = app.store.decks[id]
    var busy by mutableStateOf(true); var step by mutableStateOf("Preparando el deck…"); var offline by mutableStateOf(false)
    var s by mutableStateOf<Sim?>(null); private set
    var past by mutableStateOf<List<Sim>>(emptyList()); private set
    var free by mutableStateOf(true); var first by mutableStateOf(true)
    val info get() = app.oracle.info
    fun start() = app.scope.launch {
        val d = deck ?: return@launch; busy = true; offline = false; free = d.fmt == "Commander"; first = d.fmt == "Commander"
        try { app.oracle.load(d.cards.map { it.n }) { a, b -> step = "Revisando cartas: $a de $b…" } } catch (e: CancellationException) { throw e } catch (e: Exception) { offline = d.cards.any { keyOf(it.n) !in info } }
        busy = false; again()
    }
    fun again() { val d = deck ?: return; past = emptyList(); s = newSim(d, d.cards.filter { it.s == "C" }.ifEmpty { d.cards }.flatMap { (info[keyOf(it.n)]?.ci ?: "").toList() }.toSet().joinToString(""), free, first, rnd) }
    /** Las opciones cambian antes de decidir la primera mano, sin volver a repartir. */
    fun options(f: Boolean, g: Boolean) { free = f; first = g; s = s?.copy(freeFirst = f, drawFirst = g) }
    fun act(f: (Sim) -> Sim) { val a = s ?: return; val b = f(a); if (b != a) { past = (past + a).takeLast(200); s = b } }
    fun undo() { past.lastOrNull()?.let { s = it; past = past.dropLast(1) } }
}

@Composable
fun SimPickScreen(app: AppState, nav: Nav) = Column(Modifier.fillMaxSize()) {
    Bar("Simulador de partida", nav.back)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Status("Elige un deck. No hace falta que esté armado ni que tengas las cartas.")
        val ds = app.x.decks.filter { it.cards.isNotEmpty() }
        if (ds.isEmpty()) Text("Todavía no tienes decks con cartas.")
        ds.forEach { d -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ink.surface).clickable { nav.go(Route.Simulate(d.id)) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            commanderOf(d)?.let { CardPic(app.imageFor(it.n), it.n, Modifier.width(44.dp).padding(end = 0.dp)); Spacer(Modifier.width(12.dp)) }
            Column { Text(d.name, fontWeight = FontWeight.Bold); Status("${d.fmt} · ${plural(d.main().sumOf { it.q }, "carta", "cartas")}") }
        } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SimScreen(app: AppState, nav: Nav, r: Route.Simulate) {
    val m = remember(r) { r.model ?: SimModel(app, r.id).also { r.model = it } }; LaunchedEffect(m) { if (!m.started) { m.started = true; m.start() } }
    val d = m.deck ?: run { LaunchedEffect(Unit) { nav.back() }; return }; val info = app.oracle.info; val s = m.s
    var open by remember { mutableStateOf<Int?>(null) }; var zone by remember { mutableStateOf<Zone?>(null) }; var search by remember { mutableStateOf(false) }; var leave by remember { mutableStateOf(false) }
    var sel by remember(s?.phase, s?.mulligans) { mutableStateOf(setOf<Int>()) }
    val playing = s != null && (s.phase == SimPhase.Play || s.phase == SimPhase.Discard)
    fun exit() { if (playing) leave = true else nav.back() }
    PlatformBack(enabled = playing) { exit() }
    @Composable fun Pic(c: SimCard, w: Int, mod: Modifier = Modifier) = CardPic(app.imageFor(c.n), c.n, mod.width(w.dp))

    Column(Modifier.fillMaxSize()) {
        Bar(d.name, ::exit) { if (m.past.isNotEmpty()) IconButton(onClick = { m.undo() }) { Icon(Icons.AutoMirrored.Filled.Undo, "Deshacer jugada") } }
        if (m.busy || s == null) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = Ink.acc, trackColor = Ink.surface); Status(m.step) }; return@Column }
        val lands = s.hand.count { isLand(it, info) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (m.offline) Status("Sin internet no conozco todos los costos: puedes jugar, pero algunas cartas no cobrarán maná.", Ink.hot)
            when (s.phase) {
                SimPhase.Mulligan, SimPhase.Bottom -> {
                    val pick = s.phase == SimPhase.Bottom
                    Text(if (pick) "Elige ${plural(s.toBottom, "carta", "cartas")} para el fondo" else if (s.mulligans == 0) "Tu mano inicial" else "Mulligan ${s.mulligans} de $MAX_MULLIGANS", fontSize = 22.sp, fontWeight = FontWeight.Black)
                    Text("${plural(lands, "tierra", "tierras")} y ${plural(s.hand.size - lands, "hechizo", "hechizos")}", color = if (lands in 2..5) Ink.ok else Ink.hot, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { s.hand.forEach { c -> val on = c.id in sel
                        Pic(c, 80, Modifier.clickable { if (pick) sel = if (on) sel - c.id else if (sel.size < s.toBottom) sel + c.id else sel else nav.go(Route.CardView(c.k)) }.then(if (on) Modifier.border(3.dp, Ink.hot, CardShape) else Modifier)) } }
                    if (!pick) {
                        if (s.mulligans == 0) { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Primer mulligan gratis", m.free) { m.options(!m.free, m.first) }; Pill("Robo en mi turno 1", m.first) { m.options(m.free, !m.first) } }
                            Status(if (s.commander) "En Commander con más de dos jugadores el primer mulligan es gratis y todos roban en su primer turno." else "Uno contra uno, quien empieza no roba en su primer turno.") }
                        Status(if (s.toBottom > 0) "Si te quedas, regresas ${plural(s.toBottom, "carta", "cartas")} al fondo del mazo." else if (s.mulligans > 0) "Este mulligan fue gratis: te quedas con las 7." else "Mulligan de Londres: robas otras 7 y luego regresas una por cada mulligan que cuente.")
                    }
                }
                SimPhase.Discard -> {
                    Text("Descarta ${plural(s.excess, "carta", "cartas")}", fontSize = 22.sp, fontWeight = FontWeight.Black); Status("Al final del turno te quedas con 7 cartas en la mano.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { s.hand.forEach { c -> val on = c.id in sel; Pic(c, 80, Modifier.clickable { sel = if (on) sel - c.id else if (sel.size < s.excess) sel + c.id else sel }.then(if (on) Modifier.border(3.dp, Ink.hot, CardShape) else Modifier)) } }
                }
                SimPhase.Play -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("Turno ${s.turn} de $SIM_TURNS", fontSize = 22.sp, fontWeight = FontWeight.Black); Status(if (s.landDrops == 0) (if (lands > 0) "Puedes jugar una tierra" else "Sin tierras en la mano") else "Ya jugaste tierra", if (s.landDrops == 0 && lands > 0) Ink.ok else Ink.mut) }
                        Column(horizontalAlignment = Alignment.End) { Text("${s.manaNow(info)}", color = Ink.acc, fontSize = 26.sp, fontWeight = FontWeight.Black); Status("maná disponible") }
                    }
                    if (s.command.isNotEmpty()) { SectionTitle("Zona de mando"); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { s.command.forEach { c -> Column { Pic(c, 76, Modifier.clickable { open = c.id }); if (s.tax(c) > 0) Status("+${s.tax(c)} de impuesto", Ink.hot) } } } }
                    SectionTitle("Mesa")
                    if (s.field.isEmpty()) Status("Vacía. Toca una carta de tu mano para jugarla.")
                    val (ld, ot) = s.field.partition { isLand(it.c, info) }
                    listOf(ot, ld).filter { it.isNotEmpty() }.forEach { l -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { l.forEach { p ->
                        Box(Modifier.size(if (p.tapped) 88.dp else 64.dp, 88.dp).clickable { open = p.c.id }.semantics { contentDescription = p.c.n + if (p.tapped) ", girada" else "" }, contentAlignment = Alignment.Center) { CardPic(app.imageFor(p.c.n), p.c.n, Modifier.requiredWidth(62.dp).rotate(if (p.tapped) 90f else 0f), dim = p.tapped) } } } }
                    SectionTitle("Mano · ${s.hand.size}")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { s.hand.forEach { c -> val can = if (isLand(c, info)) s.landDrops == 0 else s.pay(c, info).why == null; Pic(c, 98, Modifier.clickable { open = c.id }.then(if (can) Modifier.border(2.dp, Ink.acc, CardShape) else Modifier)) } }
                    Status("El borde marca lo que puedes jugar ahora.")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Secondary("Robar 1") { m.act { it.draw(1) } }; Secondary("Buscar en el mazo") { search = true }; Secondary("+1 maná") { m.act { it.copy(pool = it.pool + it.ci.ifEmpty { "C" }) } }
                        if (s.grave.isNotEmpty()) Secondary("Cementerio ${s.grave.size}") { zone = Zone.Grave }; if (s.exile.isNotEmpty()) Secondary("Exilio ${s.exile.size}") { zone = Zone.Exile }
                    }
                    Status("Quedan ${s.lib.size} cartas en el mazo.")
                }
                SimPhase.End -> Summary(s, d.fmt == "Commander", info)
            }
            Spacer(Modifier.height(16.dp))
        }
        Row(Modifier.fillMaxWidth().background(Ink.surface).padding(16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (s.phase) {
                SimPhase.Mulligan -> { if (s.mulligans < MAX_MULLIGANS) Secondary("Mulligan", Modifier.weight(1f)) { m.act { it.mulligan(m.rnd) } }; Primary("Quedarme", Modifier.weight(1f)) { m.act { it.keep() } } }
                SimPhase.Bottom -> Primary("Mandar al fondo (${sel.size} de ${s.toBottom})", Modifier.fillMaxWidth(), sel.size == s.toBottom) { m.act { it.bottom(sel) } }
                SimPhase.Discard -> { Secondary("No tengo límite", Modifier.weight(1f)) { m.act { it.endTurn(info, true) } }; Primary("Descartar", Modifier.weight(1f), sel.size == s.excess) { m.act { it.discard(sel, info) } } }
                SimPhase.Play -> Primary(if (s.turn >= SIM_TURNS) "Terminar y ver resumen" else "Siguiente turno", Modifier.fillMaxWidth()) { m.act { it.endTurn(info) } }
                SimPhase.End -> { Secondary("Salir", Modifier.weight(1f)) { nav.back() }; Primary("Otra partida", Modifier.weight(1f)) { m.again() } }
            }
        }
    }
    if (s == null) return
    open?.let { id -> val c = s.find(id); if (c == null) open = null else ModalSheet({ open = null }) {
        fun go(f: (Sim) -> Sim) { open = null; m.act(f) }
        val i = info[c.k]; val perm = s.field.firstOrNull { it.c.id == id }; val inHand = s.hand.any { it.id == id }; val inCmd = s.command.any { it.id == id }; val land = isLand(c, info)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { Pic(c, 120); Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(c.n, fontSize = 20.sp, fontWeight = FontWeight.Black); TextButton(onClick = { open = null; nav.go(Route.CardView(c.k)) }) { Text("Ver ficha") } } }
        if (perm != null) Primary(if (perm.tapped) "Enderezar" else if (i?.pm?.isNotEmpty() == true) "Girar por maná" else "Girar", Modifier.fillMaxWidth()) { go { it.toggle(id, info) } }
        else if (land && inHand) { if (s.landDrops > 0) Status("Ya jugaste una tierra este turno.", Ink.hot); Primary(if (s.landDrops > 0) "Jugar otra tierra" else "Jugar tierra", Modifier.fillMaxWidth()) { go { it.playLand(id, info) } } }
        else if (inHand || inCmd) { val p = s.pay(c, info); val cost = i?.takeIf { !it.miss }?.let { Cost(it.mc, s.tax(c)) }
            if (p.why != null) { Status(p.why, Ink.hot); Secondary("Lanzar sin pagar", Modifier.fillMaxWidth()) { go { it.cast(id, info, true) } } } else Primary("Lanzar" + (cost?.let { " por ${it.total}" } ?: ""), Modifier.fillMaxWidth()) { go { it.cast(id, info) } }
            if (cost != null && "{X}" in i.mc) Status("La X se toma como 0. Si quieres pagar más, gira tierras a mano.") }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!inHand && !inCmd) Secondary("A la mano") { go { it.move(id, Zone.Hand) } }; if (perm == null && !inCmd && !inHand) Secondary("A la mesa") { go { it.move(id, Zone.Field, info) } }
            if (s.grave.none { it.id == id } && !inCmd) Secondary("Al cementerio") { go { it.move(id, Zone.Grave) } }; if (s.exile.none { it.id == id } && !inCmd) Secondary("Exiliar") { go { it.move(id, Zone.Exile) } }
            if (c.cmd && !inCmd) Secondary("A la zona de mando") { go { it.move(id, Zone.Command) } }
            if (!c.cmd) { Secondary("Arriba del mazo") { go { it.move(id, Zone.Top) } }; Secondary("Al fondo") { go { it.move(id, Zone.Bottom) } } }
        }
    } }
    zone?.let { z -> val l = if (z == Zone.Grave) s.grave else s.exile; ModalSheet({ zone = null }) { Text(if (z == Zone.Grave) "Cementerio" else "Exilio", fontSize = 22.sp, fontWeight = FontWeight.Black); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { l.forEach { c -> Pic(c, 76, Modifier.clickable { zone = null; open = c.id }) } } } }
    if (search) ModalSheet({ search = false }) {
        var q by remember { mutableStateOf("") }; var toField by remember { mutableStateOf(false) }
        Text("Buscar en el mazo", fontSize = 22.sp, fontWeight = FontWeight.Black); OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text("Nombre de la carta") }, singleLine = true, keyboardOptions = DoneKey)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("A la mano", !toField) { toField = false }; Pill("A la mesa", toField) { toField = true } }; Status("Después se baraja el mazo. Las tierras que pones en la mesa entran giradas; si no, enderézalas.")
        s.lib.groupBy { it.k }.values.filter { keyOf(q) in it[0].k }.sortedWith(compareBy({ !isLand(it[0], info) }, { it[0].n })).take(60).forEach { g -> Text(g[0].n + if (g.size > 1) " ×${g.size}" else "", Modifier.fillMaxWidth().clickable { search = false; m.act { it.move(g[0].id, if (toField) Zone.Field else Zone.Hand, info, m.rnd) } }.padding(vertical = 9.dp), fontWeight = FontWeight.SemiBold) }
    }
    if (leave) ModalSheet({ leave = false }) {
        Text("Simulación en curso", fontSize = 22.sp, fontWeight = FontWeight.Black)
        Primary("Seguir jugando", Modifier.fillMaxWidth()) { leave = false }; Secondary("Reiniciar", Modifier.fillMaxWidth()) { leave = false; m.again() }; Secondary("Salir", Modifier.fillMaxWidth()) { leave = false; nav.back() }
    }
}

@Composable
private fun Summary(s: Sim, commander: Boolean, info: Map<String, Info>) {
    Text("Así te fue en $SIM_TURNS turnos", fontSize = 22.sp, fontWeight = FontWeight.Black)
    val miss = s.stats.filter { !it.landPlayed }.map { it.turn }; val mana = s.stats.sumOf { it.mana }; val used = s.stats.sumOf { it.spent }
    Panel {
        Text(if (miss.isEmpty()) "Jugaste tierra todos los turnos." else "No jugaste tierra en ${if (miss.size == 1) "el turno" else "los turnos"} ${miss.joinToString()}.", color = if (miss.count { it <= 4 } == 0) Ink.ok else Ink.hot)
        Text("Usaste $used de $mana de maná" + if (mana > 0) " (${100 * used / mana}%)." else ".")
        Text("Lanzaste ${plural(s.stats.sumOf { it.cast.size }, "hechizo", "hechizos")} y viste ${s.seen} cartas.")
        if (commander) { val cs = (s.command + s.field.map { it.c } + s.grave + s.exile + s.hand + s.lib).filter { it.cmd }.map { it.n }.toSet(); val t = s.stats.firstOrNull { st -> st.cast.any { it in cs } }?.turn; Text(if (t != null) "Tu comandante salió en el turno $t." else "No lanzaste a tu comandante.") }
        Text(if (s.mulligans == 0) "Te quedaste con la primera mano." else "Hiciste ${plural(s.mulligans, "mulligan", "mulligans")}.")
    }
    SectionTitle("Turno por turno")
    s.stats.forEach { t -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text("${t.turn}", Modifier.width(18.dp), color = Ink.acc, fontWeight = FontWeight.Black); Column { Text("${plural(t.lands, "tierra", "tierras")} · usaste ${t.spent} de ${t.mana}", fontWeight = FontWeight.SemiBold); Status(t.cast.joinToString().ifEmpty { "Sin hechizos" }) } } }
    Status("Una sola partida depende mucho de la suerte. Repite varias antes de cambiar cartas.")
}
