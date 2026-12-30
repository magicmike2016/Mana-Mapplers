package com.mazoteca.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalUriHandler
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
fun MoreScreen(app: AppState, nav: Nav, lock: AppLock) {
    val x = app.x
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Más", fontSize = 28.sp, fontWeight = FontWeight.Black)
        AccountCard(app)
        SecurityCard(app, lock)
        listOf(Triple(Route.Build, "Arma tu mazo", "Elige comandante y bracket, y arma 100 cartas con lo que tienes"), Triple(Route.Ideas, "Ideas de Commander", "Top de torneos y decks oficiales con tus cartas libres"), Triple(Route.SimPick, "Simulador de partida", "Prueba la mano inicial y los primeros 8 turnos de un deck")).forEach { (k, t, s) ->
            Card(Modifier.fillMaxWidth().clickable { nav.go(k) }, colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) { Column(Modifier.padding(16.dp)) { Text(t, fontWeight = FontWeight.Bold, fontSize = 18.sp); Status(s) } }
        }
        listOf(Triple("choques", "Choques", "Cartas que piden dos o más decks y no te alcanzan · ${x.clashes().size}"),
            Triple("faltantes", "Faltantes", "Tu lista de compra con precios · ${x.missing(false).size}"),
            Triple("dobles", "Dobles", "Copias de más · ${x.doubles().size}")).forEach { (k, t, s) ->
            Card(Modifier.fillMaxWidth().clickable { nav.go(Route.List(k)) }, colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) {
                Column(Modifier.padding(16.dp)) { Text(t, fontWeight = FontWeight.Bold, fontSize = 18.sp); Status(s) }
            }
        }
        Card(Modifier.fillMaxWidth().clickable { nav.go(Route.Import) }, colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) {
            Column(Modifier.padding(16.dp)) { Text("Importar y respaldo", fontWeight = FontWeight.Bold, fontSize = 18.sp); Status("Archivo CSV, lista pegada, deck compartido o respaldo") }
        }
        listOf(Triple(Route.Prices, "Precios en el tiempo", "Cuánto vale tu colección y qué cartas suben o bajan"), Triple(Route.History, "Historial de partidas", "Quién gana, con qué comandante y cuánto duran")).forEach { (k, t, s) ->
            Card(Modifier.fillMaxWidth().clickable { nav.go(k) }, colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) { Column(Modifier.padding(16.dp)) { Text(t, fontWeight = FontWeight.Bold, fontSize = 18.sp); Status(s) } }
        }
        val lib = app.library; val li = lib.info
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) { Column(Modifier.padding(16.dp)) {
            Text("Librería del escáner", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Status(if (li == null) "Se guarda en tu teléfono para reconocer cartas por su dibujo y sin internet. Pesa unos 4 MB." else "${li.prints / 1000} mil ediciones · ${li.size / 100_000 / 10.0} MB · versión del ${li.date.split('-').let { d -> d.reversed().joinToString("/") }}. Se actualiza sola cada semana.")
            if (lib.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp), color = Ink.acc, trackColor = Ink.line)
            else { if (lib.failed) Status("No se pudo descargar. Revisa tu internet.", Ink.hot); TextButton(onClick = { lib.check(true) }, contentPadding = PaddingValues(0.dp)) { Text(if (li == null) "Descargar ahora" else "Buscar actualización", color = Ink.acc) } }
        } }
        Spacer(Modifier.height(12.dp))
        Status("Datos e imágenes de cartas: Scryfall. Combos: Commander Spellbook. Decks de torneo: TopDeck.gg. Mazoteca es contenido de fans no oficial permitido por la Fan Content Policy; no está aprobado por Wizards of the Coast.")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListScreen(app: AppState, nav: Nav, kind: String) {
    val x = app.x; val clip = LocalClipboardManager.current; val uri = LocalUriHandler.current
    var pick by remember { mutableStateOf<Set<String>?>(null) }
    var extra by rememberSaveable { mutableStateOf(false) }
    fun copy(l: List<String>) { clip.setText(AnnotatedString(l.joinToString("\n"))); app.toast = AppState.Toast("Lista copiada.", false) }
    val title = mapOf("choques" to "Choques", "faltantes" to "Faltantes", "dobles" to "Dobles")[kind] ?: kind
    Column(Modifier.fillMaxSize()) {
        Bar(title, nav.back)
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 30.dp)) {
            when (kind) {
                "choques" -> {
                    val ids = (pick ?: x.decks.map { it.id }.toSet()).filter { it in app.store.decks }.toSet(); val cl = x.clashes(ids); val best = x.bestCombo()
                    item {
                        if (x.decks.size > 1) { Text("Elige los decks que quieres tener armados al mismo tiempo", fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { x.decks.forEach { d -> Pill(d.name, d.id in ids) { pick = if (d.id in ids) ids - d.id else ids + d.id } } } }
                        Status(if (cl.isEmpty()) "Sin choques: esos decks pueden estar armados al mismo tiempo." else "Estas cartas las piden varios decks y no te alcanzan.")
                        if (cl.isNotEmpty() && best.isNotEmpty()) Text("Puedes tener armados a la vez: " + best.mapNotNull { app.store.decks[it]?.name }.joinToString(), Modifier.padding(vertical = 10.dp), fontWeight = FontWeight.SemiBold)
                        if (x.clashes().isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Secondary("Elegir los que conviven") { pick = best.toSet() }; TextButton(onClick = { pick = null }) { Text("Todos") } }
                    }
                    itemsIndexed(cl) { i, c -> Row(Modifier.fillMaxWidth().clickable { nav.go(Route.CardView(c.k, list = cl.map { CardRef(it.k) }, start = i)) }.padding(vertical = 10.dp)) {
                        Column(Modifier.weight(1f)) { Text(x.nameOf(c.k), fontWeight = FontWeight.SemiBold); Status(c.by.joinToString { "${it.first.name} (${it.second})" }) }
                        Text("Tienes ${x.own[c.k] ?: 0}, piden ${c.sum}", color = Ink.hot, fontSize = 13.sp)
                    }; HorizontalDivider(color = Ink.line) }
                }
                "faltantes" -> {
                    val m = x.missing(extra); val cost = m.sumOf { (app.oneUsd(it.k) ?: 0.0) * it.lack }
                    item {
                        app.mxn(cost)?.let { Text("≈ $it en total", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                        Status(if (extra) "Para tener todos tus decks armados al mismo tiempo." else "Para poder armar cada deck, uno a la vez.")
                        Row(verticalAlignment = Alignment.CenterVertically) { Text("Incluir copias extra para evitar choques", Modifier.weight(1f)); Switch(extra, { extra = it }) }
                        if (m.isNotEmpty()) Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Secondary("Copiar lista") { copy(m.map { "${it.lack} ${x.nameOf(it.k)}" }) }; Secondary("Abrir MTG México") { uri.openUri("https://www.mtgmexico.com/pages/multi-card-search") } }
                        if (m.isNotEmpty()) Status("Copia la lista y pégala en la búsqueda múltiple de MTG México.")
                    }
                    itemsIndexed(m) { i, l -> Row(Modifier.fillMaxWidth().clickable { nav.go(Route.CardView(l.k, list = m.map { CardRef(it.k) }, start = i)) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${l.lack}", Modifier.width(30.dp), color = Ink.hot, fontWeight = FontWeight.Bold)
                        Column(Modifier.weight(1f)) { Text(x.nameOf(l.k), fontWeight = FontWeight.SemiBold); Status(l.by.joinToString { it.first.name }) }
                        app.mxn(app.oneUsd(l.k)?.times(l.lack))?.let { Status(it) }
                    }; HorizontalDivider(color = Ink.line) }
                }
                else -> {
                    val ds = x.doubles()
                    item { Status("Sobran las que no usarías ni armando todos tus decks a la vez; siempre se aparta al menos una."); if (ds.any { it.spare > 0 }) Secondary("Copiar las que sobran", Modifier.padding(vertical = 10.dp)) { copy(ds.filter { it.spare > 0 }.map { "${it.spare} ${x.nameOf(it.k)}" }) } }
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
    var csv by remember { mutableStateOf<String?>(null) }
    csv?.let { t ->
        val c = remember(t) { runCatching { parseCsv(t) } }; val v = c.getOrNull()
        if (v == null || v.cards.isEmpty()) LaunchedEffect(t) { msg = (c.exceptionOrNull()?.message ?: "Ese archivo no tiene cartas.") to false; csv = null }
        else {
            var rep by remember { mutableStateOf(false) }; var decks by remember { mutableStateOf(true) }
            com.mazoteca.app.life.ModalSheet({ csv = null }) {
                Text("${plural(v.cards.sumOf { it.q }, "carta", "cartas")} en el archivo", fontSize = 22.sp, fontWeight = FontWeight.Black)
                if (v.lists > 0) Status("Se omiten ${v.lists} de listas de deseos.")
                if (app.x.own.isNotEmpty()) listOf(false to ("Sumarlas" to "Son cartas nuevas"), true to ("Reemplazar mi colección" to "Es la exportación completa; tus decks se conservan")).forEach { (k, l) ->
                    Row(Modifier.fillMaxWidth().clickable { rep = k }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(rep == k, null); Column(Modifier.padding(start = 10.dp)) { Text(l.first, fontWeight = FontWeight.SemiBold); Status(l.second) } } }
                if (v.decks.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Crear ${plural(v.decks.size, "deck armado", "decks armados")}"); Status(v.decks.keys.joinToString()) }; Switch(decks, { decks = it }) }
                Primary("Importar", Modifier.fillMaxWidth()) { app.change("${plural(v.cards.sumOf { it.q }, "carta importada", "cartas importadas")}.") { it.importCsv(v, rep, decks) }; csv = null; nav.back() }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Bar("Importar y respaldo", nav.back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Primary("Elegir archivo CSV", Modifier.fillMaxWidth()) { pickTextFile { t -> if (t != null) { if (looksCsv(t)) csv = t else { text = t; msg = "Archivo cargado. Revisa y toca Agregar." to true } } } }
            Status("El que exportan ManaBox, Moxfield o Archidekt. En ManaBox: Colección → menú → Exportar.")
            HorizontalDivider(color = Ink.line)
            Text("Pega una lista de cartas (una por línea, como “2 Sol Ring” o “1 Arcane Signet (C21) 234”), el respaldo de la web, o el enlace de un deck que te compartieron.", color = Ink.mut)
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
                if ("#d=" in t) { val p = readShare(t); if (p == null) msg = "Ese enlace de deck no se pudo leer. Pide que te lo vuelvan a compartir." to false else { nav.back(); nav.go(Route.View(p)) }; return@Primary }
                if (looksCsv(t)) { csv = t; return@Primary }
                val p = parseList(t, all = true)
                if (p.cards.isEmpty()) { msg = "No encontré cartas en el texto." to false; return@Primary }
                app.change("${plural(p.cards.sumOf { it.q }, "carta agregada", "cartas agregadas")}.") { s -> s.addCards(p.cards.map { c -> Card(c.n, c.set, "", c.num, c.f, c.q) }) }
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
