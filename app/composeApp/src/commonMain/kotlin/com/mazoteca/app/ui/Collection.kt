package com.mazoteca.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*

/** Una tarjeta por edición: misma edición, número y acabado se juntan. */
data class Group(val k: String, val gk: String, val card: Card, val q: Int)
fun groupKey(c: Card) = listOf(c.s.uppercase(), c.c, c.f).joinToString("|")

@Composable
fun CollectionScreen(app: AppState, nav: Nav) {
    val x = app.x
    var q by rememberSaveable { mutableStateOf("") }
    var flt by rememberSaveable { mutableStateOf("all") }
    var bySet by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    // colecciones plegadas: se recuerdan entre visitas
    var shut by remember { mutableStateOf(Files.read("plegadas.txt")?.split(',')?.toSet() ?: emptySet()) }
    fun fold(s: Set<String>) { shut = s; Files.write("plegadas.txt", s.joinToString(",")) }
    var sel by remember { mutableStateOf(setOf<String>()) }
    var toDeck by remember { mutableStateOf(false) }
    fun mode(on: Boolean) { picking = on; app.selecting = on; sel = emptySet() }
    val groups = remember(app.store, q, flt, bySet) {
        val t = keyOf(q)
        x.prints.keys.filter { k -> (flt == "all" || (flt == "free" && x.free(k) > 0) || (flt == "used" && x.inUse(k) > 0) || (flt == "foil" && x.prints[k]!!.any { it.second.f.isNotEmpty() })) }
            .sortedBy { it }.flatMap { k ->
                val byName = t.isEmpty() || k.contains(t)
                x.prints[k]!!.map { it.second }.filter { byName || keyOf(it.sn).contains(t) || it.s.lowercase() == t }
                    .groupBy { groupKey(it) }.map { (gk, cs) -> Group(k, gk, cs.first(), cs.sumOf { it.q }) }
                    .sortedBy { it.card.sn.ifEmpty { "~" } }
            }.let { l -> if (bySet) l.sortedWith(compareBy<Group> { it.card.sn.ifEmpty { it.card.s.ifEmpty { "~" } } }.thenBy { it.card.c.takeWhile { ch -> ch.isDigit() }.toIntOrNull() ?: 99999 }.thenBy { it.card.c }) else l }
    }
    val total = app.store.cards.values.sumOf { it.q }; val used = x.used.keys.sumOf { x.inUse(it) }
    val order = remember(groups) { groups.withIndex().associate { (it.value.k + "§" + it.value.gk) to it.index } }
    val refs = remember(groups) { groups.map { CardRef(it.k, it.gk) } }
    Column(Modifier.fillMaxSize()) {
    LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                app.collectionValue()?.let {
                    Text("TU COLECCIÓN VALE", color = Ink.mut, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(money(it), color = Ink.acc, fontSize = 36.sp, fontWeight = FontWeight.Black)
                }
                Text(plural(total, "carta", "cartas") + " en tu colección", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Status("$used en uso en decks armados, ${total - used} libres.")
                app.priceMsg?.let { Status(it, Ink.hot) }
                Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Primary("+ Cartas") { nav.go(Route.AddCard()) }
                    Secondary("Importar") { nav.go(Route.Import) }
                    if (x.own.isNotEmpty()) Secondary(if (picking) "Listo" else "Seleccionar", color = if (picking) Ink.acc else Ink.ink) { mode(!picking) }
                }
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(top = 12.dp), placeholder = { Text("Buscar carta o edición") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, keyboardOptions = DoneKey)
                LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Pill("Todas", flt == "all") { flt = "all" } }
                    item { Pill("Libres", flt == "free") { flt = "free" } }
                    item { Pill("En uso", flt == "used") { flt = "used" } }
                    item { Pill("Por colección", bySet) { bySet = !bySet } }
                    item { Pill("Foil", flt == "foil") { flt = "foil" } }
                }
                if (bySet && q.isBlank() && groups.isNotEmpty()) { val all = groups.map { it.card.s.uppercase().ifEmpty { "-" } }.toSet(); val open = all.any { it !in shut }
                    TextButton(onClick = { fold(if (open) shut + all else shut - all) }, contentPadding = PaddingValues(0.dp, 8.dp)) { Icon(if (open) Icons.Default.UnfoldLess else Icons.Default.UnfoldMore, null); Spacer(Modifier.width(6.dp)); Text(if (open) "Ocultar todas" else "Mostrar todas") } }
                if (groups.isEmpty()) Text(if (x.own.isEmpty()) "Todavía no hay cartas." else "Ninguna carta coincide.", color = Ink.mut, modifier = Modifier.padding(top = 16.dp))
            }
        }
        val tile: @Composable (Group) -> Unit = { g ->
            val f = x.free(g.k); val own = x.own[g.k] ?: 0; val id = g.k + "§" + g.gk; val on = id in sel
            Column(Modifier.clickable { if (picking) sel = if (on) sel - id else sel + id else nav.go(Route.CardView(g.k, g.gk, list = refs, start = order[id] ?: 0)) }) {
                Box { CardPic(app.image(g.card), g.card.n, Modifier.fillMaxWidth().then(if (on) Modifier.border(3.dp, Ink.acc, CardShape) else Modifier), dim = f <= 0 && !picking)
                    if (picking) Checkbox(on, null, Modifier.align(Alignment.TopEnd).padding(4.dp).background(Ink.bg.copy(alpha = .75f), CardShape)) }
                Text(buildString { if (g.q > 1) append("×${g.q} · "); append(if (g.card.s.isNotEmpty()) g.card.s + (if (g.card.c.isNotEmpty()) " #" + g.card.c else "") else "Sin edición"); if (g.card.f.isNotEmpty()) append(" · Foil") },
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
                Status(if (f > 0) (if (f == own) "Libre" else "$f de $own libres") else "En uso", if (f > 0) Ink.ok else Ink.mut)
                app.mxn(app.usd(g.card))?.let { Status(it) }
            }
        }
        if (!bySet) items(groups, key = { it.k + "§" + it.gk }) { tile(it) }
        else groups.groupBy { it.card.s.uppercase() }.forEach { (code, gs) ->
            val id = code.ifEmpty { "-" }; val closed = id in shut && q.isBlank(); val title = gs[0].card.sn.ifEmpty { code.ifEmpty { "Sin edición" } }
            item(key = "set-$code", span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().clip(CardShape).background(Ink.surface).clickable(enabled = q.isBlank(), role = Role.Button, onClickLabel = if (closed) "Mostrar" else "Ocultar") { fold(if (closed) shut - id else shut + id) }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (q.isBlank()) Icon(Icons.Default.ExpandMore, if (closed) "Mostrar $title" else "Ocultar $title", Modifier.padding(end = 8.dp).rotate(if (closed) -90f else 0f), tint = Ink.acc)
                    Column(Modifier.weight(1f)) { Text(title, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold); Status("${plural(gs.sumOf { it.q }, "carta", "cartas")} · ${plural(gs.map { it.k }.distinct().size, "distinta", "distintas")}") }
                    if (code.isNotEmpty()) TextButton(onClick = { nav.go(Route.Album(code)) }) { Text("Ver álbum") }
                }
            }
            if (!closed) items(gs, key = { it.k + "§" + it.gk }) { tile(it) }
        }
    }
    if (picking) {
        val ids = { val s = sel; app.store.cards.filter { (_, c) -> keyOf(c.n) + "§" + groupKey(c) in s }.keys }
        SelectionBar(if (sel.isEmpty()) "Toca las cartas para seleccionarlas" else plural(sel.size, "seleccionada", "seleccionadas"), { sel = emptySet() }) {
            Secondary("Todas") { sel = order.keys.toSet() }
            if (sel.isNotEmpty()) { Primary("A un deck") { toDeck = true }
                Secondary("Eliminar", color = Ink.hot) { val k = ids(); val n = k.sumOf { app.store.cards[it]?.q ?: 0 }; app.change("${plural(n, "copia eliminada", "copias eliminadas")} de tu colección.") { it.removeCards(k) }; sel = emptySet() } }
            Secondary("Listo") { mode(false) }
        }
    }
    }
    if (toDeck) DeckPicker(app, "Agregar ${plural(sel.map { it.substringBefore("§") }.distinct().size, "carta", "cartas")} a un deck", null, { toDeck = false }) { to, sec ->
        val ks = sel.map { it.substringBefore("§") }.distinct().map { DeckCard(x.nameOf(it), 1, sec) }
        app.change("${plural(ks.size, "carta agregada", "cartas agregadas")} a ${app.store.decks[to]?.name}.") { it.addAll(to, ks) }; toDeck = false; mode(false)
    }
}
