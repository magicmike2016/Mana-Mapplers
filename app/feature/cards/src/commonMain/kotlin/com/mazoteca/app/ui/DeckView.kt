package com.mazoteca.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mazoteca.app.*
import com.mazoteca.app.data.*
import kotlinx.coroutines.CancellationException

private enum class DeckSort(private val es: String) { Tipo("Por tipo"), Nombre("Por nombre"), Costo("Por costo"), Precio("Por precio"); val label get() = tr(es) }
private data class Section(val title: String, val kind: String, val cards: List<DeckCard>)

/** El dibujo de la carta, sin marco. */
fun AppState.artFor(name: String): String? = imageFor(name)?.replace("/small/", "/art_crop/")

/** Colores del comandante; sin comandante, los de todas las cartas. */
private fun deckColors(d: Deck, info: Map<String, Info>): String { val cs = d.main(); val l = cs.filter { it.s == "C" }.ifEmpty { cs }.mapNotNull { info[keyOf(it.n)] }.filter { !it.miss }
    if (l.isEmpty()) return ""; return "WUBRG".filter { c -> l.any { c in it.ci } }.ifEmpty { "C" }.map { "{$it}" }.joinToString("") }

@Composable
fun DeckScreen(app: AppState, nav: Nav, route: Route.DeckView) {
    val id = route.id
    val d = app.store.decks[id] ?: run { LaunchedEffect(Unit) { nav.back() }; return }
    val x = app.x; val info = app.oracle.info
    var tab by rememberSaveable { mutableStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var askDel by remember { mutableStateOf(false) }
    var edit by rememberSaveable { mutableStateOf(false) }
    var sel by remember { mutableStateOf(setOf<String>()) }
    var moving by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<BuildPlan?>(null) }
    fun build() { val p = x.plan(d); if (p.take.isEmpty() && p.miss.isEmpty()) app.change(tr("{0}: armado completo.", d.name)) { it.build(id) } else plan = p }
    LaunchedEffect(Unit) { if (route.build && !route.asked) { route.asked = true; build() } }
    // costos, tipos y colores de las cartas
    LaunchedEffect(d.cards.map { it.n }.toSet()) { try { app.oracle.load(d.cards.map { it.n }) } catch (e: CancellationException) { throw e } catch (e: Exception) {} }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
            IconButton(onClick = nav.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Regresar")) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 52.dp).padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(d.name, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Status("${tr(d.fmt)} · ${plural(d.main().sumOf { it.q }, tr("carta"), tr("cartas"))}"); Pips(remember(d.cards, info) { deckColors(d, info) }, label = tr("Colores")) }
            }
            Box(Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, tr("Más opciones")) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(tr("Editar")) }, onClick = { menu = false; nav.go(Route.DeckEdit(id)) })
                    DropdownMenuItem({ Text(tr("Compartir enlace")) }, onClick = { menu = false; shareText(d.name, shareLink(d)) })
                    DropdownMenuItem({ Text(tr("Compartir como texto")) }, onClick = { menu = false; shareText(d.name, deckText(d)) })
                    DropdownMenuItem({ Text(tr("Exportar .txt")) }, onClick = { menu = false; shareFile(fileName(d.name, "txt"), "text/plain", deckText(d) + "\n") })
                    DropdownMenuItem({ Text(tr("Exportar .csv")) }, onClick = { menu = false; shareFile(fileName(d.name, "csv"), "text/csv", "\uFEFF" + deckCsv(d, x)) })
                    DropdownMenuItem({ Text(tr("Eliminar deck"), color = Ink.hot) }, onClick = { menu = false; askDel = true })
                }
            }
        }
        TabRow(tab, containerColor = Ink.bg, contentColor = Ink.acc, divider = { HorizontalDivider(color = Ink.line) }) {
            listOf(tr("Cartas") to Icons.Outlined.Style, tr("Análisis") to Icons.Outlined.BarChart, tr("Información") to Icons.Outlined.Info).forEachIndexed { i, (t, ic) ->
                Tab(tab == i, { tab = i; edit = false; sel = emptySet() }, text = { Text(t, fontSize = 13.sp, maxLines = 1) }, icon = { Icon(ic, null, Modifier.size(22.dp)) }, selectedContentColor = Ink.acc, unselectedContentColor = Ink.mut)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                0 -> DeckCards(app, nav, d, edit, sel, { edit = it; sel = emptySet() }, { sel = it }, { tab = 2 }, ::build)
                1 -> if (d.cards.isEmpty()) Text(tr("Agrega cartas para ver el análisis."), Modifier.padding(16.dp), color = Ink.mut) else AnalysisBody(app, nav, remember(route) { route.analysis as? AnalysisModel ?: AnalysisModel(app, id, null).also { route.analysis = it } }, true)
                else -> DeckInfo(app, nav, d, ::build) { askDel = true }
            }
        }
        if (edit && sel.isNotEmpty()) {
            val side = if (d.f.hasLead) tr("posibles") else "sideboard"; val up = sel.all { it.endsWith("|S") }; val n = sel.size
            SelectionBar(plural(n, tr("seleccionada"), tr("seleccionadas")), { sel = emptySet() }) {
                Secondary(if (up) tr("Al deck") else tr("A {0}", side)) { val z = sel.filter { !it.endsWith("|C") }.toSet(); app.change("${plural(z.size, tr("carta pasó"), tr("cartas pasaron"))} ${if (up) tr("al deck") else tr("a {0}", side)}.") { it.moveAll(id, id, z, if (up) "" else "S") }; sel = emptySet() }
                Secondary(tr("A otro deck")) { moving = true }
                Secondary(tr("Quitar"), color = Ink.hot) { val z = sel; app.change(tr("{0} de {1}. Siguen en tu colección.", plural(n, tr("carta quitada"), tr("cartas quitadas")), d.name)) { it.dropAll(id, z) }; sel = emptySet() }
            }
        }
    }
    if (moving) DeckPicker(app, tr("Mover {0} a otro deck", plural(sel.size, tr("carta"), tr("cartas"))), id, { moving = false }) { to, sec -> val z = sel; app.change(tr("{0} a {1}.", plural(z.size, tr("carta movida"), tr("cartas movidas")), app.store.decks[to]?.name)) { it.moveAll(id, to, z, sec) }; sel = emptySet(); moving = false }
    plan?.let { p ->
        var on by remember(p) { mutableStateOf(setOf<Int>()) }; var src by remember(p) { mutableStateOf(p.take) }; var ask by remember(p) { mutableStateOf<Int?>(null) }; var have by remember(p) { mutableStateOf(false) }; val lack = remember(p) { app.lacking(d) }
        com.mazoteca.app.ui.ModalSheet({ plan = null }) {
            Text(tr("Armar {0}", d.name), fontSize = 22.sp, fontWeight = FontWeight.Black); Status(tr("Tienes {0} de {1} cartas listas.", p.ready, p.total))
            if (p.take.isNotEmpty()) {
                Text(tr("{0} están en otro deck. Marca las que vas a sacar de ahí:", p.take.sumOf { it.q }), fontWeight = FontWeight.Bold)
                if (p.take.size > 1) Row(Modifier.clickable { on = if (on.size == p.take.size) emptySet() else p.take.indices.toSet() }, verticalAlignment = Alignment.CenterVertically) { Checkbox(on.size == p.take.size, null); Text(tr("Todas"), Modifier.padding(8.dp), fontWeight = FontWeight.Bold) }
                p.take.forEachIndexed { i, t -> Row(Modifier.fillMaxWidth().clickable { on = if (i in on) on - i else on + i }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(i in on, null); Column(Modifier.padding(start = 8.dp)) { Text("${t.q} ${x.nameOf(t.k)}"); Status(tr("{0} se queda sin ella", src[i].from.name))
                    // otros decks que también la tienen y no se están usando ya para esta carta
                    val more = x.used[t.k].orEmpty().filter { u -> u.deck.id != id && u.q >= t.q && src.withIndex().none { (j, z) -> j != i && z.k == t.k && z.from.id == u.deck.id } }
                    if (more.size > 1) { Text(tr("Cambiar de deck ›"), Modifier.clickable(role = Role.Button) { ask = i }.padding(vertical = 6.dp), color = Ink.acc, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        if (ask == i) TakeFrom(app, t.k, x.nameOf(t.k), more, { ask = null }) { u -> src = src.mapIndexed { j, z -> if (j == i) z.copy(from = u.deck) else z }; on = on + i; ask = null } } } } }
            }
            if (p.miss.isNotEmpty()) { Text(tr("No las tienes"), fontWeight = FontWeight.Bold); Status(p.miss.joinToString { "${it.second} ${x.nameOf(it.first)}" })
                if (lack.isNotEmpty()) Row(Modifier.fillMaxWidth().clickable { have = !have }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(have, null); Column(Modifier.padding(start = 8.dp)) { Text(tr("Ya las tengo")); Status(tr("Las agrega a tu colección y las mete al deck")) } } }
            Primary(tr("Armar con lo que hay"), Modifier.fillMaxWidth()) { val t = src.filterIndexed { i, _ -> i in on }; val h = if (have) lack else emptyList(); app.change(tr("{0}: armado con {1} de {2} cartas.", d.name, p.ready + t.sumOf { it.q } + h.sumOf { it.second }, p.total)) { it.release(t).haveCards(id, h).build(id) }; plan = null }
        }
    }
    if (askDel) AlertDialog({ askDel = false }, title = { Text(tr("¿Eliminar {0}?", d.name)) }, text = { Text(tr("Se borra la lista del deck. Tus cartas se quedan en tu colección.")) },
        confirmButton = { TextButton(onClick = { askDel = false; app.change(tr("{0}: eliminado.", d.name)) { it.deleteDeck(id) }; nav.back() }) { Text(tr("Eliminar"), color = Ink.hot) } },
        dismissButton = { TextButton(onClick = { askDel = false }) { Text(tr("Cancelar")) } })
}


