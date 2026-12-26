package com.mazoteca.app.scan

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*
import com.mazoteca.app.life.KeepScreenOn
import com.mazoteca.app.life.ModalSheet
import com.mazoteca.app.ui.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

private const val WEEK = 7 * 86_400_000L
private fun old(f: String) = (Files.read(f)?.toLongOrNull() ?: 0) < nowMs() - WEEK
/** Se arma una vez y queda en memoria mientras la app esté abierta. */
private var nameIndex: NameIndex? = null

@Composable
fun ScanScreen(app: AppState, nav: Nav, deckId: String?) {
    val scope = rememberCoroutineScope(); val buzz = LocalHapticFeedback.current
    val tray = remember { Tray() }
    var torch by remember { mutableStateOf(false) }
    var cam by remember { mutableStateOf(CamState.Asking) }
    var sets by remember { mutableStateOf(Files.read("ediciones.txt")?.split(',')?.toSet() ?: emptySet()) }
    var names by remember { mutableStateOf(nameIndex) }
    var msg by remember { mutableStateOf<String?>(null) }
    var foil by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf<ScanItem?>(null) }
    var doubt by remember { mutableStateOf<Doubt?>(null) }
    var list by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    val known = remember { mutableStateMapOf<String, List<SfCard>>() }
    KeepScreenOn()
    LaunchedEffect(Unit) {
        if (names == null) Files.read("nombres.txt")?.let { t -> withContext(Dispatchers.Default) { NameIndex(t.split('\n')) }.also { nameIndex = it; names = it } }
        if (sets.isEmpty() || old("ediciones-t.txt")) runCatching { app.sf.setCodes() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { sets = it.toSet(); Files.write("ediciones.txt", it.joinToString(",")); Files.write("ediciones-t.txt", nowMs().toString()) }
        if (names == null || old("nombres-t.txt")) runCatching { app.sf.cardNames() }.getOrNull()?.takeIf { it.size > 0 }?.let { l ->
            withContext(Dispatchers.Default) { Files.write("nombres.txt", l.joinToString("\n")); Files.write("nombres-t.txt", nowMs().toString()); NameIndex(l) }.also { nameIndex = it; names = it } }
    }
    fun add(c: SfCard, lang: String, isFoil: Boolean) { app.remember(c); val i = itemOf(c, if (isFoil || foil) "foil" else "nonfoil", lang); tray.add(i); last = tray.items[0]; buzz.performHapticFeedback(HapticFeedbackType.LongPress) }
    val flow = remember { ScanFlow(scope, SfLookup(app.sf), ::nowMs, { h, ps -> if (ps.isNotEmpty()) known[h.card.name] = ps; add(h.card, h.lang, h.foil) }, { d -> known[d.name] = d.prints; doubt = d }, { msg = it }) }
    val active = doubt == null && !list && !saving && edit == null
    fun loadPrints(n: String) { if (known[n].isNullOrEmpty()) scope.launch { val l = ArrayList<SfCard>(); runCatching { app.sf.prints(n, true) { l += it } }; if (l.isNotEmpty()) known[n] = l } }
    PlatformBack(enabled = list || doubt != null) { if (doubt != null) doubt = null else list = false }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Marco del tamaño de una carta, arriba para dejar lugar al panel
            val cw = minOf(maxWidth * .88f, (maxHeight * .6f) * (63f / 88f)); val ch = cw * (88f / 63f); val top = maxHeight * .1f + 8.dp
            val g = Guide(((maxWidth - cw) / 2 / maxWidth), top / maxHeight, ((maxWidth + cw) / 2 / maxWidth), (top + ch) / maxHeight)
            CameraReader(Modifier.fillMaxSize(), torch, g, active, { flow.zones(g) }, { cam = it }, { readCard(it, g, sets, names) }) { if (active) flow.onReading(it) }
            if (cam == CamState.On) Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                drawRect(Color.Black.copy(alpha = .45f))
                val o = Offset(size.width * g.l, size.height * g.t); val s = Size(size.width * (g.r - g.l), size.height * (g.b - g.t)); val rad = CornerRadius(14.dp.toPx())
                drawRoundRect(Color.Transparent, o, s, rad, blendMode = BlendMode.Clear)
                drawRoundRect(if (msg != null) Ink.hot else Ink.acc, o, s, rad, style = Stroke(3.dp.toPx()))
            }
            if (cam == CamState.On && doubt == null && (msg != null || last == null)) Text(msg ?: "Pon la carta dentro del marco", maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopCenter).offset(y = top + ch * .42f).clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(.65f)).padding(horizontal = 14.dp, vertical = 8.dp))
        }
        when (cam) {
            CamState.Denied -> Notice("Para escanear, Mazoteca necesita la cámara.", "Las imágenes se leen en tu teléfono y no se guardan ni se envían.", "Abrir ajustes") { openAppSettings() }
            CamState.NoCamera -> Notice("No se pudo abrir la cámara.", "Puede que otra app la esté usando. También puedes agregar cartas por nombre.", "Agregar por nombre") { nav.back(); nav.go(Route.AddCard()) }
            else -> {}
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = nav.back) { Icon(Icons.Default.Close, "Cerrar escáner", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { torch = !torch }) { Icon(if (torch) Icons.Default.FlashOn else Icons.Default.FlashOff, if (torch) "Apagar luz" else "Encender luz", tint = if (torch) Ink.acc else Color.White) }
        }
        val d = doubt
        if (d != null) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Ink.bg).hidesKeyboard().imePadding().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.padding(horizontal = 16.dp)) { Text(d.name, fontWeight = FontWeight.Black, fontSize = 19.sp); Status("¿Cuál edición es? Toca la tuya.") }
            Editions(app, d.prints, null) { add(it, d.lang, d.foil); doubt = null }
            TextButton(onClick = { doubt = null; flow.again() }, Modifier.padding(horizontal = 8.dp)) { Text("No es esta carta") }
        } else Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            last?.let { i -> val at = tray.items.indexOfFirst { it.same(i) }; val now = tray.items.getOrNull(at)
                if (now != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ink.bg).clickable { edit = at; loadPrints(now.n) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CardPic(now.img, now.n, Modifier.width(46.dp)); Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(now.n, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis); Status("${now.sn} · ${now.s} #${now.c}"); app.mxn(now.price)?.let { Status(it, Ink.ink) } }
                    if (now.fins.size > 1) Pill(if (now.f.isEmpty()) "Normal" else FINISH[now.f] ?: now.f, now.f.isNotEmpty()) { val n = flip(now); tray.change(at, n); last = n }
                    Text("×${now.q}", Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold)
                    IconButton(onClick = { val n = now.copy(q = now.q + 1); tray.change(at, n); last = n }) { Icon(Icons.Default.Add, "Una más de ${now.n}") }
                } }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.clip(CircleShape).background(Ink.bg).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { Pill("Normal", !foil) { foil = false }; Pill("Foil", foil) { foil = true } }
                Spacer(Modifier.weight(1f))
                if (tray.items.isNotEmpty()) Primary("Ver lista · ${tray.count}") { list = true }
            }
        }
        if (list) TrayList(app, tray, { list = false }, { edit = it; loadPrints(tray.items[it].n) }) { saving = true }
    }
    edit?.let { at -> tray.items.getOrNull(at)?.let { i -> ItemSheet(app, i, known[i.n], { edit = null }) { n -> tray.change(at, n); if (last?.same(i) == true) last = n; edit = null } } ?: run { edit = null } }
    if (saving) SaveSheet(app, tray, deckId, { saving = false }) { t -> tray.set(emptyList()); last = null; saving = false; list = false; msg = null; scope.launch { msg = t; kotlinx.coroutines.delay(2500); if (msg == t) msg = null } }
}

