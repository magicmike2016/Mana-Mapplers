package com.mazoteca.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*

@Composable
fun MoreScreen(app: AppState, nav: Nav) {
    val x = app.x
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Más", fontSize = 28.sp, fontWeight = FontWeight.Black)
        AccountCard(app)
        listOf(Triple("choques", "Choques", "Cartas que piden dos o más decks y no te alcanzan · ${x.clashes().size}"),
            Triple("faltantes", "Faltantes", "Tu lista de compra con precios · ${x.missing(false).size}"),
            Triple("dobles", "Dobles", "Copias de más · ${x.doubles().size}")).forEach { (k, t, s) ->
            Card(Modifier.fillMaxWidth().clickable { nav.go(Route.List(k)) }, colors = CardDefaults.cardColors(containerColor = Ink.surface)) {
                Column(Modifier.padding(16.dp)) { Text(t, fontWeight = FontWeight.Bold, fontSize = 18.sp); Status(s) }
            }
        }
        Card(Modifier.fillMaxWidth().clickable { nav.go(Route.Import) }, colors = CardDefaults.cardColors(containerColor = Ink.surface)) {
            Column(Modifier.padding(16.dp)) { Text("Importar y respaldo", fontWeight = FontWeight.Bold, fontSize = 18.sp); Status("Pegar una lista, pasar tus datos de la web o guardar un respaldo") }
        }
        Spacer(Modifier.height(12.dp))
        Status("Datos e imágenes de cartas: Scryfall. Mazoteca es contenido de fans no oficial permitido por la Fan Content Policy; no está aprobado por Wizards of the Coast.")
    }
}