/** Cartas de la lista que no están en la colección ni en otro deck. */
private fun AppState.lacking(d: Deck) = x.plan(d).miss.filter { (k, _) -> k.isNotEmpty() && oracle.info[k]?.miss != true }.map { (k, q) -> (d.cards.firstOrNull { keyOf(it.n) == k }?.n ?: k) to q }

@Composable
private fun HaveSheet(app: AppState, d: Deck, close: () -> Unit) {
    val l = remember { app.lacking(d).sortedBy { it.first } }; var on by remember { mutableStateOf(l.indices.toSet()) }
    com.mazoteca.app.ui.ModalSheet(close) {
        Text(tr("¿Cuáles ya tienes?"), fontSize = 22.sp, fontWeight = FontWeight.Black)
        Status(tr("Se agregan a tu colección{0}. Desmarca las que no tengas. La edición la eliges después en la ficha de cada carta.", if (d.built) tr(" y quedan metidas en {0}", d.name) else ""))
        Primary(tr("Agregar a mi colección"), Modifier.fillMaxWidth()) { val z = l.filterIndexed { i, _ -> i in on }; if (z.isNotEmpty()) app.change(tr("{0} a tu colección.", plural(z.sumOf { it.second }, tr("carta agregada"), tr("cartas agregadas")))) { it.haveCards(d.id, z) }; close() }
        if (l.size > 1) Row(Modifier.fillMaxWidth().clickable { on = if (on.size == l.size) emptySet() else l.indices.toSet() }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(on.size == l.size, null); Text(tr("Todas"), Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold) }
        l.forEachIndexed { i, (n, q) -> Row(Modifier.fillMaxWidth().clickable { on = if (i in on) on - i else on + i }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(i in on, null); Text("$q $n", Modifier.padding(start = 8.dp)) } }
    }
}

