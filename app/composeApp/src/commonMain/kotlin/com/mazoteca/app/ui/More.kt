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
import com.mazoteca.app.scan.library

@Composable
fun MoreScreen(app: AppState, nav: Nav, lock: AppLock) {
    val x = app.x
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("Más"), fontSize = 28.sp, fontWeight = FontWeight.Black)
        AccountCard(app)
        listOf(Triple(Route.Build(), tr("Arma tu mazo"), tr("Commander, Modern, Pauper y más, con lo que tienes y tu presupuesto")), Triple(Route.Ideas, tr("Ideas de Commander"), tr("Comandantes que aprovechan tus cartas libres, torneos y decks oficiales")), Triple(Route.SimPick, tr("Simulador de partida"), tr("Juega tú los primeros 8 turnos o simula hasta 1,000 partidas"))).forEach { (k, t, s) ->
            Card(Modifier.fillMaxWidth().clickable { nav.go(k) }, colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) { Column(Modifier.padding(16.dp)) { Text(t, fontWeight = FontWeight.Bold, fontSize = 18.sp); Status(s) } }
        }
        listOf(Triple("choques", tr("Choques"), tr("Cartas que piden dos o más decks y no te alcanzan · {0}", x.clashes().size)),
            Triple("faltantes", tr("Faltantes"), tr("Tu lista de compra con precios · {0}", x.missing(false).size)),
            Triple("dobles", tr("Dobles"), tr("Copias de más · {0}", x.doubles().size))).forEach { (k, t, s) ->
            Card(Modifier.fillMaxWidth().clickable { nav.go(Route.List(k)) }, colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) {
                Column(Modifier.padding(16.dp)) { Text(t, fontWeight = FontWeight.Bold, fontSize = 18.sp); Status(s) }
            }
        }
        Card(Modifier.fillMaxWidth().clickable { nav.go(Route.Import) }, colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) {
            Column(Modifier.padding(16.dp)) { Text(tr("Importar y respaldo"), fontWeight = FontWeight.Bold, fontSize = 18.sp); Status(tr("Archivo CSV, lista pegada, deck compartido o respaldo")) }
        }
        listOf(Triple(Route.Prices, tr("Precios en el tiempo"), tr("Cuánto vale tu colección y qué cartas suben o bajan")), Triple(Route.History, tr("Historial de partidas"), tr("Quién gana, con qué comandante y cuánto duran"))).forEach { (k, t, s) ->
            Card(Modifier.fillMaxWidth().clickable { nav.go(k) }, colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) { Column(Modifier.padding(16.dp)) { Text(t, fontWeight = FontWeight.Bold, fontSize = 18.sp); Status(s) } }
        }
        SecurityCard(app, lock)
        LanguageCard()
        ReportsCard()
        val lib = app.library; val li = lib.info
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) { Column(Modifier.padding(16.dp)) {
            Text(tr("Librería del escáner"), fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Status(if (li == null) tr("Se guarda en tu teléfono para reconocer cartas por su dibujo y sin internet. Pesa unos 4 MB.") else tr("{0} mil ediciones · {1} MB · versión del {2}. Se actualiza sola cada semana.", li.prints / 1000, li.size / 100_000 / 10.0, li.date.split('-').let { d -> d.reversed().joinToString("/") }))
            if (lib.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp), color = Ink.acc, trackColor = Ink.line)
            else { if (lib.failed) Status(tr("No se pudo descargar. Revisa tu internet."), Ink.hot); TextButton(onClick = { lib.check(true) }, contentPadding = PaddingValues(0.dp)) { Text(if (li == null) tr("Descargar ahora") else tr("Buscar actualización"), color = Ink.acc) } }
        } }
        Spacer(Modifier.height(12.dp))
        Status(tr("Datos e imágenes de cartas: Scryfall. Combos: Commander Spellbook. Decks de torneo: TopDeck.gg. Mazoteca es contenido de fans no oficial permitido por la Fan Content Policy; no está aprobado por Wizards of the Coast."))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListScreen(app: AppState, nav: Nav, kind: String) {
    val x = app.x; val clip = LocalClipboardManager.current; val uri = LocalUriHandler.current
    var pick by remember { mutableStateOf<Set<String>?>(null) }
    var extra by rememberSaveable { mutableStateOf(false) }
    fun copy(l: List<String>) { clip.setText(AnnotatedString(l.joinToString("\n"))); app.toast = AppState.Toast(tr("Lista copiada."), false) }
    val title = mapOf("choques" to tr("Choques"), "faltantes" to tr("Faltantes"), "dobles" to tr("Dobles"))[kind] ?: kind
    Column(Modifier.fillMaxSize()) {
        Bar(title, nav.back)
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 30.dp)) {
            when (kind) {
                "choques" -> {
                    val ids = (pick ?: x.decks.map { it.id }.toSet()).filter { it in app.store.decks }.toSet(); val cl = x.clashes(ids); val best = x.bestCombo()
                    item {
                        if (x.decks.size > 1) { Text(tr("Elige los decks que quieres tener armados al mismo tiempo"), fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { x.decks.forEach { d -> Pill(d.name, d.id in ids) { pick = if (d.id in ids) ids - d.id else ids + d.id } } } }
                        Status(if (cl.isEmpty()) tr("Sin choques: esos decks pueden estar armados al mismo tiempo.") else tr("Estas cartas las piden varios decks y no te alcanzan."))
                        if (cl.isNotEmpty() && best.isNotEmpty()) Text(tr("Puedes tener armados a la vez: ") + best.mapNotNull { app.store.decks[it]?.name }.joinToString(), Modifier.padding(vertical = 10.dp), fontWeight = FontWeight.SemiBold)
                        if (x.clashes().isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Secondary(tr("Elegir los que conviven")) { pick = best.toSet() }; TextButton(onClick = { pick = null }) { Text(tr("Todos")) } }
                    }
                    itemsIndexed(cl) { i, c -> Row(Modifier.fillMaxWidth().clickable { nav.go(Route.CardView(c.k, list = cl.map { CardRef(it.k) }, start = i)) }.padding(vertical = 10.dp)) {
                        Column(Modifier.weight(1f)) { Text(x.nameOf(c.k), fontWeight = FontWeight.SemiBold); Status(c.by.joinToString { "${it.first.name} (${it.second})" }) }
                        Text(tr("Tienes {0}, piden {1}", x.own[c.k] ?: 0, c.sum), color = Ink.hot, fontSize = 13.sp)
                    }; HorizontalDivider(color = Ink.line) }
                }
                "faltantes" -> {
                    val m = x.missing(extra); val cost = m.sumOf { (app.oneUsd(it.k) ?: 0.0) * it.lack }
                    item {
                        app.mxn(cost)?.let { Text(tr("≈ {0} en total", it), fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                        Status(if (extra) tr("Para tener todos tus decks armados al mismo tiempo.") else tr("Para poder armar cada deck, uno a la vez."))
                        Row(verticalAlignment = Alignment.CenterVertically) { Text(tr("Incluir copias extra para evitar choques"), Modifier.weight(1f)); Switch(extra, { extra = it }) }
                        if (m.isNotEmpty()) Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Secondary(tr("Copiar lista")) { copy(m.map { "${it.lack} ${x.nameOf(it.k)}" }) }; Secondary(tr("Abrir MTG México")) { uri.openUri("https://www.mtgmexico.com/pages/multi-card-search") } }
                        if (m.isNotEmpty()) Status(tr("Copia la lista y pégala en la búsqueda múltiple de MTG México."))
                    }
                    itemsIndexed(m) { i, l -> Row(Modifier.fillMaxWidth().clickable { nav.go(Route.CardView(l.k, list = m.map { CardRef(it.k) }, start = i)) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${l.lack}", Modifier.width(30.dp), color = Ink.hot, fontWeight = FontWeight.Bold)
                        Column(Modifier.weight(1f)) { Text(x.nameOf(l.k), fontWeight = FontWeight.SemiBold); Status(l.by.joinToString { it.first.name }) }
                        app.mxn(app.oneUsd(l.k)?.times(l.lack))?.let { Status(it) }
                    }; HorizontalDivider(color = Ink.line) }
                }
                else -> {
                    val ds = x.doubles()
                    item { Status(tr("Sobran las que no usarías ni armando todos tus decks a la vez; siempre se aparta al menos una.")); if (ds.any { it.spare > 0 }) Secondary(tr("Copiar las que sobran"), Modifier.padding(vertical = 10.dp)) { copy(ds.filter { it.spare > 0 }.map { "${it.spare} ${x.nameOf(it.k)}" }) } }
                    itemsIndexed(ds) { i, s -> Row(Modifier.fillMaxWidth().clickable { nav.go(Route.CardView(s.k, list = ds.map { CardRef(it.k) }, start = i)) }.padding(vertical = 10.dp)) {
                        Column(Modifier.weight(1f)) { Text(x.nameOf(s.k), fontWeight = FontWeight.SemiBold); Status(tr("Tienes {0}, tus decks piden {1}", s.own, s.ask)) }
                        if (s.spare > 0) Text(tr("Sobran {0}", s.spare), color = Ink.ok, fontSize = 13.sp)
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
        if (v == null || v.cards.isEmpty()) LaunchedEffect(t) { msg = (c.exceptionOrNull()?.message ?: tr("Ese archivo no tiene cartas.")) to false; csv = null }
        else {
            var rep by remember { mutableStateOf(false) }; var decks by remember { mutableStateOf(true) }
            com.mazoteca.app.ui.ModalSheet({ csv = null }) {
                Text(tr("{0} en el archivo", plural(v.cards.sumOf { it.q }, tr("carta"), tr("cartas"))), fontSize = 22.sp, fontWeight = FontWeight.Black)
                if (v.lists > 0) Status(tr("Se omiten {0} de listas de deseos.", v.lists))
                if (app.x.own.isNotEmpty()) listOf(false to (tr("Sumarlas") to tr("Son cartas nuevas")), true to (tr("Reemplazar mi colección") to tr("Es la exportación completa; tus decks se conservan"))).forEach { (k, l) ->
                    Row(Modifier.fillMaxWidth().clickable { rep = k }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(rep == k, null); Column(Modifier.padding(start = 10.dp)) { Text(l.first, fontWeight = FontWeight.SemiBold); Status(l.second) } } }
                if (v.decks.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(tr("Crear {0}", plural(v.decks.size, tr("deck armado"), tr("decks armados")))); Status(v.decks.keys.joinToString()) }; Switch(decks, { decks = it }) }
                Primary(tr("Importar"), Modifier.fillMaxWidth()) { app.change("${plural(v.cards.sumOf { it.q }, tr("carta importada"), tr("cartas importadas"))}.") { it.importCsv(v, rep, decks) }; csv = null; nav.back() }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Bar(tr("Importar y respaldo"), nav.back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Primary(tr("Elegir archivo CSV"), Modifier.fillMaxWidth()) { pickTextFile { t -> if (t != null) { if (looksCsv(t)) csv = t else { text = t; msg = tr("Archivo cargado. Revisa y toca Agregar.") to true } } } }
            Status(tr("El que exportan ManaBox, Moxfield o Archidekt. En ManaBox: Colección → menú → Exportar."))
            HorizontalDivider(color = Ink.line)
            Text(tr("Pega una lista de cartas (una por línea, como “2 Sol Ring” o “1 Arcane Signet (C21) 234”), el respaldo de la web, o el enlace de un deck que te compartieron."), color = Ink.mut)
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 200.dp), label = { Text(tr("Lista o respaldo")) })
            msg?.let { Text(it.first, color = if (it.second) Ink.ok else Ink.hot) }
            Primary(tr("Agregar a mi colección"), Modifier.fillMaxWidth()) {
                val t = text.trim()
                if (t.startsWith("{")) {
                    val s = runCatching { json.decodeFromString(Store.serializer(), t) }.getOrNull()
                    if (s == null || s.app != "mazoteca") { msg = tr("Ese respaldo no se pudo leer.") to false; return@Primary }
                    app.replaceAll(s, tr("Respaldo restaurado: {0} y {1}.", plural(s.cards.values.sumOf { it.q }, tr("carta"), tr("cartas")), plural(s.decks.size, tr("deck"), tr("decks"))))
                    nav.back(); return@Primary
                }
                if ("#d=" in t) { val p = readShare(t); if (p == null) msg = tr("Ese enlace de deck no se pudo leer. Pide que te lo vuelvan a compartir.") to false else { nav.back(); nav.go(Route.View(p)) }; return@Primary }
                if (looksCsv(t)) { csv = t; return@Primary }
                val p = parseList(t, all = true)
                if (p.cards.isEmpty()) { msg = tr("No encontré cartas en el texto.") to false; return@Primary }
                app.change("${plural(p.cards.sumOf { it.q }, tr("carta agregada"), tr("cartas agregadas"))}.") { s -> s.addCards(p.cards.map { c -> Card(c.n, c.set, "", c.num, c.f, c.q) }) }
                nav.back()
            }
            Status(tr("Si pegas un respaldo de la web, reemplaza lo que tienes en este teléfono. Puedes deshacerlo justo después."))
            HorizontalDivider(color = Ink.line)
            Text(tr("Respaldo de este teléfono"), fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Secondary(tr("Copiar respaldo")) { clip.setText(AnnotatedString(app.exportJson())); msg = tr("Respaldo copiado. Pégalo en la web o guárdalo donde quieras.") to true }
                Secondary(tr("Compartir archivo")) { shareFile("Mazoteca respaldo.json", "application/json", app.exportJson()) }
            }
            val old = remember { Files.read("respaldo-anterior.json") }
            if (old != null) {
                Text(tr("Versión que no elegiste"), fontWeight = FontWeight.Bold)
                Status(tr("La colección que quedó fuera cuando este teléfono y tu Drive eran distintos."))
                Secondary(tr("Compartir esa versión")) { shareFile("Mazoteca version anterior.json", "application/json", old) }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}
