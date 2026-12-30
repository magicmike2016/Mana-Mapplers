package com.mazoteca.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*
import com.mazoteca.app.scan.library
import kotlinx.coroutines.*

@Composable
fun SearchField(q: String, onQ: (String) -> Unit) { val focus = LocalFocusManager.current
    OutlinedTextField(q, onQ, Modifier.fillMaxWidth().padding(top = 12.dp), placeholder = { Text(tr("Buscar cualquier carta")) }, singleLine = true, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { onQ(""); focus.clearFocus() }) { Icon(Icons.Default.Close, tr("Borrar búsqueda")) } }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() })) }

/** Con la librería guardada busca sin internet; si no, o si el nombre está en español, pregunta a Scryfall. */
private suspend fun AppState.lookFor(q: String): List<SfCard> {
    val l = library.lib
    if (l != null) withContext(Dispatchers.Default) { l.search(q) }.takeIf { it.isNotEmpty() }?.let { return it }
    val t = q.replace("\"", ""); val words = t.split(Regex("\\s+")).joinToString(" ") { "name:\"$it\"" }
    val r = (if (l == null) sf.search("$words game:paper", "&order=edhrec") else null) ?: sf.search("lang:es \"$t\" game:paper", "&order=edhrec")
    return r?.data.orEmpty().distinctBy { keyOf(it.name) }.take(25)
}

/** Resultados con lo que se puede hacer con cada carta. */
@Composable
fun SearchResults(app: AppState, nav: Nav, q: String) {
    var res by remember { mutableStateOf<List<SfCard>?>(null) }; var err by remember { mutableStateOf(false) }; var deck by remember { mutableStateOf<SfCard?>(null) }; val focus = LocalFocusManager.current; val t = q.trim()
    LaunchedEffect(t, app.library.lib != null) {
        err = false; if (t.length < 2) { res = null; return@LaunchedEffect }
        delay(if (app.library.lib != null) 120 else 400)
        try { res = app.lookFor(t); delay(500); res?.forEach { app.names[keyOf(it.name)] = it.name }; app.refreshPrices(res.orEmpty().take(25).map { Card(it.name) }) } catch (e: CancellationException) { throw e } catch (e: Exception) { res = emptyList(); err = true }
    }
    val x = app.x; val l = res
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        if (l == null) { if (t.length >= 2) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Ink.acc, trackColor = Ink.surface) else Status(tr("Escribe al menos 2 letras.")); return@Column }
        if (l.isEmpty()) { Text(if (err) tr("No se pudo buscar. Revisa tu internet.") else tr("No encontré cartas con ese nombre.")); return@Column }
        l.forEach { c -> val k = keyOf(c.name); val own = x.own[k] ?: 0; val fr = maxOf(0, x.free(k))
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth().clickable { focus.clearFocus(); app.names[k] = c.name; nav.go(Route.CardView(k, list = l.map { CardRef(keyOf(it.name), img = it.img("small")) }, start = l.indexOf(c))) }, verticalAlignment = Alignment.CenterVertically) {
                    CardPic((if (own > 0) app.imageFor(c.name) else null) ?: c.img("small"), c.name, Modifier.width(56.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(c.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis); (c.type_line ?: c.card_faces?.firstOrNull()?.type_line)?.let { Status(it.split(" // ")[0]) }
                        Status((if (own == 0) tr("No la tienes") else tr("Tienes {0}", own) + if (fr > 0) ", ${plural(fr, tr("libre"), tr("libres"))}" else tr(", en uso")) + (app.mxn(app.oneUsd(k))?.let { " · $it" } ?: ""), if (own > 0) Ink.ok else Ink.mut)
                    }
                }
                Row(Modifier.padding(start = 68.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { focus.clearFocus(); nav.go(Route.AddCard(c.name)) }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(tr("+ Colección")) }
                    FilledTonalButton(onClick = { focus.clearFocus(); deck = c }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("+ Deck") }
                }
            }
            HorizontalDivider(color = Ink.line) }
    }
    deck?.let { c -> var name by remember { mutableStateOf<String?>(null) }
        com.mazoteca.app.ui.ModalSheet({ deck = null }) {
            Text(tr("¿A qué deck va?"), fontSize = 22.sp, fontWeight = FontWeight.Black); Status(c.name)
            fun put(id: String, to: String, sec: String, new: Deck? = null) { app.remember(c); app.change(tr("{0}: agregada a {1}.", c.name, to)) { s -> (if (new != null) s.putDeck(new) else s).addToDeck(id, c.name, 1, sec) }; deck = null }
            x.decks.forEach { d -> val n = d.cards.filter { keyOf(it.n) == keyOf(c.name) }.sumOf { it.q }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.weight(1f)) { Text(d.name, fontWeight = FontWeight.Bold); Status(if (n > 0) tr("Ya lleva {0}", n) else tr(d.fmt), if (n > 0) Ink.ok else Ink.mut) }
                    TextButton(onClick = { put(d.id, d.name, "S") }) { Text(if (d.fmt == "Commander") tr("A posibles") else tr("A sideboard")) }; Button(onClick = { put(d.id, d.name, "") }) { Text(tr("Al deck")) } } }
            if (name == null) Secondary(tr("Crear un deck nuevo"), Modifier.fillMaxWidth()) { name = "" }
            else { OutlinedTextField(name!!, { name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text(tr("Nombre del deck")) }, singleLine = true, keyboardOptions = DoneKey)
                Primary(tr("Crear y agregar"), Modifier.fillMaxWidth()) { val d = Deck(newId(), name!!.trim().ifEmpty { tr("Deck nuevo") }, col = x.decks.size % DECK_COLORS.size); put(d.id, d.name, "", d) } }
        } }
}