@Composable
fun ListScreen(app: AppState, nav: Nav, kind: String) {
    val x = app.x; val clip = LocalClipboardManager.current
    val title = mapOf("choques" to "Choques", "faltantes" to "Faltantes", "dobles" to "Dobles")[kind] ?: kind
    Column(Modifier.fillMaxSize()) {
        Bar(title, nav.back)
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 30.dp)) {
            when (kind) {
                "choques" -> {
                    val cl = x.clashes(); val best = x.bestCombo()
                    item {
                        Status(if (cl.isEmpty()) "Ningún choque: todos tus decks pueden estar armados al mismo tiempo." else "Estas cartas las piden varios decks y no te alcanzan.")
                        if (cl.isNotEmpty() && best.isNotEmpty()) Text("Puedes tener armados a la vez: " + best.mapNotNull { app.store.decks[it]?.name }.joinToString(), Modifier.padding(vertical = 10.dp), fontWeight = FontWeight.SemiBold)
                    }
                    itemsIndexed(cl) { i, c -> Row(Modifier.fillMaxWidth().clickable { nav.go(Route.CardView(c.k, list = cl.map { CardRef(it.k) }, start = i)) }.padding(vertical = 10.dp)) {
                        Column(Modifier.weight(1f)) { Text(x.nameOf(c.k), fontWeight = FontWeight.SemiBold); Status(c.by.joinToString { "${it.first.name} (${it.second})" }) }
                        Text("Tienes ${x.own[c.k] ?: 0}, piden ${c.sum}", color = Ink.hot, fontSize = 13.sp)
                    }; HorizontalDivider(color = Ink.line) }
                }
                "faltantes" -> {
                    val m = x.missing(false); val cost = m.sumOf { (app.oneUsd(it.k) ?: 0.0) * it.lack }
                    item {
                        app.mxn(cost)?.let { Text("≈ $it en total", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                        Status("Para tener todos tus decks, si los armas uno a la vez.")
                        if (m.isNotEmpty()) Secondary("Copiar lista de compra", Modifier.padding(vertical = 10.dp)) { clip.setText(AnnotatedString(m.joinToString("\n") { "${it.lack} ${x.nameOf(it.k)}" })); app.toast = AppState.Toast("Lista copiada.", false) }
                    }
                    itemsIndexed(m) { i, l -> Row(Modifier.fillMaxWidth().clickable { nav.go(Route.CardView(l.k, list = m.map { CardRef(it.k) }, start = i)) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${l.lack}", Modifier.width(30.dp), color = Ink.hot, fontWeight = FontWeight.Bold)
                        Column(Modifier.weight(1f)) { Text(x.nameOf(l.k), fontWeight = FontWeight.SemiBold); Status(l.by.joinToString { it.first.name }) }
                        app.mxn(app.oneUsd(l.k)?.times(l.lack))?.let { Status(it) }
                    }; HorizontalDivider(color = Ink.line) }
                }
                else -> {
                    val ds = x.doubles()
                    item { Status("Cartas de las que tienes más copias de las que piden tus decks.") }
                    itemsIndexed(ds) { i, s -> Row(Modifier.fillMaxWidth().clickable { nav.go(Route.CardView(s.k, list = ds.map { CardRef(it.k) }, start = i)) }.padding(vertical = 10.dp)) {
                        Column(Modifier.weight(1f)) { Text(x.nameOf(s.k), fontWeight = FontWeight.SemiBold); Status("Tienes ${s.own}, tus decks piden ${s.ask}") }
                        if (s.spare > 0) Text("Sobran ${s.spare}", color = Ink.ok, fontSize = 13.sp)
                    }; HorizontalDivider(color = Ink.line) }
                }
            }
        }
    }
}

@Composable
fun ImportScreen(app: AppState, nav: Nav) {
    var text by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val clip = LocalClipboardManager.current
    Column(Modifier.fillMaxSize()) {
        Bar("Importar y respaldo", nav.back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Pega una lista de cartas (una por línea, como “2 Sol Ring” o “1 Arcane Signet (C21) 234”) o el respaldo que copiaste en la web.", color = Ink.mut)
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 200.dp), label = { Text("Lista o respaldo") })
            msg?.let { Text(it.first, color = if (it.second) Ink.ok else Ink.hot) }
            Primary("Agregar a mi colección", Modifier.fillMaxWidth()) {
                val t = text.trim()
                if (t.startsWith("{")) {
                    val s = runCatching { json.decodeFromString(Store.serializer(), t) }.getOrNull()
                    if (s == null || s.app != "mazoteca") { msg = "Ese respaldo no se pudo leer." to false; return@Primary }
                    app.replaceAll(s, "Respaldo restaurado: ${plural(s.cards.values.sumOf { it.q }, "carta", "cartas")} y ${plural(s.decks.size, "deck", "decks")}.")
                    nav.back(); return@Primary
                }
                val p = parseList(t, all = true)
                if (p.cards.isEmpty()) { msg = "No encontré cartas en el texto." to false; return@Primary }
                app.change("${plural(p.cards.sumOf { it.q }, "carta agregada", "cartas agregadas")}.") { s -> p.cards.fold(s) { a, c -> a.addCard(Card(c.n, c.set, "", c.num, c.f, c.q)) } }
                nav.back()
            }
            Status("Si pegas un respaldo de la web, reemplaza lo que tienes en este teléfono. Puedes deshacerlo justo después.")
            HorizontalDivider(color = Ink.line)
            Text("Respaldo de este teléfono", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Secondary("Copiar respaldo") { clip.setText(AnnotatedString(app.exportJson())); msg = "Respaldo copiado. Pégalo en la web o guárdalo donde quieras." to true }
                Secondary("Compartir archivo") { shareFile("Mazoteca respaldo.json", "application/json", app.exportJson()) }
            }
            val old = remember { Files.read("respaldo-anterior.json") }
            if (old != null) {
                Text("Versión que no elegiste", fontWeight = FontWeight.Bold)
                Status("La colección que quedó fuera cuando este teléfono y tu Drive eran distintos.")
                Secondary("Compartir esa versión") { shareFile("Mazoteca version anterior.json", "application/json", old) }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}
