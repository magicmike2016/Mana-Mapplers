package com.mazoteca.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*

@Composable
fun DecksScreen(app: AppState, nav: Nav) {
    val x = app.x
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text("Tus decks", fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 4.dp))
                Status("Los armados ocupan cartas. Los que están en lista solo guardan la lista.")
                Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Primary("+ Deck") { nav.go(Route.DeckEdit(null)) }
                    Secondary("Arma tu mazo") { nav.go(Route.Build) }
                    Secondary("Choques ${x.clashes().size}") { nav.go(Route.List("choques")) }
                }
                if (x.decks.isEmpty()) Text("Todavía no tienes decks.", color = Ink.mut, modifier = Modifier.padding(top = 16.dp))
            }
        }
        items(x.decks, key = { it.id }) { d ->
            val cmd = commanderOf(d); val s = x.stat(d); val (st, c) = app.deckStatus(d)
            Column(Modifier.clip(RoundedCornerShape(14.dp)).background(deckColor(d).copy(alpha = if (d.built) .55f else .18f)).clickable { nav.go(Route.DeckView(d.id)) }.padding(10.dp)) {
                CardPic(cmd?.let { app.imageFor(it.n) }, cmd?.n ?: d.name, Modifier.fillMaxWidth(), deckColor(d), dim = !d.built)
                Text(d.name, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                Status("${d.fmt}, ${plural(s.total, "carta", "cartas")}")
                app.deckValue(d)?.let { Text("Vale ${money(it.first)}", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                Status(st, c)
                if (d.fmt == "Commander" && d.cards.isNotEmpty() && remember(d, app.oracle.info) { commanderRules(d, x, app.oracle.info).issues.isNotEmpty() }) Status("⚠ Revisa reglas", Ink.hot)
            }
        }
    }
}

@Composable
fun DeckScreen(app: AppState, nav: Nav, route: Route.DeckView) {
    val id = route.id
    val d = app.store.decks[id] ?: run { LaunchedEffect(Unit) { nav.back() }; return }
    val x = app.x; val s = x.stat(d); val cmd = commanderOf(d); val v = app.deckValue(d)
    var menu by remember { mutableStateOf(false) }
    var askDel by remember { mutableStateOf(false) }
    var edit by rememberSaveable { mutableStateOf(false) }
    var sel by remember { mutableStateOf(setOf<String>()) }
    var moving by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<BuildPlan?>(null) }
    fun build() { val p = x.plan(d); if (p.take.isEmpty() && p.miss.isEmpty()) app.change("${d.name}: armado completo.") { it.build(id) } else plan = p }
    LaunchedEffect(Unit) { if (route.build && !route.asked) { route.asked = true; build() } }
    Column(Modifier.fillMaxSize()) {
        Bar(d.name, nav.back) {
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
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 30.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (cmd != null) CardPic(app.imageFor(cmd.n), cmd.n, Modifier.width(110.dp).clickable { nav.go(Route.CardView(keyOf(cmd.n), fromDeck = id)) }, deckColor(d))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (d.built) "Armado con ${s.have} de ${s.total}" else "En tu lista, ${plural(s.total, "carta", "cartas")}", fontWeight = FontWeight.Bold)
                        LinearProgressIndicator({ if (s.total > 0) s.have.toFloat() / s.total else 0f }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Ink.acc, trackColor = Ink.surface)
                        Status(d.fmt)
                        v?.let { Text("Vale ${money(it.first)}", fontWeight = FontWeight.Bold); Text(if (it.second > 0.5) "Por comprar ${money(it.second)}" else "Ya tienes todas", color = if (it.second > 0.5) Ink.hot else Ink.ok, fontSize = 14.sp) }
                    }
                }
                Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (d.built) {
                        if (s.free > 0) Primary("Meter ${plural(s.free, "libre", "libres")}") { app.change("${d.name}: ${plural(s.free, "carta metida", "cartas metidas")}.") { it.build(id) } }
                        else if (s.have < s.total && s.busy > 0) Primary("Completar") { build() }
                        Secondary("Desarmar") { app.change("${d.name}: desarmado. Sus cartas quedaron libres.") { it.unbuild(id) } }
                    } else if (s.total > 0) Primary("Armar con ${plural(s.free, "libre", "libres")}") { build() }
                }
            }
            item {
                Primary("+ Agregar cartas", Modifier.fillMaxWidth()) { nav.go(Route.DeckAdd(id)) }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Secondary("Escanear", Modifier.weight(1f)) { nav.go(Route.Scan(id)) }
                    if (d.cards.isNotEmpty()) Secondary(if (edit) "Terminar" else "Quitar o mover", Modifier.weight(1f), if (edit) Ink.acc else Ink.ink) { edit = !edit; sel = emptySet() }
                }
                if (d.cards.isNotEmpty()) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Secondary("Análisis", Modifier.weight(1f)) { nav.go(Route.Analysis(id)) }
                    if (d.fmt == "Commander") Secondary("Ideas", Modifier.weight(1f)) { nav.go(Route.DeckIdeas(id)) }
                }
                if (d.cards.isNotEmpty()) Secondary("Simular partida", Modifier.fillMaxWidth().padding(top = 8.dp)) { nav.go(Route.Simulate(id)) }
                if (d.fmt == "Commander") RulesPanel(app, nav, d)
                if (d.cards.isEmpty()) Text("Este deck todavía no tiene cartas. Búscalas, escanéalas, o pega una lista en ⋮ → Editar.", Modifier.padding(top = 16.dp), color = Ink.mut)
            }
            val main = d.cards.filter { it.s == "" }.groupBy { app.typeOf(keyOf(it.n)) }
            val groups = listOf("Comandante" to d.cards.filter { it.s == "C" }) + TYPES.map { (t, l) -> l to main[t].orEmpty() } + listOf((if (main.keys == setOf("")) "Deck" else "Otras") to main[""].orEmpty(), (if (d.fmt == "Commander") "Posibles cartas" else "Sideboard") to d.cards.filter { it.s == "S" })
            val shown = groups.map { (t, cs) -> t to cs.sortedBy { it.n } }.filter { it.second.isNotEmpty() }
            val refs = shown.flatMap { it.second }.map { CardRef(keyOf(it.n)) }
            if (d.fmt == "Commander" && d.cards.isNotEmpty() && d.cards.none { it.s == "C" }) item { SectionTitle("Comandante · 0"); Secondary("Elegir comandante", Modifier.fillMaxWidth()) { nav.go(Route.CommanderPick(id)) } }
            var first = 0
            shown.forEach { (title, cs) ->
                val base = first; first += cs.size
                item { SectionTitle("$title · ${cs.sumOf { it.q }}") { if (title == "Comandante") TextButton(onClick = { nav.go(Route.CommanderPick(id)) }) { Text("Cambiar") } } }
                itemsIndexed(cs) { i, c ->
                    val k = keyOf(c.n); val h = if (d.built) d.alloc[k] ?: 0 else 0; val need = x.needs[id]?.get(k)?.q ?: c.q
                    val others = x.used[k].orEmpty().filter { it.deck.id != id }.joinToString { it.deck.name }
                    val fr = maxOf(0, x.free(k)); val left = need - h
                    val sk = k + "|" + c.s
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
                    Row(Modifier.fillMaxWidth().clickable { if (edit) sel = if (sk in sel) sel - sk else sel + sk else nav.go(Route.CardView(k, fromDeck = id, list = refs, start = base + i)) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (edit) Checkbox(sk in sel, { sel = if (it) sel + sk else sel - sk }, Modifier.semantics { contentDescription = "Seleccionar ${c.n}" }) else Text("${c.q}", Modifier.width(30.dp), color = Ink.mut)
                        Column(Modifier.weight(1f)) { Text((if (edit) "${c.q} " else "") + c.n, fontWeight = FontWeight.SemiBold); Status(txt, col) }
                        if (!edit) {
                            if (d.built && !d.isMaybe(c) && left > 0 && (fr > 0 || others.isNotEmpty())) TextButton(onClick = { app.change("${c.n}: ya está en ${d.name}.") { it.putCard(id, k) } }) { Text(if (fr > 0) "Meter" else "Traer") }
                            app.mxn(app.oneUsd(k))?.let { Status(it) }
                        } else {
                            IconButton(onClick = { app.change("${c.n}: quitada.") { it.takeFromDeck(id, c.n, 1, c.s) } }) { Icon(Icons.Default.Remove, "Quitar ${c.n}") }
                            IconButton(onClick = { app.change("${c.n}: una más.") { it.addToDeck(id, c.n, 1, c.s) } }) { Icon(Icons.Default.Add, "Una más de ${c.n}") }
                        }
                    }
                    HorizontalDivider(color = Ink.line)
                }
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
        var on by remember(p) { mutableStateOf(setOf<Int>()) }
        com.mazoteca.app.life.ModalSheet({ plan = null }) {
            Text("Armar ${d.name}", fontSize = 22.sp, fontWeight = FontWeight.Black); Status("Tienes ${p.ready} de ${p.total} cartas listas.")
            if (p.take.isNotEmpty()) {
                Text("${p.take.sumOf { it.q }} están en otro deck. Marca las que vas a sacar de ahí:", fontWeight = FontWeight.Bold)
                if (p.take.size > 1) Row(Modifier.clickable { on = if (on.size == p.take.size) emptySet() else p.take.indices.toSet() }, verticalAlignment = Alignment.CenterVertically) { Checkbox(on.size == p.take.size, null); Text("Todas", Modifier.padding(8.dp), fontWeight = FontWeight.Bold) }
                p.take.forEachIndexed { i, t -> Row(Modifier.fillMaxWidth().clickable { on = if (i in on) on - i else on + i }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(i in on, null); Column(Modifier.padding(start = 8.dp)) { Text("${t.q} ${x.nameOf(t.k)}"); Status("${t.from.name} se queda sin ella") } } }
            }
            if (p.miss.isNotEmpty()) { Text("No las tienes", fontWeight = FontWeight.Bold); Status(p.miss.joinToString { "${it.second} ${x.nameOf(it.first)}" }) }
            Primary("Armar con lo que hay", Modifier.fillMaxWidth()) { val t = p.take.filterIndexed { i, _ -> i in on }; app.change("${d.name}: armado con ${p.ready + t.sumOf { it.q }} de ${p.total} cartas.") { it.release(t).build(id) }; plan = null }
        }
    }
    if (askDel) AlertDialog({ askDel = false }, title = { Text("¿Eliminar ${d.name}?") }, text = { Text("Se borra la lista del deck. Tus cartas se quedan en tu colección.") },
        confirmButton = { TextButton(onClick = { askDel = false; app.change("${d.name}: eliminado.") { it.deleteDeck(id) }; nav.back() }) { Text("Eliminar", color = Ink.hot) } },
        dismissButton = { TextButton(onClick = { askDel = false }) { Text("Cancelar") } })
}