/** Armar, meter lo que ya está libre o desarmar. */
@Composable
private fun BuildButtons(app: AppState, d: Deck, build: () -> Unit) {
    val s = app.x.stat(d)
    if (d.built) {
        if (s.free > 0) Primary(tr("Meter {0}", plural(s.free, tr("libre"), tr("libres")))) { app.change("${d.name}: ${plural(s.free, tr("carta metida"), tr("cartas metidas"))}.") { it.build(d.id) } }
        else if (s.have < s.total && s.busy > 0) Primary(tr("Completar")) { build() }
    } else if (s.total > 0) Primary(tr("Armar con {0}", plural(s.free, tr("libre"), tr("libres")))) { build() }
}

@Composable
private fun Chip(text: String, desc: String, color: Color = Ink.ink, onClick: () -> Unit) = Text(text, Modifier.clip(CircleShape).background(Ink.chip).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = desc }.padding(horizontal = 12.dp, vertical = 6.dp), color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeckCards(app: AppState, nav: Nav, d: Deck, edit: Boolean, sel: Set<String>, onEdit: (Boolean) -> Unit, onSel: (Set<String>) -> Unit, toInfo: () -> Unit, build: () -> Unit) {
    val id = d.id; val x = app.x; val info = app.oracle.info; val s = x.stat(d); val cmdr = d.f.hasLead
    var sort by rememberSaveable { mutableStateOf(DeckSort.Tipo) }; var sorts by remember { mutableStateOf(false) }; var asking by remember { mutableStateOf(false) }
    val lack = remember(d, x, info) { app.lacking(d).sumOf { it.second } }
    if (asking) HaveSheet(app, d) { asking = false }
    fun price(c: DeckCard) = app.oneUsd(keyOf(c.n))
    fun cost(c: DeckCard) = info[keyOf(c.n)]?.cmc ?: 99.0
    val order = when (sort) { DeckSort.Costo -> compareBy<DeckCard> { cost(it) }.thenBy { it.n }; DeckSort.Precio -> compareByDescending<DeckCard> { price(it) ?: -1.0 }.thenBy { it.n }; else -> compareBy { it.n } }
    // textos que se colaron al pegar una lista: Scryfall no los reconoce como carta
    val (bad, good) = d.cards.partition { keyOf(it.n).isEmpty() || info[keyOf(it.n)]?.miss == true }
    val main = good.filter { it.s == "" }
    val sections = buildList {
        add(Section(tr("Comandante"), "C", good.filter { it.s == "C" }))
        if (sort == DeckSort.Tipo) { val by = main.groupBy { app.typeOf(keyOf(it.n)) }; TYPES.forEach { (t, l) -> add(Section(l, t, by[t].orEmpty())) }; add(Section(if (by.keys == setOf("")) "Deck" else tr("Por revisar"), "?", by[""].orEmpty())) }
        else add(Section("Deck", "D", main))
        add(Section(tr("No reconocidas"), "X", bad)); add(Section(d.f.sideName, "S", good.filter { it.s == "S" }))
    }.map { it.copy(cards = it.cards.sortedWith(order)) }.filter { it.cards.isNotEmpty() }
    val refs = sections.filter { it.kind != "X" }.flatMap { it.cards }.map { CardRef(keyOf(it.n)) }
    val rules = remember(d, x, info) { if (d.main().isNotEmpty()) rulesOf(d, x, info).issues.size else 0 }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 30.dp)) {
        item { Column(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(Ink.surface).border(1.dp, Ink.chip, CircleShape).clickable(role = Role.Button) { nav.go(Route.DeckAdd(id)) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.Default.Search, null, tint = Ink.mut); Text(tr("Añade cartas"), color = Ink.mut) }
                FilledIconButton(onClick = { nav.go(Route.Scan(id)) }, Modifier.size(48.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Ink.acc, contentColor = Ink.onAcc)) { Icon(Icons.Default.PhotoCamera, tr("Escanear cartas")) }
            }
            if (rules > 0) Text(tr("⚠ {0} de reglas · Ver", plural(rules, tr("aviso"), tr("avisos"))), Modifier.fillMaxWidth().clip(CircleShape).background(Ink.surface).clickable(role = Role.Button, onClick = toInfo).padding(horizontal = 16.dp, vertical = 12.dp), color = Ink.hot, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (d.cards.isEmpty()) Text(tr("Este deck todavía no tiene cartas. Búscalas, escanéalas, o pega una lista en ⋮ → Editar."), color = Ink.mut)
            else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (!d.built) tr("Desarmado") else if (s.have >= s.total) tr("Armado completo") else tr("Armado con {0} de {1}", s.have, s.total), Modifier.weight(1f), color = if (d.built && s.have >= s.total) Ink.ok else Ink.mut, fontWeight = FontWeight.SemiBold)
                    BuildButtons(app, d, build)
                }
                if (lack > 0) Text(tr("{0} en tu colección · Ya las tengo", plural(lack, tr("carta no está"), tr("cartas no están"))), Modifier.fillMaxWidth().clip(CircleShape).background(Ink.surface).clickable(role = Role.Button) { asking = true }.padding(horizontal = 16.dp, vertical = 12.dp), color = Ink.acc, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box { TextButton(onClick = { sorts = true }, contentPadding = PaddingValues(0.dp, 8.dp, 8.dp, 8.dp)) { Icon(Icons.Default.SwapVert, tr("Ordenar"), Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text(sort.label) }
                        DropdownMenu(sorts, { sorts = false }) { DeckSort.entries.forEach { o -> DropdownMenuItem({ Text(o.label, color = if (o == sort) Ink.acc else Ink.ink) }, onClick = { sort = o; sorts = false }) } } }
                    Spacer(Modifier.weight(1f)); TextButton(onClick = { onEdit(!edit) }) { Text(if (edit) tr("Terminar") else tr("Seleccionar")) }
                }
            }
        } }
        if (cmdr && d.cards.isNotEmpty() && d.cards.none { it.s == "C" }) item { Column(Modifier.padding(16.dp)) { Secondary(tr("Elegir comandante"), Modifier.fillMaxWidth()) { nav.go(Route.CommanderPick(id)) } } }
        var first = 0
        sections.forEach { sc ->
            val base = first; if (sc.kind != "X") first += sc.cards.size
            item { Row(Modifier.fillMaxWidth().padding(top = 12.dp).background(Ink.surface).heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(sc.title, Modifier.weight(1f), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                if (sc.kind == "C") TextButton(onClick = { nav.go(Route.CommanderPick(id)) }) { Text(tr("Cambiar")) }
                else Column(horizontalAlignment = Alignment.End) { Status(plural(sc.cards.sumOf { it.q }, tr("carta"), tr("cartas")), Ink.ink); val t = sc.cards.mapNotNull { c -> price(c)?.let { it * c.q } }; if (t.isNotEmpty()) app.mxn(t.sum())?.let { Status(it) } }
            } }
            if (sc.kind == "X") item { Status(tr("Scryfall no encuentra estos nombres. Suele ser texto que venía en una lista pegada, o una carta mal escrita."), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            itemsIndexed(sc.cards) { i, c ->
                val k = keyOf(c.n); val sk = k + "|" + c.s; val isBad = sc.kind == "X"
                val toggle = { onSel(if (sk in sel) sel - sk else sel + sk) }
                Row(Modifier.fillMaxWidth().combinedClickable(enabled = !isBad || edit, onLongClick = if (edit) null else ({ onEdit(true); onSel(setOf(sk)) }), onLongClickLabel = tr("Seleccionar")) { if (edit) toggle() else nav.go(Route.CardView(k, fromDeck = id, list = refs, start = base + i)) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (edit) Checkbox(sk in sel, { toggle() }, Modifier.semantics { contentDescription = tr("Seleccionar {0}", c.n) })
                    if (!isBad) { Box(Modifier.width(84.dp).height(62.dp).clip(RoundedCornerShape(8.dp)).background(deckColor(d).copy(alpha = .4f))) {
                        app.artFor(c.n)?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        app.mxn(price(c))?.let { Text(it.removeSuffix(" MXN").removeSuffix(" USD"), Modifier.align(Alignment.BottomEnd).padding(3.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xD9050B0E)).padding(horizontal = 6.dp, vertical = 1.dp), color = Color.White, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold) }
                    }; Spacer(Modifier.width(12.dp)) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text((if (edit) "${c.q} " else "") + c.n.ifBlank { tr("(sin nombre)") }, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp, maxLines = if (isBad) 3 else 2, overflow = TextOverflow.Ellipsis)
                        if (!isBad) { Pips(info[k]?.mc ?: ""); CardState(app, d, c, edit) }
                    }
                    if (!edit) {
                        if (isBad) TextButton(onClick = { app.change(tr("Quitado de la lista de {0}.", d.name)) { it.dropAll(id, setOf(sk)) } }, Modifier.semantics { contentDescription = tr("Quitar {0}", c.n.take(40)) }) { Text(tr("Quitar"), color = Ink.hot, fontWeight = FontWeight.Bold) }
                        else {
                            IconButton(onClick = { app.change(if (c.q > 1) tr("{0}: una menos.", c.n) else tr("{0}: fuera de la lista de {1}.", c.n, d.name)) { it.takeFromDeck(id, c.n, 1, c.s) } }, Modifier.size(42.dp)) { Icon(Icons.Default.Remove, tr("Quitar {0}", c.n)) }
                            Text("${c.q}", Modifier.widthIn(min = 18.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                            IconButton(onClick = { app.change(tr("{0}: una más.", c.n)) { it.addToDeck(id, c.n, 1, c.s) } }, Modifier.size(42.dp)) { Icon(Icons.Default.Add, tr("Una más de {0}", c.n)) }
                        }
                    }
                }
                if (i < sc.cards.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Ink.line)
            }
        }
    }
}

/** La carta está en varios decks: elige de cuál sacarla. */
@Composable
private fun TakeFrom(app: AppState, k: String, name: String, spots: List<Use>, close: () -> Unit, pick: (Use) -> Unit) = com.mazoteca.app.ui.ModalSheet(close) {
    Text(tr("¿De qué deck la sacas?"), fontSize = 22.sp, fontWeight = FontWeight.Black); Status(tr("{0} está en {1}. El que elijas se queda sin ella.", name, plural(spots.size, tr("deck"), tr("decks"))))
    spots.forEach { u -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ink.surface).clickable(role = Role.Button) { pick(u) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        commanderOf(u.deck)?.let { CardPic(app.imageFor(it.n), it.n, Modifier.width(40.dp), deckColor(u.deck)) }
        Column(Modifier.weight(1f)) { Text(u.deck.name, fontWeight = FontWeight.Bold); Status(tr(u.deck.fmt) + if (u.q > 1) " · " + plural(u.q, tr("copia"), tr("copias")) else "") } } }
}

/** Dónde están las copias de esa carta y lo que puedes hacer con ellas. */
@Composable
private fun CardState(app: AppState, d: Deck, c: DeckCard, edit: Boolean) {
    val x = app.x; val id = d.id; val k = keyOf(c.n); val h = if (d.built) d.alloc[k] ?: 0 else 0; val need = x.needs[id]?.get(k)?.q ?: c.q
    val spots = x.used[k].orEmpty().filter { it.deck.id != id }; val others = deckNames(spots); var from by remember { mutableStateOf(false) }
    val fr = maxOf(0, x.free(k)); val left = need - h
    val (txt, col) = when {
        d.isMaybe(c) -> if (fr > 0) plural(fr, tr("libre"), tr("libres")) to Ink.ok else (if ((x.own[k] ?: 0) > 0) tr("En uso") else tr("No la tienes")) to Ink.mut
        d.built && left <= 0 -> tr("En el deck") to Ink.ok
        d.built && fr > 0 -> (if (fr >= left) tr("Libre, falta meterla") else tr("Faltan {0}; {1} libre{2}", left, fr, if (fr > 1) "s" else "")) to Ink.ok
        !d.built && fr >= need -> tr("Libre") to Ink.ok
        !d.built && fr > 0 -> tr("{0} de {1} libres", fr, need) to Ink.hot
        others.isNotEmpty() -> (if (d.built) tr("Faltan {0} · en {1}", left, others) else tr("En {0}", others)) to Ink.hot
        (x.own[k] ?: 0) == 0 -> tr("No la tienes") to Ink.hot
        else -> tr("Faltan {0}", left) to Ink.hot
    }
    Status(txt, col)
    if (edit) return
    val lack = if (d.isMaybe(c)) maxOf(0, c.q - (x.own[k] ?: 0)) else if (fr > 0 || others.isNotEmpty()) 0 else maxOf(0, left)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (d.isMaybe(c)) Chip(tr("Al deck"), tr("Pasar {0} al deck", c.n)) { app.change(tr("{0}: ya está en la lista de {1}.", c.n, d.name)) { it.moveInDeck(id, c.n, "S", "", c.q) } }
        else if (d.built && left > 0 && (fr > 0 || others.isNotEmpty())) Chip(if (fr > 0) tr("Meter") else tr("Traer"), (if (fr > 0) tr("Meter ") else tr("Traer ")) + c.n) { if (fr <= 0 && spots.size > 1) from = true else app.change(tr("{0}: ya está en {1}.", c.n, d.name)) { it.putCard(id, k) } }
        if (from) TakeFrom(app, k, c.n, spots, { from = false }) { u -> app.change(tr("{0}: ya está en {1}. Salió de {2}.", c.n, d.name, u.deck.name)) { it.putCard(id, k, u.deck.id) }; from = false }
        if (lack > 0) Chip(if (lack > 1) tr("Tengo {0}", lack) else tr("La tengo"), tr("Ya tengo {0}, agregar a mi colección", c.n), Ink.acc) { app.change(tr("{0}: agregada a tu colección{1}.", c.n, if (d.built && !d.isMaybe(c)) tr(" y a {0}", d.name) else "")) { it.haveCards(id, listOf(c.n to lack)) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeckInfo(app: AppState, nav: Nav, d: Deck, build: () -> Unit, onDelete: () -> Unit) {
    val id = d.id; val s = app.x.stat(d); val cmd = commanderOf(d); val v = app.deckValue(d)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (cmd != null) CardPic(app.imageFor(cmd.n), cmd.n, Modifier.width(120.dp).clickable { nav.go(Route.CardView(keyOf(cmd.n), fromDeck = id)) }, deckColor(d))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (d.built) tr("Armado con {0} de {1}", s.have, s.total) else tr("En tu lista, {0}", plural(s.total, tr("carta"), tr("cartas"))), fontWeight = FontWeight.Bold)
                LinearProgressIndicator({ if (s.total > 0) s.have.toFloat() / s.total else 0f }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Ink.acc, trackColor = Ink.surface)
                if (s.have < s.total) Status((if (d.built) tr("Lo que falta: ") else "") + tr("{0}, {1} en otros decks, {2} que no tienes", plural(s.free, tr("libre"), tr("libres")), s.busy, s.miss))
                v?.let { Text(tr("Vale {0}", money(it.first)), fontWeight = FontWeight.Bold, fontSize = 18.sp); Text(if (it.second > 0.5) tr("Por comprar {0}", money(it.second)) else tr("Ya tienes todas"), color = if (it.second > 0.5) Ink.hot else Ink.ok, fontSize = 14.sp) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BuildButtons(app, d, build)
            if (d.built) Secondary(tr("Desarmar")) { app.change(tr("{0}: desarmado. Sus cartas quedaron libres.", d.name)) { it.unbuild(id) } }
            if (d.cards.isNotEmpty()) Secondary(tr("Ideas para completar")) { nav.go(Route.DeckIdeas(id)) }
            if (d.cards.isNotEmpty()) { Secondary(tr("Simular partida")) { nav.go(Route.Simulate(id)) }; Secondary(tr("Simulación automática")) { nav.go(Route.AutoSim(id)) } }
            Secondary(tr("Editar")) { nav.go(Route.DeckEdit(id)) }
            Secondary(tr("Compartir")) { shareText(d.name, shareLink(d)) }
            Secondary(tr("Eliminar"), color = Ink.hot, onClick = onDelete)
        }
        RulesPanel(app, nav, d)
        Spacer(Modifier.height(16.dp))
    }
}
