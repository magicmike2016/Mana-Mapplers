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

private enum class DeckSort(val label: String) { Tipo("Por tipo"), Nombre("Por nombre"), Costo("Por costo"), Precio("Por precio") }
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
    fun build() { val p = x.plan(d); if (p.take.isEmpty() && p.miss.isEmpty()) app.change("${d.name}: armado completo.") { it.build(id) } else plan = p }
    LaunchedEffect(Unit) { if (route.build && !route.asked) { route.asked = true; build() } }
    // costos, tipos y colores de las cartas
    LaunchedEffect(d.cards.map { it.n }.toSet()) { try { app.oracle.load(d.cards.map { it.n }) } catch (e: CancellationException) { throw e } catch (e: Exception) {} }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
            IconButton(onClick = nav.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Regresar") }
            Column(Modifier.fillMaxWidth().padding(horizontal = 52.dp).padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(d.name, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Status("${d.fmt} · ${plural(d.main().sumOf { it.q }, "carta", "cartas")}"); Pips(remember(d.cards, info) { deckColors(d, info) }, label = "Colores") }
            }
            Box(Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Más opciones") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Editar") }, onClick = { menu = false; nav.go(Route.DeckEdit(id)) })
                    DropdownMenuItem({ Text("Compartir enlace") }, onClick = { menu = false; shareText(d.name, shareLink(d)) })
                    DropdownMenuItem({ Text("Compartir como texto") }, onClick = { menu = false; shareText(d.name, deckText(d)) })
                    DropdownMenuItem({ Text("Exportar .txt") }, onClick = { menu = false; shareFile(fileName(d.name, "txt"), "text/plain", deckText(d) + "\n") })
                    DropdownMenuItem({ Text("Exportar .csv") }, onClick = { menu = false; shareFile(fileName(d.name, "csv"), "text/csv", "\uFEFF" + deckCsv(d, x)) })
                    DropdownMenuItem({ Text("Eliminar deck", color = Ink.hot) }, onClick = { menu = false; askDel = true })
                }
            }
        }
        TabRow(tab, containerColor = Ink.bg, contentColor = Ink.acc, divider = { HorizontalDivider(color = Ink.line) }) {
            listOf("Cartas" to Icons.Outlined.Style, "Análisis" to Icons.Outlined.BarChart, "Información" to Icons.Outlined.Info).forEachIndexed { i, (t, ic) ->
                Tab(tab == i, { tab = i; edit = false; sel = emptySet() }, text = { Text(t, fontSize = 13.sp, maxLines = 1) }, icon = { Icon(ic, null, Modifier.size(22.dp)) }, selectedContentColor = Ink.acc, unselectedContentColor = Ink.mut)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                0 -> DeckCards(app, nav, d, edit, sel, { edit = it; sel = emptySet() }, { sel = it }, { tab = 2 }, ::build)
                1 -> if (d.cards.isEmpty()) Text("Agrega cartas para ver el análisis.", Modifier.padding(16.dp), color = Ink.mut) else AnalysisBody(app, nav, remember(route) { route.analysis ?: AnalysisModel(app, id, null).also { route.analysis = it } }, true)
                else -> DeckInfo(app, nav, d, ::build) { askDel = true }
            }
        }
        if (edit && sel.isNotEmpty()) {
            val side = if (d.fmt == "Commander") "posibles" else "sideboard"; val up = sel.all { it.endsWith("|S") }; val n = sel.size
            SelectionBar(plural(n, "seleccionada", "seleccionadas"), { sel = emptySet() }) {
                Secondary(if (up) "Al deck" else "A $side") { val z = sel.filter { !it.endsWith("|C") }.toSet(); app.change("${plural(z.size, "carta pasó", "cartas pasaron")} ${if (up) "al deck" else "a $side"}.") { it.moveAll(id, id, z, if (up) "" else "S") }; sel = emptySet() }
                Secondary("A otro deck") { moving = true }
                Secondary("Quitar", color = Ink.hot) { val z = sel; app.change("${plural(n, "carta quitada", "cartas quitadas")} de ${d.name}. Siguen en tu colección.") { it.dropAll(id, z) }; sel = emptySet() }
            }
        }
    }
    if (moving) DeckPicker(app, "Mover ${plural(sel.size, "carta", "cartas")} a otro deck", id, { moving = false }) { to, sec -> val z = sel; app.change("${plural(z.size, "carta movida", "cartas movidas")} a ${app.store.decks[to]?.name}.") { it.moveAll(id, to, z, sec) }; sel = emptySet(); moving = false }
    plan?.let { p ->
        var on by remember(p) { mutableStateOf(setOf<Int>()) }; var have by remember(p) { mutableStateOf(false) }; val lack = remember(p) { app.lacking(d) }
        com.mazoteca.app.life.ModalSheet({ plan = null }) {
            Text("Armar ${d.name}", fontSize = 22.sp, fontWeight = FontWeight.Black); Status("Tienes ${p.ready} de ${p.total} cartas listas.")
            if (p.take.isNotEmpty()) {
                Text("${p.take.sumOf { it.q }} están en otro deck. Marca las que vas a sacar de ahí:", fontWeight = FontWeight.Bold)
                if (p.take.size > 1) Row(Modifier.clickable { on = if (on.size == p.take.size) emptySet() else p.take.indices.toSet() }, verticalAlignment = Alignment.CenterVertically) { Checkbox(on.size == p.take.size, null); Text("Todas", Modifier.padding(8.dp), fontWeight = FontWeight.Bold) }
                p.take.forEachIndexed { i, t -> Row(Modifier.fillMaxWidth().clickable { on = if (i in on) on - i else on + i }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(i in on, null); Column(Modifier.padding(start = 8.dp)) { Text("${t.q} ${x.nameOf(t.k)}"); Status("${t.from.name} se queda sin ella") } } }
            }
            if (p.miss.isNotEmpty()) { Text("No las tienes", fontWeight = FontWeight.Bold); Status(p.miss.joinToString { "${it.second} ${x.nameOf(it.first)}" })
                if (lack.isNotEmpty()) Row(Modifier.fillMaxWidth().clickable { have = !have }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(have, null); Column(Modifier.padding(start = 8.dp)) { Text("Ya las tengo"); Status("Las agrega a tu colección y las mete al deck") } } }
            Primary("Armar con lo que hay", Modifier.fillMaxWidth()) { val t = p.take.filterIndexed { i, _ -> i in on }; val h = if (have) lack else emptyList(); app.change("${d.name}: armado con ${p.ready + t.sumOf { it.q } + h.sumOf { it.second }} de ${p.total} cartas.") { it.release(t).haveCards(id, h).build(id) }; plan = null }
        }
    }
    if (askDel) AlertDialog({ askDel = false }, title = { Text("¿Eliminar ${d.name}?") }, text = { Text("Se borra la lista del deck. Tus cartas se quedan en tu colección.") },
        confirmButton = { TextButton(onClick = { askDel = false; app.change("${d.name}: eliminado.") { it.deleteDeck(id) }; nav.back() }) { Text("Eliminar", color = Ink.hot) } },
        dismissButton = { TextButton(onClick = { askDel = false }) { Text("Cancelar") } })
}