/** Pasa al siguiente acabado que exista de esa edición. */
private fun flip(i: ScanItem): ScanItem { val l = i.fins; val n = l[(l.indexOf(i.f.ifEmpty { "nonfoil" }) + 1) % l.size]; return i.copy(f = if (n == "nonfoil") "" else n) }

/** Ediciones en fila, con filtro por nombre, código, número o año. */
@Composable
private fun Editions(app: AppState, prints: List<SfCard>, on: ScanItem?, onPick: (SfCard) -> Unit) {
    var q by remember { mutableStateOf("") }; val t = keyOf(q)
    if (prints.size > 6) OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = { Text("Filtrar ediciones") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, keyboardOptions = DoneKey)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
        items(prints.filter { t.isEmpty() || t in keyOf("${it.set_name} ${it.set} #${it.collector_number} ${it.released_at?.take(4)}") }) { c ->
            val sel = on != null && on.s.equals(c.set, true) && on.c == c.collector_number
            Column(Modifier.width(138.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Elegir") { onPick(c) }) {
                CardPic(c.img("normal") ?: c.img("small"), c.name, Modifier.fillMaxWidth().then(if (sel) Modifier.border(3.dp, Ink.acc, CardShape) else Modifier))
                Text(c.set_name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Status("${c.set.uppercase()} #${c.collector_number}" + (c.released_at?.take(4)?.let { " · $it" } ?: "")); app.mxn((c.prices.usd ?: c.prices.usd_foil)?.toDoubleOrNull())?.let { Status(it) }
            }
        }
    }
}

@Composable
private fun TrayList(app: AppState, tray: Tray, close: () -> Unit, onEdit: (Int) -> Unit, onSave: () -> Unit) {
    var ask by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Ink.bg).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}) {
        Bar(plural(tray.count, "carta escaneada", "cartas escaneadas"), close)
        val worth = tray.items.sumOf { (it.price ?: 0.0) * it.q }
        if (worth > 0) app.mxn(worth)?.let { Status("Valen $it", modifier = Modifier.padding(horizontal = 16.dp)) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 8.dp)) {
            if (tray.items.isEmpty()) item { Text("La lista está vacía. Regresa y escanea tus cartas.", color = Ink.mut) }
            itemsIndexed(tray.items) { at, i ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CardPic(i.img, i.n, Modifier.width(66.dp).clickable { onEdit(at) })
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(i.n, fontWeight = FontWeight.Bold); Status("${i.sn} · ${i.s} #${i.c}"); Status(listOfNotNull(langName(i.lang), i.cond, app.mxn(i.price)).joinToString(" · "))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (i.fins.size > 1) Pill(if (i.f.isEmpty()) "Normal" else FINISH[i.f] ?: i.f, i.f.isNotEmpty()) { tray.change(at, flip(i)) } else Status(FINISH[i.f.ifEmpty { "nonfoil" }] ?: "Normal")
                            Spacer(Modifier.width(6.dp))
                            IconButton(onClick = { if (i.q > 1) tray.change(at, i.copy(q = i.q - 1)) }, enabled = i.q > 1, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.Remove, "Una menos de ${i.n}") }
                            Text("${i.q}", fontWeight = FontWeight.Bold)
                            IconButton(onClick = { tray.change(at, i.copy(q = i.q + 1)) }, Modifier.size(40.dp)) { Icon(Icons.Default.Add, "Una más de ${i.n}") }
                        }
                    }
                    Column { IconButton(onClick = { onEdit(at) }) { Icon(Icons.Default.Edit, "Editar ${i.n}") }; IconButton(onClick = { tray.change(at, null) }) { Icon(Icons.Default.Delete, "Quitar ${i.n}", tint = Ink.hot) } }
                }
                HorizontalDivider(color = Ink.line)
            }
        }
        if (tray.items.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Secondary("Limpiar", color = Ink.hot) { ask = true }; Primary("Guardar en…", Modifier.weight(1f), onClick = onSave) }
    }
    if (ask) AlertDialog({ ask = false }, title = { Text("¿Limpiar la lista?") }, text = { Text("Se quitan ${plural(tray.count, "carta", "cartas")} sin guardar.") },
        confirmButton = { TextButton(onClick = { ask = false; tray.set(emptyList()); close() }) { Text("Limpiar", color = Ink.hot) } }, dismissButton = { TextButton(onClick = { ask = false }) { Text("Cancelar") } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemSheet(app: AppState, i: ScanItem, prints: List<SfCard>?, close: () -> Unit, onSave: (ScanItem) -> Unit) {
    var n by remember { mutableStateOf(i) }; var langs by remember { mutableStateOf(false) }
    ModalSheet(close) {
        Text(i.n, fontSize = 22.sp, fontWeight = FontWeight.Black); Status("${n.sn} · ${n.s} #${n.c}"); app.mxn(n.price)?.let { Text(it, fontWeight = FontWeight.Bold) }
        if (prints == null) Status("Buscando sus ediciones…") else Editions(app, prints, n) { c -> app.remember(c); n = itemOf(c, n.f.ifEmpty { "nonfoil" }, n.lang, n.q, n.cond) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            n.fins.forEach { f -> val v = if (f == "nonfoil") "" else f; Pill(FINISH[f] ?: f, n.f == v) { n = n.copy(f = v) } }
            Box { AssistChip(onClick = { langs = true }, label = { Text(langName(n.lang)) }, trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) }); DropdownMenu(langs, { langs = false }) { LANGS.forEach { (c, l) -> DropdownMenuItem({ Text(l) }, onClick = { n = n.copy(lang = c); langs = false }) } } }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CONDS.forEach { (c, _) -> Pill(c, n.cond == c) { n = n.copy(cond = c) } } }
        Primary("Listo", Modifier.fillMaxWidth()) { onSave(n) }
    }
}