fun fileName(n: String, ext: String) = (normalizeNfd(n).replace(Regex("\\p{Mn}+"), "").replace(Regex("[^A-Za-z0-9 _-]+"), " ").trim().replace(Regex("\\s+"), " ").ifEmpty { "deck" }) + ".$ext"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeckEditScreen(app: AppState, nav: Nav, id: String?) {
    val d = id?.let { app.store.decks[it] }
    var name by remember { mutableStateOf(d?.name ?: "") }
    var fmt by remember { mutableStateOf(d?.fmt ?: "Commander") }
    var col by remember { mutableStateOf(d?.col ?: (app.store.decks.size % DECK_COLORS.size)) }
    var list by remember { mutableStateOf(d?.let { deckText(it) } ?: "") }
    var built by remember { mutableStateOf(0) }
    var err by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        Bar(if (d != null) "Editar deck" else "Agregar deck", nav.back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true)
            Text("Formato", fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FORMATS.forEach { f -> Pill(f, fmt == f) { fmt = f } } }
            Text("Color de la caja", fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DECK_COLORS.forEachIndexed { i, c -> Box(Modifier.size(40.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(c)).clickable { col = i }.then(if (col == i) Modifier.padding(4.dp).clip(CircleShape).background(Ink.ink.copy(alpha = .35f)) else Modifier)) }
            }
            OutlinedTextField(list, { list = it }, Modifier.fillMaxWidth().heightIn(min = 220.dp), label = { Text("Lista de cartas (opcional)") }, placeholder = { Text("Commander\n1 Krenko, Mob Boss\n\nDeck\n1 Sol Ring") })
            if (d == null) Status("Puedes dejarla vacía y agregar las cartas después, buscándolas o escaneándolas.")
            Status("Pega el texto que exportan ManaBox, Moxfield o Archidekt. Pon al comandante bajo una línea que diga Commander.")
            if (d == null) { Text("¿Cómo está hoy?", fontWeight = FontWeight.Bold)
                listOf("Desarmado" to "Solo guarda la lista", "Armado, con cartas que ya registré" to "Las marca en uso; toma solo copias libres", "Armado, y sus cartas no están registradas" to "Las suma a tu colección y las marca en uso").forEachIndexed { i, (t, u) ->
                    Row(Modifier.fillMaxWidth().clickable { built = i }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(built == i, null); Column(Modifier.padding(start = 10.dp)) { Text(t); Status(u) } } } }
            err?.let { Text(it, color = Ink.hot) }
            Primary("Guardar", Modifier.fillMaxWidth()) {
                val p = parseList(list)
                if (name.isBlank()) { err = "Ponle nombre al deck."; return@Primary }
                if (p.cards.isEmpty() && list.isNotBlank()) { err = "No encontré cartas en la lista."; return@Primary }
                val nid = d?.id ?: newId()
                val nd = (d ?: Deck(nid, name)).copy(name = name.trim(), fmt = fmt, col = col, cards = p.cards.map { DeckCard(it.n, it.q, it.sec) })
                app.change("${nd.name}: guardado.") { s -> val s1 = if (d == null && built == 2) p.cards.fold(s) { a, c -> a.addCard(Card(c.n, c.set, "", c.num, c.f, c.q)) } else s; val s2 = s1.putDeck(nd); if (d == null && built > 0) s2.build(nid) else s2 }
                nav.back(); if (d == null) nav.go(Route.DeckView(nid))
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}