/** Cartas de la lista que no están en la colección ni en otro deck. */
private fun AppState.lacking(d: Deck) = x.plan(d).miss.filter { (k, _) -> k.isNotEmpty() && oracle.info[k]?.miss != true }.map { (k, q) -> (d.cards.firstOrNull { keyOf(it.n) == k }?.n ?: k) to q }

@Composable
private fun HaveSheet(app: AppState, d: Deck, close: () -> Unit) {
    val l = remember { app.lacking(d).sortedBy { it.first } }; var on by remember { mutableStateOf(l.indices.toSet()) }
    com.mazoteca.app.life.ModalSheet(close) {
        Text("¿Cuáles ya tienes?", fontSize = 22.sp, fontWeight = FontWeight.Black)
        Status("Se agregan a tu colección${if (d.built) " y quedan metidas en ${d.name}" else ""}. Desmarca las que no tengas. La edición la eliges después en la ficha de cada carta.")
        Primary("Agregar a mi colección", Modifier.fillMaxWidth()) { val z = l.filterIndexed { i, _ -> i in on }; if (z.isNotEmpty()) app.change("${plural(z.sumOf { it.second }, "carta agregada", "cartas agregadas")} a tu colección.") { it.haveCards(d.id, z) }; close() }
        if (l.size > 1) Row(Modifier.fillMaxWidth().clickable { on = if (on.size == l.size) emptySet() else l.indices.toSet() }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(on.size == l.size, null); Text("Todas", Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold) }
        l.forEachIndexed { i, (n, q) -> Row(Modifier.fillMaxWidth().clickable { on = if (i in on) on - i else on + i }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(i in on, null); Text("$q $n", Modifier.padding(start = 8.dp)) } }
    }
}

