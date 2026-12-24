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
            OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true, keyboardOptions = DoneKey)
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