@Composable
private fun SaveSheet(app: AppState, tray: Tray, deckId: String?, close: () -> Unit, onDone: (String) -> Unit) {
    var dest by remember { mutableStateOf((Files.read("escaner.json")?.let { runCatching { json.decodeFromString(ScanDest.serializer(), it) }.getOrNull() } ?: ScanDest()).let { d -> if (deckId != null) d.copy(deck = deckId, sec = "") else if (d.deck == null || d.deck in app.store.decks) d else ScanDest(also = d.also) }) }
    var fresh by remember { mutableStateOf<String?>(null) }; var cmdr by remember { mutableStateOf(true) }
    val toDeck = fresh != null || dest.deck != null; val cards = plural(tray.count, "carta", "cartas")
    ModalSheet(close) {
        Text("¿Dónde guardo ${if (tray.count == 1) "la carta" else "las $cards"}?", fontSize = 22.sp, fontWeight = FontWeight.Black)
        Choice("Mi colección", null, !toDeck) { fresh = null; dest = dest.copy(deck = null) }
        Text("En un deck", fontWeight = FontWeight.Bold)
        Choice("Crear un deck nuevo", null, fresh != null) { if (fresh == null) fresh = "" }
        if (fresh != null) { OutlinedTextField(fresh!!, { fresh = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Nombre del deck") }, singleLine = true, keyboardOptions = DoneKey); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Commander", cmdr) { cmdr = true }; Pill("Otro formato", !cmdr) { cmdr = false } } }
        app.x.decks.forEach { d -> Choice(d.name, d.fmt, fresh == null && dest.deck == d.id) { fresh = null; dest = dest.copy(deck = d.id, sec = "") }
            if (fresh == null && dest.deck == d.id) Row(Modifier.padding(start = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Al deck", dest.sec == "") { dest = dest.copy(sec = "") }; Pill(if (d.fmt == "Commander") "Posibles cartas" else "Sideboard", dest.sec == "S") { dest = dest.copy(sec = "S") } } }
        if (toDeck) {
            HorizontalDivider(color = Ink.line); Text("¿También en tu colección?", fontWeight = FontWeight.Bold)
            Choice("En el deck y en mi colección", null, dest.also) { dest = dest.copy(also = true) }
            Choice("Solo en el deck", null, !dest.also) { dest = dest.copy(also = false) }
            Status("Elige solo en el deck si ya tenías esas cartas registradas.")
        }
        Primary("Guardar $cards", Modifier.fillMaxWidth()) {
            val l = tray.items; val f = fresh; val nd = if (f != null) Deck(newId(), f.trim().ifEmpty { "Deck escaneado" }, if (cmdr) "Commander" else "Otro", app.store.decks.size % DECK_COLORS.size) else null
            val to = if (nd != null) dest.copy(deck = nd.id, sec = "") else dest
            app.change(null) { s -> (if (nd != null) s.putDeck(nd) else s).saveScans(l, to) }
            Files.write("escaner.json", json.encodeToString(ScanDest.serializer(), to))
            onDone("✓ $cards en ${to.deck?.let { app.store.decks[it]?.name } ?: "tu colección"}" + if (to.deck != null && to.also) " y en tu colección" else "")
        }
    }
}

@Composable
private fun Choice(t: String, sub: String?, on: Boolean, indent: Int = 0, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(start = indent.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(on, onClick); Text(t, Modifier.weight(1f), fontWeight = FontWeight.SemiBold); sub?.let { Status(it) }
    }

@Composable
private fun BoxScope.Notice(t: String, s: String, b: String, onClick: () -> Unit) =
    Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(t, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp, textAlign = TextAlign.Center); Text(s, color = Color.White.copy(.8f), textAlign = TextAlign.Center); Primary(b, onClick = onClick)
    }