/** Armar, meter lo que ya está libre o desarmar. */
@Composable
private fun BuildButtons(app: AppState, d: Deck, build: () -> Unit) {
    val s = app.x.stat(d)
    if (d.built) {
        if (s.free > 0) Primary("Meter ${plural(s.free, "libre", "libres")}") { app.change("${d.name}: ${plural(s.free, "carta metida", "cartas metidas")}.") { it.build(d.id) } }
        else if (s.have < s.total && s.busy > 0) Primary("Completar") { build() }
    } else if (s.total > 0) Primary("Armar con ${plural(s.free, "libre", "libres")}") { build() }
}

@Composable
private fun Chip(text: String, desc: String, color: Color = Ink.ink, onClick: () -> Unit) = Text(text, Modifier.clip(CircleShape).background(Ink.chip).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = desc }.padding(horizontal = 12.dp, vertical = 6.dp), color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeckCards(app: AppState, nav: Nav, d: Deck, edit: Boolean, sel: Set<String>, onEdit: (Boolean) -> Unit, onSel: (Set<String>) -> Unit, toInfo: () -> Unit, build: () -> Unit) {
    val id = d.id; val x = app.x; val info = app.oracle.info; val s = x.stat(d); val cmdr = d.fmt == "Commander"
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
        add(Section("Comandante", "C", good.filter { it.s == "C" }))
        if (sort == DeckSort.Tipo) { val by = main.groupBy { app.typeOf(keyOf(it.n)) }; TYPES.forEach { (t, l) -> add(Section(l, t, by[t].orEmpty())) }; add(Section(if (by.keys == setOf("")) "Deck" else "Por revisar", "?", by[""].orEmpty())) }
        else add(Section("Deck", "D", main))
        add(Section("No reconocidas", "X", bad)); add(Section(if (cmdr) "Posibles cartas" else "Sideboard", "S", good.filter { it.s == "S" }))
    }.map { it.copy(cards = it.cards.sortedWith(order)) }.filter { it.cards.isNotEmpty() }
    val refs = sections.filter { it.kind != "X" }.flatMap { it.cards }.map { CardRef(keyOf(it.n)) }
    val rules = remember(d, x, info) { if (cmdr && d.main().isNotEmpty()) commanderRules(d, x, info).issues.size else 0 }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 30.dp)) {
        item { Column(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(Ink.surface).border(1.dp, Ink.chip, CircleShape).clickable(role = Role.Button) { nav.go(Route.DeckAdd(id)) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.Default.Search, null, tint = Ink.mut); Text("Añade cartas", color = Ink.mut) }
                FilledIconButton(onClick = { nav.go(Route.Scan(id)) }, Modifier.size(48.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Ink.acc, contentColor = Ink.onAcc)) { Icon(Icons.Default.PhotoCamera, "Escanear cartas") }
            }
            if (rules > 0) Text("⚠ ${plural(rules, "aviso", "avisos")} de reglas · Ver", Modifier.fillMaxWidth().clip(CircleShape).background(Ink.surface).clickable(role = Role.Button, onClick = toInfo).padding(horizontal = 16.dp, vertical = 12.dp), color = Ink.hot, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (d.cards.isEmpty()) Text("Este deck todavía no tiene cartas. Búscalas, escanéalas, o pega una lista en ⋮ → Editar.", color = Ink.mut)
            else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (!d.built) "Desarmado" else if (s.have >= s.total) "Armado completo" else "Armado con ${s.have} de ${s.total}", Modifier.weight(1f), color = if (d.built && s.have >= s.total) Ink.ok else Ink.mut, fontWeight = FontWeight.SemiBold)
                    BuildButtons(app, d, build)
                }
                if (lack > 0) Text("${plural(lack, "carta no está", "cartas no están")} en tu colección · Ya las tengo", Modifier.fillMaxWidth().clip(CircleShape).background(Ink.surface).clickable(role = Role.Button) { asking = true }.padding(horizontal = 16.dp, vertical = 12.dp), color = Ink.acc, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box { TextButton(onClick = { sorts = true }, contentPadding = PaddingValues(0.dp, 8.dp, 8.dp, 8.dp)) { Icon(Icons.Default.SwapVert, "Ordenar", Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text(sort.label) }
                        DropdownMenu(sorts, { sorts = false }) { DeckSort.entries.forEach { o -> DropdownMenuItem({ Text(o.label, color = if (o == sort) Ink.acc else Ink.ink) }, onClick = { sort = o; sorts = false }) } } }
                    Spacer(Modifier.weight(1f)); TextButton(onClick = { onEdit(!edit) }) { Text(if (edit) "Terminar" else "Seleccionar") }
                }
            }
        } }
        if (cmdr && d.cards.isNotEmpty() && d.cards.none { it.s == "C" }) item { Column(Modifier.padding(16.dp)) { Secondary("Elegir comandante", Modifier.fillMaxWidth()) { nav.go(Route.CommanderPick(id)) } } }
        var first = 0
        sections.forEach { sc ->
            val base = first; if (sc.kind != "X") first += sc.cards.size
            item { Row(Modifier.fillMaxWidth().padding(top = 12.dp).background(Ink.surface).heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(sc.title, Modifier.weight(1f), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                if (sc.kind == "C") TextButton(onClick = { nav.go(Route.CommanderPick(id)) }) { Text("Cambiar") }
                else Column(horizontalAlignment = Alignment.End) { Status(plural(sc.cards.sumOf { it.q }, "carta", "cartas"), Ink.ink); val t = sc.cards.mapNotNull { c -> price(c)?.let { it * c.q } }; if (t.isNotEmpty()) app.mxn(t.sum())?.let { Status(it) } }
            } }
            if (sc.kind == "X") item { Status("Scryfall no encuentra estos nombres. Suele ser texto que venía en una lista pegada, o una carta mal escrita.", modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            itemsIndexed(sc.cards) { i, c ->
                val k = keyOf(c.n); val sk = k + "|" + c.s; val isBad = sc.kind == "X"
                val toggle = { onSel(if (sk in sel) sel - sk else sel + sk) }
                Row(Modifier.fillMaxWidth().combinedClickable(enabled = !isBad || edit, onLongClick = if (edit) null else ({ onEdit(true); onSel(setOf(sk)) }), onLongClickLabel = "Seleccionar") { if (edit) toggle() else nav.go(Route.CardView(k, fromDeck = id, list = refs, start = base + i)) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (edit) Checkbox(sk in sel, { toggle() }, Modifier.semantics { contentDescription = "Seleccionar ${c.n}" })
                    if (!isBad) { Box(Modifier.width(84.dp).height(62.dp).clip(RoundedCornerShape(8.dp)).background(deckColor(d).copy(alpha = .4f))) {
                        app.artFor(c.n)?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        app.mxn(price(c))?.let { Text(it.removeSuffix(" MXN"), Modifier.align(Alignment.BottomEnd).padding(3.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xD9050B0E)).padding(horizontal = 6.dp, vertical = 1.dp), color = Color.White, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold) }
                    }; Spacer(Modifier.width(12.dp)) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text((if (edit) "${c.q} " else "") + c.n.ifBlank { "(sin nombre)" }, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp, maxLines = if (isBad) 3 else 2, overflow = TextOverflow.Ellipsis)
                        if (!isBad) { Pips(info[k]?.mc ?: ""); CardState(app, d, c, edit) }
                    }
                    if (!edit) {
                        if (isBad) TextButton(onClick = { app.change("Quitado de la lista de ${d.name}.") { it.dropAll(id, setOf(sk)) } }, Modifier.semantics { contentDescription = "Quitar ${c.n.take(40)}" }) { Text("Quitar", color = Ink.hot, fontWeight = FontWeight.Bold) }
                        else {
                            IconButton(onClick = { app.change(if (c.q > 1) "${c.n}: una menos." else "${c.n}: fuera de la lista de ${d.name}.") { it.takeFromDeck(id, c.n, 1, c.s) } }, Modifier.size(42.dp)) { Icon(Icons.Default.Remove, "Quitar ${c.n}") }
                            Text("${c.q}", Modifier.widthIn(min = 18.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                            IconButton(onClick = { app.change("${c.n}: una más.") { it.addToDeck(id, c.n, 1, c.s) } }, Modifier.size(42.dp)) { Icon(Icons.Default.Add, "Una más de ${c.n}") }
                        }
                    }
                }
                if (i < sc.cards.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Ink.line)
            }
        }
    }
}

/** Dónde están las copias de esa carta y lo que puedes hacer con ellas. */
@Composable
private fun CardState(app: AppState, d: Deck, c: DeckCard, edit: Boolean) {
    val x = app.x; val id = d.id; val k = keyOf(c.n); val h = if (d.built) d.alloc[k] ?: 0 else 0; val need = x.needs[id]?.get(k)?.q ?: c.q
    val others = x.used[k].orEmpty().filter { it.deck.id != id }.joinToString { it.deck.name }
    val fr = maxOf(0, x.free(k)); val left = need - h
    val (txt, col) = when {
        d.isMaybe(c) -> if (fr > 0) plural(fr, "libre", "libres") to Ink.ok else (if ((x.own[k] ?: 0) > 0) "En uso" else "No la tienes") to Ink.mut
        d.built && left <= 0 -> "En el deck" to Ink.ok
        d.built && fr > 0 -> (if (fr >= left) "Libre, falta meterla" else "Faltan $left; $fr libre${if (fr > 1) "s" else ""}") to Ink.ok
        !d.built && fr >= need -> "Libre" to Ink.ok
        !d.built && fr > 0 -> "$fr de $need libres" to Ink.hot
        others.isNotEmpty() -> (if (d.built) "Faltan $left · en $others" else "En $others") to Ink.hot
        (x.own[k] ?: 0) == 0 -> "No la tienes" to Ink.hot
        else -> "Faltan $left" to Ink.hot
    }
    Status(txt, col)
    if (edit) return
    val lack = if (d.isMaybe(c)) maxOf(0, c.q - (x.own[k] ?: 0)) else if (fr > 0 || others.isNotEmpty()) 0 else maxOf(0, left)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (d.isMaybe(c)) Chip("Al deck", "Pasar ${c.n} al deck") { app.change("${c.n}: ya está en la lista de ${d.name}.") { it.moveInDeck(id, c.n, "S", "", c.q) } }
        else if (d.built && left > 0 && (fr > 0 || others.isNotEmpty())) Chip(if (fr > 0) "Meter" else "Traer", (if (fr > 0) "Meter " else "Traer ") + c.n) { app.change("${c.n}: ya está en ${d.name}.") { it.putCard(id, k) } }
        if (lack > 0) Chip(if (lack > 1) "Tengo $lack" else "La tengo", "Ya tengo ${c.n}, agregar a mi colección", Ink.acc) { app.change("${c.n}: agregada a tu colección${if (d.built && !d.isMaybe(c)) " y a ${d.name}" else ""}.") { it.haveCards(id, listOf(c.n to lack)) } }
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
                Text(if (d.built) "Armado con ${s.have} de ${s.total}" else "En tu lista, ${plural(s.total, "carta", "cartas")}", fontWeight = FontWeight.Bold)
                LinearProgressIndicator({ if (s.total > 0) s.have.toFloat() / s.total else 0f }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Ink.acc, trackColor = Ink.surface)
                if (s.have < s.total) Status((if (d.built) "Lo que falta: " else "") + "${plural(s.free, "libre", "libres")}, ${s.busy} en otros decks, ${s.miss} que no tienes")
                v?.let { Text("Vale ${money(it.first)}", fontWeight = FontWeight.Bold, fontSize = 18.sp); Text(if (it.second > 0.5) "Por comprar ${money(it.second)}" else "Ya tienes todas", color = if (it.second > 0.5) Ink.hot else Ink.ok, fontSize = 14.sp) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BuildButtons(app, d, build)
            if (d.built) Secondary("Desarmar") { app.change("${d.name}: desarmado. Sus cartas quedaron libres.") { it.unbuild(id) } }
            if (d.cards.isNotEmpty() && d.fmt == "Commander") Secondary("Ideas para completar") { nav.go(Route.DeckIdeas(id)) }
            if (d.cards.isNotEmpty()) Secondary("Simular partida") { nav.go(Route.Simulate(id)) }
            Secondary("Editar") { nav.go(Route.DeckEdit(id)) }
            Secondary("Compartir") { shareText(d.name, shareLink(d)) }
            Secondary("Eliminar", color = Ink.hot, onClick = onDelete)
        }
        if (d.fmt == "Commander") RulesPanel(app, nav, d)
        Spacer(Modifier.height(16.dp))
    }
}
