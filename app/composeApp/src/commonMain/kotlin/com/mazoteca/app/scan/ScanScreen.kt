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
import kotlinx.serialization.Serializable

/** A dónde van las cartas escaneadas. Sin deck: a la colección. */
@Serializable
data class ScanDest(val deck: String? = null, val sec: String = "", val also: Boolean = false)

/** Una carta ya guardada en esta sesión, para poder quitarla. */
data class Scanned(val name: String, val label: String, val img: String?, val card: Card?, val deck: String?, val sec: String, val q: Int)

fun Store.saveScan(c: Card, d: ScanDest): Store {
    var s = this
    if (d.deck == null || d.also) s = s.addCard(c)
    if (d.deck != null) s = s.addToDeck(d.deck, c.n, c.q, d.sec)
    return s
}

fun Store.undoScan(e: Scanned): Store {
    var s = this
    if (e.deck != null) s = s.takeFromDeck(e.deck, e.name, e.q, e.sec)
    if (e.card != null) { val id = cardId(e.card); s.cards[id]?.let { s = s.setQty(id, it.q - e.q) } }
    return s
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScanScreen(app: AppState, nav: Nav, deckId: String?) {
    val scope = rememberCoroutineScope()
    var dest by remember { mutableStateOf(if (deckId != null) ScanDest(deckId) else Files.read("escaner.json")?.let { runCatching { json.decodeFromString(ScanDest.serializer(), it) }.getOrNull() }?.takeIf { it.deck == null || it.deck in app.store.decks } ?: ScanDest()) }
    var picking by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    var cam by remember { mutableStateOf(CamState.Asking) }
    var sets by remember { mutableStateOf(Files.read("ediciones.txt")?.split(',')?.toSet() ?: emptySet()) }
    var hit by remember { mutableStateOf<Hit?>(null) }
    var prints by remember { mutableStateOf<List<SfCard>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var finish by remember { mutableStateOf("nonfoil") }
    var keepFinish by remember { mutableStateOf("nonfoil") }
    var lang by remember { mutableStateOf("en") }
    var cond by remember { mutableStateOf("NM") }
    var qty by remember { mutableStateOf(1) }
    var langOpen by remember { mutableStateOf(false) }
    val log = remember { mutableStateListOf<Scanned>() }
    // Lectura: no va en estado de Compose porque cambia varias veces por segundo
    val votes = remember { Votes() }
    val mem = remember { object { var done: String? = null; var blank = 0; var wait = 0L } }
    KeepScreenOn()
    LaunchedEffect(Unit) {
        if (sets.isEmpty() || (Files.read("ediciones-t.txt")?.toLongOrNull() ?: 0) < nowMs() - 7 * 86_400_000L)
            runCatching { app.sf.setCodes() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { sets = it.toSet(); Files.write("ediciones.txt", it.joinToString(",")); Files.write("ediciones-t.txt", nowMs().toString()) }
    }
    fun setDest(d: ScanDest) { dest = d; if (deckId == null) Files.write("escaner.json", json.encodeToString(ScanDest.serializer(), d)) }
    fun next() { hit = null; prints = null; qty = 1; votes.clear(); mem.blank = 0 }
    fun loadPrints(h: Hit) { scope.launch { val l = mutableListOf<SfCard>(); runCatching { app.sf.prints(h.card.name) { l += it } }; if (hit?.card?.name == h.card.name) prints = l.ifEmpty { listOf(h.card) } } }
    fun save(h: Hit) {
        val sc = h.card
        val c = Card(app.x.name[keyOf(sc.name)] ?: sc.name, sc.set.uppercase(), sc.set_name, sc.collector_number, if (finish == "nonfoil") "" else finish, qty, lang, cond)
        app.remember(sc)
        val d = dest
        app.change(null) { it.saveScan(c, d) }
        log.add(0, Scanned(c.n, "${c.s} #${c.c}" + if (c.f.isNotEmpty()) " · ${FINISH[c.f]}" else "", sc.img("small"), if (d.deck == null || d.also) c else null, d.deck, d.sec, c.q))
        msg = "✓ ${c.n}. ¡La siguiente!"; keepFinish = finish; next()
    }
    fun onReading(r: Reading) {
        if (hit != null || busy || picking) return
        if (r.name == null && r.print == null) { if (++mem.blank > 6) mem.done = null; return }
        mem.blank = 0
        if (nowMs() < mem.wait) return
        val v = votes.add(r) ?: return
        // la misma carta no se vuelve a leer hasta que la quites
        val key = v.name?.let { keyOf(it) } ?: v.print!!
        if (mem.done != null && (key == mem.done || similar(key, mem.done!!) > .8)) { votes.clear(); return }
        busy = true; msg = "Buscando ${v.name ?: v.print}…"
        scope.launch {
            try {
                val h = findCard(app.sf, v)
                if (h == null) { msg = "No la reconocí. Acércala, con buena luz y sin reflejos."; mem.wait = nowMs() + 1200 }
                else {
                    val fins = h.card.finishes.ifEmpty { listOf("nonfoil") }
                    finish = if (h.foil && "foil" in fins) "foil" else if (keepFinish in fins) keepFinish else fins[0]
                    lang = h.lang; mem.done = key; msg = null
                    if (auto && h.sure) save(h) else { hit = h; prints = null; if (!h.sure) loadPrints(h) }
                }
            } catch (e: Exception) { msg = (e.message ?: "No se pudo buscar.") + " Para reconocer cartas se necesita internet."; mem.wait = nowMs() + 4000 }
            votes.clear(); busy = false
        }
    }
    val deck = dest.deck?.let { app.store.decks[it] }
    val destName = if (deck == null) "Mi colección" else (if (dest.sec == "S") "Posibles cartas de " else "") + deck.name

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Marco del tamaño de una carta, arriba para dejar lugar al panel
            val cw = minOf(maxWidth * .84f, (maxHeight * .53f) * (63f / 88f)); val ch = cw * (88f / 63f); val top = maxHeight * .1f + 8.dp
            val g = Guide(((maxWidth - cw) / 2 / maxWidth), top / maxHeight, ((maxWidth + cw) / 2 / maxWidth), (top + ch) / maxHeight)
            CameraReader(Modifier.fillMaxSize(), torch, g, hit == null && !busy && !picking, { cam = it }, { readCard(it, g, sets) }) { onReading(it) }
            if (cam == CamState.On) Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                drawRect(Color.Black.copy(alpha = .55f))
                val o = Offset(size.width * g.l, size.height * g.t); val s = Size(size.width * (g.r - g.l), size.height * (g.b - g.t)); val rad = CornerRadius(14.dp.toPx())
                drawRoundRect(Color.Transparent, o, s, rad, blendMode = BlendMode.Clear)
                drawRoundRect(if (busy) Ink.hot else Ink.acc, o, s, rad, style = Stroke(3.dp.toPx()))
            }
            Column(Modifier.align(Alignment.TopCenter).offset(y = top + ch + 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (cam == CamState.On && hit == null) Text(msg ?: "Pon la carta dentro del marco", maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(.6f)).padding(horizontal = 14.dp, vertical = 8.dp), color = Color.White, textAlign = TextAlign.Center)
            }
        }
        when (cam) {
            CamState.Denied -> Notice("Para escanear, Mazoteca necesita la cámara.", "Las imágenes se leen en tu teléfono y no se guardan ni se envían.", "Abrir ajustes") { openAppSettings() }
            CamState.NoCamera -> Notice("No se pudo abrir la cámara.", "Puede que otra app la esté usando. También puedes agregar cartas por nombre.", "Agregar por nombre") { nav.back(); nav.go(Route.AddCard()) }
            else -> {}
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = nav.back) { Icon(Icons.Default.Close, "Cerrar escáner", tint = Color.White) }
            Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(.55f)).clickable { picking = true }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Guardar en", color = Color.White.copy(.7f), fontSize = 11.sp); Text(destName, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Icon(Icons.Default.ArrowDropDown, "Cambiar destino", tint = Color.White)
            }
            IconButton(onClick = { torch = !torch }) { Icon(if (torch) Icons.Default.FlashOn else Icons.Default.FlashOff, if (torch) "Apagar luz" else "Encender luz", tint = if (torch) Ink.acc else Color.White) }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Ink.bg).heightIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(if (hit == null) 4.dp else 10.dp)) {
            val h = hit
            if (h == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Modo seguido", fontWeight = FontWeight.Bold); if (log.isEmpty()) Status("Guarda sin preguntar cuando reconoce la edición.") }
                    Switch(auto, { auto = it })
                }
                if (auto) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Status("Voy a escanear:"); Pill("Normal", keepFinish == "nonfoil") { keepFinish = "nonfoil" }; Pill("Foil", keepFinish == "foil") { keepFinish = "foil" } }
                if (log.isNotEmpty()) {
                    Text(plural(log.sumOf { it.q }, "carta guardada", "cartas guardadas"), fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(log) { e ->
                            Column(Modifier.width(62.dp)) {
                                Box { CardPic(e.img, e.name, Modifier.fillMaxWidth())
                                    Icon(Icons.Default.Close, "Quitar ${e.name}", Modifier.align(Alignment.TopEnd).size(26.dp).clip(CircleShape).background(Ink.danger).clickable { app.change(null) { it.undoScan(e) }; log.remove(e); msg = "${e.name}: quitada." }.padding(5.dp), tint = Color.White) }
                                Text(e.label + if (e.q > 1) " ×${e.q}" else "", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp, color = Ink.mut)
                            }
                        }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CardPic(h.card.img("small"), h.card.name, Modifier.width(92.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(h.card.name, fontWeight = FontWeight.Black, fontSize = 19.sp)
                        Status("${h.card.set_name} · ${h.card.set.uppercase()} #${h.card.collector_number}")
                        val p = when (finish) { "foil" -> h.card.prices.usd_foil; "etched" -> h.card.prices.usd_etched; else -> h.card.prices.usd }?.toDoubleOrNull()
                        app.mxn(p)?.let { Text(it, fontWeight = FontWeight.Bold) }
                        if (!h.sure) Status("No alcancé a leer la edición: revisa cuál es.", Ink.hot)
                        if (prints == null) TextButton(onClick = { loadPrints(h) }, contentPadding = PaddingValues(0.dp)) { Text("Es otra edición") }
                    }
                }
                prints?.let { ps -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(ps) { c ->
                    val on = c.set == h.card.set && c.collector_number == h.card.collector_number
                    Column(Modifier.width(78.dp).then(if (on) Modifier.border(3.dp, Ink.acc, CardShape) else Modifier).clickable { hit = h.copy(card = c, sure = true); val f = c.finishes.ifEmpty { listOf("nonfoil") }; if (finish !in f) finish = f[0] }) { CardPic(c.img("small"), c.name, Modifier.fillMaxWidth()); Status("${c.set.uppercase()} #${c.collector_number}") }
                } } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    h.card.finishes.ifEmpty { listOf("nonfoil") }.forEach { f -> Pill(FINISH[f] ?: f, finish == f) { finish = f } }
                    Box { AssistChip(onClick = { langOpen = true }, label = { Text(langName(lang)) }, trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) }); DropdownMenu(langOpen, { langOpen = false }) { LANGS.forEach { (c, l) -> DropdownMenuItem({ Text(l) }, onClick = { lang = c; langOpen = false }) } } }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CONDS.forEach { (c, _) -> Pill(c, cond == c) { cond = c } } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { qty = maxOf(1, qty - 1) }) { Icon(Icons.Default.Remove, "Una menos") }
                    Text("$qty", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    IconButton(onClick = { qty = minOf(99, qty + 1) }) { Icon(Icons.Default.Add, "Una más") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { msg = null; next() }) { Text("No es") }
                    Primary("Guardar") { save(h) }
                }
            }
        }
    }
    if (picking) ModalSheet({ picking = false }) {
        Text("¿Dónde guardo las cartas?", fontSize = 22.sp, fontWeight = FontWeight.Black)
        Choice("Mi colección", null, dest.deck == null) { setDest(ScanDest()); picking = false }
        if (app.x.decks.isNotEmpty()) {
            Text("En un deck", fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Agregar también a mi colección"); Status("Actívalo si esas cartas todavía no están registradas.") }
                Switch(dest.also, { setDest(dest.copy(also = it)) })
            }
            app.x.decks.forEach { d ->
                Choice(d.name, d.fmt, dest.deck == d.id && dest.sec == "") { setDest(ScanDest(d.id, "", dest.also)); picking = false }
                if (d.fmt == "Commander") Choice("Posibles cartas de ${d.name}", null, dest.deck == d.id && dest.sec == "S", 20) { setDest(ScanDest(d.id, "S", dest.also)); picking = false }
            }
        }
        Secondary("Crear un deck nuevo", Modifier.fillMaxWidth()) {
            val id = newId(); val n = generateSequence(1) { it + 1 }.map { "Deck escaneado" + if (it > 1) " $it" else "" }.first { n -> app.store.decks.values.none { it.name == n } }
            app.change(null) { it.putDeck(Deck(id, n, col = app.store.decks.size % DECK_COLORS.size)) }; setDest(ScanDest(id, "", dest.also)); picking = false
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
