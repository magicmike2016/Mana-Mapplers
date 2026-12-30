package com.mazoteca.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mazoteca.app.*
import com.mazoteca.app.data.*
import kotlinx.coroutines.*

private data class Found(val k: String, val n: String, val img: String?, val sc: SfCard?)

/** Buscar cartas y meterlas o sacarlas de un deck, de tu colección o de todas las que existen. */
@Composable
fun DeckAddScreen(app: AppState, nav: Nav, id: String) {
    val d = app.store.decks[id] ?: run { LaunchedEffect(Unit) { nav.back() }; return }
    val x = app.x; val focus = LocalFocusManager.current
    var q by rememberSaveable { mutableStateOf("") }
    var mine by rememberSaveable { mutableStateOf(x.own.isNotEmpty()) }
    var onlyFree by rememberSaveable { mutableStateOf(false) }
    var sec by rememberSaveable { mutableStateOf("") }
    var res by remember { mutableStateOf<List<SfCard>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableStateOf(0) }
    LaunchedEffect(q, mine, tries) {
        err = null
        if (mine || q.trim().length < 2) { res = emptyList(); busy = false; return@LaunchedEffect }
        busy = true; delay(400)
        try {
            val t = q.trim().replace("\"", "")
            val words = t.split(Regex("\\s+")).joinToString(" ") { "name:\"$it\"" }
            // primero en inglés; si no hay nada, por el nombre impreso en español
            val l = app.sf.search("$words game:paper", "&order=edhrec") ?: app.sf.search("lang:es \"$t\" game:paper", "&order=edhrec")
            res = l?.data.orEmpty().distinctBy { keyOf(it.name) }.take(80)
            if (res.isEmpty()) err = tr("No encontré cartas con ese nombre.")
        } catch (e: CancellationException) { throw e } catch (e: Exception) { if (isActive) { res = emptyList(); err = tr("No se pudo buscar. Revisa tu internet; en “Mi colección” sí puedes buscar sin conexión.") } }
        busy = false
    }
    val qk = keyOf(q)
    val list = if (mine) remember(x, qk, onlyFree) { x.own.keys.filter { k -> qk.split(' ').all { it in k } && (!onlyFree || x.free(k) > 0) }.sorted().map { Found(it, x.nameOf(it), null, null) } }
        else res.map { Found(keyOf(it.name), x.name[keyOf(it.name)] ?: it.name, it.img("small"), it) }
    val side = if (d.fmt == "Commander") tr("Posibles cartas") else "Sideboard"

    Column(Modifier.fillMaxSize()) {
        Bar(tr("Agregar a {0}", d.name), nav.back) { TextButton(onClick = { focus.clearFocus(); nav.back() }) { Text(tr("Listo"), color = Ink.acc, fontWeight = FontWeight.Bold) } }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text(tr("Buscar carta por nombre")) }, singleLine = true, leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Default.Close, tr("Borrar búsqueda")) } }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(tr("Mi colección"), mine) { mine = true }; Pill(tr("Todas las cartas"), !mine) { mine = false }; if (mine) Pill(tr("Solo libres"), onlyFree) { onlyFree = !onlyFree } }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Status(tr("Van a:"), Ink.mut); Pill("Deck", sec == "") { sec = "" }; Pill(side, sec == "S") { sec = "S" }; if (d.fmt == "Commander") Pill(tr("Comandante"), sec == "C") { sec = "C" }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Ink.acc, trackColor = Ink.surface)
        }
        LazyColumn(Modifier.weight(1f).imePadding(), contentPadding = PaddingValues(16.dp, 6.dp, 16.dp, 30.dp)) {
            if (!mine && q.trim().length < 2) item { Status(tr("Escribe al menos 2 letras. Sirve aunque no tengas la carta.")) }
            err?.let { m -> item { Text(m, color = Ink.hot); if ("internet" in m) TextButton(onClick = { tries++ }) { Text(tr("Reintentar")) } } }
            if (mine && list.isEmpty()) item {
                Status(if (x.own.isEmpty()) tr("Tu colección está vacía.") else tr("No la tienes en tu colección."))
                if (q.isNotBlank()) Secondary(tr("Buscarla en todas las cartas"), Modifier.padding(top = 8.dp)) { mine = false }
            }
            items(list, key = { it.k }) { r ->
                val inSec = d.cards.filter { keyOf(it.n) == r.k && it.s == sec }.sumOf { it.q }
                val elsewhere = d.cards.filter { keyOf(it.n) == r.k && it.s != sec }.sumOf { it.q }
                val own = x.own[r.k] ?: 0; val fr = maxOf(0, x.free(r.k))
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CardPic(r.img ?: app.imageFor(r.n), r.n, Modifier.width(46.dp).clickable { nav.go(Route.CardView(r.k, fromDeck = id)) })
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(r.n, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val use = x.used[r.k].orEmpty().joinToString { it.deck.name }
                        Status(if (own == 0) tr("No la tienes") + (app.mxn(r.sc?.prices?.usd?.toDoubleOrNull())?.let { " · $it" } ?: "") else if (fr > 0) tr("Tienes {0}, {1}", own, plural(fr, tr("libre"), tr("libres"))) else tr("Tienes {0}, en {1}", own, use), if (own == 0) Ink.mut else if (fr > 0) Ink.ok else Ink.hot)
                        if (elsewhere > 0) Status(tr("Ya está en otra sección de este deck"))
                    }
                    if (inSec > 0) {
                        IconButton(onClick = { focus.clearFocus(); app.change(tr("{0}: quitada de {1}.", r.n, d.name)) { it.takeFromDeck(id, r.n, 1, sec) } }) { Icon(Icons.Default.Remove, tr("Quitar {0}", r.n)) }
                        Text("$inSec", fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = {
                        focus.clearFocus(); r.sc?.let { app.remember(it) }
                        app.change(tr("{0}: agregada a {1}.", r.n, d.name)) { s -> if (sec == "C") s.setCommander(id, r.n) else s.addToDeck(id, r.n, 1, sec) }
                    }) { Icon(Icons.Default.AddCircle, tr("Agregar {0}", r.n), tint = Ink.acc) }
                }
                HorizontalDivider(color = Ink.line)
            }
        }
    }
}
