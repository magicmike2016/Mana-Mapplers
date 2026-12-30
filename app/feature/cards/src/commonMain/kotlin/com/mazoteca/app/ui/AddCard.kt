package com.mazoteca.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Agregar una carta eligiendo la edición por su imagen, o cambiar la edición de copias que ya tienes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddCardScreen(app: AppState, nav: Nav, r: Route.AddCard) {
    val edit = r.editId?.let { app.store.cards[it] }
    var name by remember { mutableStateOf(edit?.n ?: r.name) }
    var found by remember { mutableStateOf(edit?.n ?: "") }
    val ps = remember { mutableStateListOf<SfCard>() }
    var i by remember { mutableStateOf(0) }
    var finish by remember { mutableStateOf(edit?.f?.ifEmpty { "nonfoil" } ?: "nonfoil") }
    var lang by remember { mutableStateOf(edit?.lang ?: "en") }
    var cond by remember { mutableStateOf(edit?.cond ?: "NM") }
    var qty by remember { mutableStateOf(edit?.q ?: 1) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var sug by remember { mutableStateOf(listOf<String>()) }
    var flt by remember { mutableStateOf("") }
    var langOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun find(n: String) {
        if (n.isBlank()) return
        sug = emptyList(); err = null; busy = true; ps.clear(); i = 0
        scope.launch {
            try {
                var nm = n.trim()
                app.sf.prints(nm) { page -> ps.addAll(page) }
                if (ps.isEmpty()) { app.sf.fuzzy(nm)?.let { nm = it.name; app.sf.prints(nm) { page -> ps.addAll(page) } } }
                if (ps.isEmpty()) err = tr("No encontré esa carta. Revisa el nombre en inglés.")
                else {
                    found = ps[0].name; name = ps[0].name
                    if (edit != null) i = ps.indexOfFirst { it.set.equals(edit.s, true) && (edit.c.isEmpty() || it.collector_number == edit.c) }.coerceAtLeast(0)
                    val fins = ps[i].finishes.ifEmpty { listOf("nonfoil") }
                    if (finish !in fins) finish = fins[0]
                }
            } catch (e: Exception) { err = e.message }
            busy = false
        }
    }
    LaunchedEffect(Unit) { if (name.isNotBlank()) find(name) }
    LaunchedEffect(name) {
        if (edit != null || name.length < 3 || name == found) { sug = emptyList(); return@LaunchedEffect }
        delay(300); sug = runCatching { app.sf.autocomplete(name) }.getOrDefault(emptyList()).take(6)
    }
    val p = ps.getOrNull(i)
    val list = remember(ps.size, flt) { ps.withIndex().filter { (_, c) -> flt.isBlank() || "${c.set_name} ${c.set} #${c.collector_number} ${c.released_at?.take(4)}".lowercase().contains(flt.lowercase()) }.take(400) }

    Column(Modifier.fillMaxSize()) {
        Bar(if (edit != null) tr("Cambiar edición") else tr("Agregar carta"), nav.back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (edit == null) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(tr("Nombre en inglés")) }, singleLine = true,
                    trailingIcon = { IconButton(onClick = { find(name) }) { Icon(Icons.Default.Search, tr("Buscar")) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { find(name) }))
                sug.forEach { s -> Text(s, Modifier.fillMaxWidth().clickable { name = s; find(s) }.padding(vertical = 10.dp), fontWeight = FontWeight.SemiBold) }
                TextButton(onClick = { nav.go(Route.Scan()) }) { Text(tr("Escanear con la cámara")) }
                TextButton(onClick = { nav.go(Route.Import) }) { Text(tr("¿Muchas a la vez? Pegar lista o subir respaldo")) }
            } else Text(tr("{0} · {1}. Elige la edición tocando su imagen.", edit.n, plural(edit.q, tr("copia"), tr("copias"))), color = Ink.mut)
            if (busy && ps.isEmpty()) Status(tr("Buscando ediciones…"))
            err?.let { Text(it, color = Ink.hot) }
            if (p != null) {
                Column(Modifier.fillMaxWidth().border(1.dp, Ink.chip, RoundedCornerShape(12.dp)).padding(12.dp)) {
                    Text(p.set_name, fontWeight = FontWeight.Bold); Status("${p.set.uppercase()} · #${p.collector_number}${p.released_at?.let { " · " + it.take(4) } ?: ""}")
                }
                if (ps.size > 8) OutlinedTextField(flt, { flt = it }, Modifier.fillMaxWidth(), label = { Text(tr("Buscar edición ({0} de {1})", list.size, ps.size)) }, placeholder = { Text(tr("Nombre, código, número o año")) }, singleLine = true, keyboardOptions = DoneKey)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(list, key = { it.index }) { (ix, c) ->
                        Column(Modifier.width(92.dp).clickable { i = ix; val f = c.finishes.ifEmpty { listOf("nonfoil") }; if (finish !in f) finish = f[0] }
                            .then(if (ix == i) Modifier.border(3.dp, Ink.acc, CardShape) else Modifier)) {
                            CardPic(c.img("small"), c.name, Modifier.fillMaxWidth())
                            Status("${c.set.uppercase()} #${c.collector_number}"); Status(c.released_at?.take(4) ?: "")
                        }
                    }
                }
            }
            if (p != null || (err != null && name.isNotBlank())) {
                Text(tr("Acabado"), fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (p?.finishes?.ifEmpty { null } ?: listOf("nonfoil", "foil")).forEach { f -> Pill(FINISH[f] ?: f, finish == f) { finish = f } } }
                Text(tr("Idioma de la carta"), fontWeight = FontWeight.Bold)
                Box {
                    OutlinedButton(onClick = { langOpen = true }) { Text(langName(lang)) }
                    DropdownMenu(langOpen, { langOpen = false }) { LANGS.forEach { (c, l) -> DropdownMenuItem({ Text(l) }, onClick = { lang = c; langOpen = false }) } }
                }
                Text(tr("Estado"), fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CONDS.forEach { (c, _) -> Pill(c, cond == c) { cond = c } } }
                Status(CONDS.first { it.first == cond }.second)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { qty = maxOf(1, qty - 1) }) { Icon(Icons.Default.Remove, tr("Una menos")) }
                    Text("$qty", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { qty = minOf(99, qty + 1) }) { Icon(Icons.Default.Add, tr("Una más")) }
                    Spacer(Modifier.weight(1f))
                    val price = p?.let { when (finish) { "foil" -> it.prices.usd_foil; "etched" -> it.prices.usd_etched; else -> it.prices.usd }?.toDoubleOrNull() }
                    app.mxn(price?.times(qty))?.let { Text(tr("{0} en total", it)) }
                }
                Primary(if (edit != null) tr("Guardar cambios") else tr("Agregar {0}", plural(qty, tr("carta"), tr("cartas"))), Modifier.fillMaxWidth()) {
                    val n = app.x.name[keyOf(found.ifEmpty { name })] ?: found.ifEmpty { name.trim() }
                    val c = Card(n, p?.set?.uppercase() ?: "", p?.set_name ?: "", p?.collector_number ?: "", if (finish == "nonfoil") "" else finish, qty, lang, cond)
                    p?.let { app.remember(it) }
                    if (edit != null) { app.change("${n}: ${p?.let { tr("ahora es {0} #{1}", it.set_name, it.collector_number) } ?: tr("edición actualizada")}.") { it.replaceCard(r.editId!!, c) }; nav.back() }
                    else { app.change(tr("{0} {1}{2}: agregada{3}.", qty, n, p?.let { " (${it.set.uppercase()})" } ?: "", if (qty > 1) "s" else "")) { it.addCard(c) }; qty = 1 }
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}
