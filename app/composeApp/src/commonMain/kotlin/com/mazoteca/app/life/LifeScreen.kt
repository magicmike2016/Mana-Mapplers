package com.mazoteca.app.life

import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mazoteca.app.PlatformBack
import com.mazoteca.app.data.*
import com.mazoteca.app.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
data class Player(
    val name: String,
    val life: Int,
    val poison: Int = 0,
    val cmd: Map<Int, Int> = emptyMap(),   // daño de comandante recibido, por jugador que lo hizo
    val commander: String? = null,
    val art: String? = null,
    val artist: String? = null,
    val color: Int = 0,
    val tokens: Map<String, Int> = emptyMap(),
)

@Serializable
data class LifeGame(val start: Int = 40, val players: List<Player> = emptyList(), val deaths: Map<Int, String> = emptyMap(),
    /** Cuándo empezó, y si ya se guardó en el historial. */
    val at: Long = 0, val done: Boolean = false)

/** Marcas y fichas que puede tener un jugador. [one]: solo un jugador a la vez; [max] 1 es de sí o no. */
data class TokenKind(val id: String, val icon: String, val name: String, val note: String, val max: Int = 99, val one: Boolean = false)
val STATES = listOf(
    TokenKind("monarca", "👑", "Monarca", "Roba una carta al final de tu turno. Lo tiene un solo jugador.", 1, true),
    TokenKind("iniciativa", "🗝", "Iniciativa", "Entras a Undercity. La tiene un solo jugador.", 1, true),
    TokenKind("ciudad", "🏙", "Bendición de la ciudad", "City's blessing, por Ascend. No se pierde.", 1),
    TokenKind("historia", "📖", "Historia perdurable", "The enduring story, por Storied. No se pierde.", 1),
    TokenKind("anillo", "💍", "El Anillo te tienta", "Cuántas veces, hasta 4.", 4),
    TokenKind("velocidad", "🏁", "Velocidad", "Start your engines, hasta 4.", 4),
    TokenKind("emblema", "🛡", "Emblemas", "De planeswalkers y otras cartas."),
)
val COUNTS = listOf(
    TokenKind("impuesto", "💰", "Impuesto de comandante", "Suma 2 por cada vez que lo lanzaste desde la zona de mando."),
    TokenKind("energia", "⚡", "Energía", ""), TokenKind("experiencia", "⭐", "Experiencia", ""), TokenKind("radiacion", "☢", "Radiación", ""),
    TokenKind("tesoro", "💎", "Tesoros", ""), TokenKind("comida", "🍎", "Comida", ""), TokenKind("pista", "🔍", "Pistas", ""), TokenKind("sangre", "🩸", "Sangre", ""),
    TokenKind("mapa", "🗺", "Mapas", ""), TokenKind("criatura", "🐾", "Fichas de criatura", ""),
)
/** Las que inventa el jugador se guardan como "+Nombre". */
fun tokenKind(id: String): TokenKind = (STATES + COUNTS).firstOrNull { it.id == id } ?: TokenKind(id, "🔹", id.removePrefix("+"), "")

fun LifeGame.setToken(i: Int, k: TokenKind, n: Int): LifeGame { val v = n.coerceIn(0, k.max)
    return copy(players = players.mapIndexed { j, p -> if (j == i) p.copy(tokens = if (v > 0) p.tokens + (k.id to v) else p.tokens - k.id) else if (k.one && v > 0) p.copy(tokens = p.tokens - k.id) else p }) }

val PLAYER_COLORS = listOf(0xFF8A2F5C, 0xFF1F6F8B, 0xFF2F6B4F, 0xFFA63A2B, 0xFF8A6200, 0xFF3D4F8A)

fun Player.deadBy(): String? = when {
    life <= 0 -> "life"; poison >= 10 -> "poison"; cmd.values.any { it >= 21 } -> "cmd"; else -> null
}

private fun loadGame(): LifeGame? = Files.read("vidas.json")?.let { runCatching { json.decodeFromString(LifeGame.serializer(), it) }.getOrNull() }?.takeIf { it.players.isNotEmpty() }
private fun saveGame(g: LifeGame) = Files.write("vidas.json", json.encodeToString(LifeGame.serializer(), g))

fun newGame(n: Int, start: Int, old: List<Player>) = LifeGame(start, (0 until n).map { i ->
    val o = old.getOrNull(i)
    Player(o?.name ?: "Jugador ${i + 1}", start, commander = o?.commander, art = o?.art, artist = o?.artist, color = o?.color ?: i)
}, at = nowMs())

@Composable
fun LifeScreen(app: AppState, onHistory: () -> Unit, onExit: () -> Unit) {
    val saved = remember { loadGame() }
    var game by remember { mutableStateOf(saved?.takeIf { !it.done }) }
    /** La que se acaba de guardar: la siguiente empieza con los mismos jugadores. */
    var before by remember { mutableStateOf(saved?.takeIf { it.done }) }
    var ending by remember { mutableStateOf(false) }
    var asked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0L) }
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var counters by remember { mutableStateOf<Int?>(null) }
    var tokens by remember { mutableStateOf<Int?>(null) }
    var dice by remember { mutableStateOf(false) }
    var rollNow by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf<LifeGame?>(null) }
    val bag = remember { PhraseBag() }
    KeepScreenOn()
    fun set(g: LifeGame) {
        // anota frase cuando alguien acaba de morir
        val deaths = g.deaths.toMutableMap()
        g.players.forEachIndexed { i, p ->
            val by = p.deadBy()
            if (by == null) deaths.remove(i) else if (i !in deaths) deaths[i] = when (by) { "poison" -> bag.next("poison", POISON_LINES); "cmd" -> bag.next("cmd", CMD_LINES); else -> bag.next("life", DEATH_LINES) }
        }
        game = g.copy(deaths = deaths); saveGame(game!!)
    }
    val g = game
    // atrás no saca de la partida: abre el menú para reiniciar, regresar o salir
    PlatformBack(enabled = true) { if (game == null) { if (last != null) { game = last; last = null } else onExit() } else menu = !menu }
    if (g == null) { Setup(app, last ?: before, onHistory, onExit) { set(it) }; return }
    val left = g.players.count { it.deadBy() == null }
    // si solo queda uno, se pregunta una vez; antes se da tiempo a leer la frase o corregir
    LaunchedEffect(left, g.at) { if (left == 1 && g.players.size > 1 && asked != g.at) { delay(3000); asked = g.at; ending = true } }
    if (ending) FinishSheet(g, { ending = false }) { w -> ending = false; Matches.add(g.toMatch(w, nowMs())); saveGame(g.copy(done = true)); before = g; last = null; game = null; app.toast = AppState.Toast("Partida guardada en el historial.", false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Table(g.players.size) { i, rot ->
            PlayerPanel(g.players[i], g.deaths[i], rot,
                onLife = { d -> set(g.copy(players = g.players.toMutableList().also { it[i] = it[i].copy(life = it[i].life + d) })) },
                onCounters = { counters = i }, onTokens = { tokens = i }, onEdit = { editing = i })
        }
        // menú y D20 al centro de la mesa, siempre a la mano
        val mid: @Composable () -> Unit = {
            FilledIconButton(onClick = { menu = true }, Modifier.size(52.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Ink.bg, contentColor = Ink.acc)) { Icon(Icons.Default.Menu, "Menú de la partida") }
            Box(Modifier.size(52.dp).clip(CircleShape).background(Ink.bg).clickable(onClickLabel = "Tirar D20") { rollNow = true; dice = true }.semantics { contentDescription = "Tirar D20" }, contentAlignment = Alignment.Center) { D20Shape("20", 40.dp) }
        }
        when (g.players.size) {
            1 -> Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { mid() }
            2 -> Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(12.dp)) { mid() }
            else -> Column(Modifier.align(Alignment.Center), verticalArrangement = Arrangement.spacedBy(8.dp)) { mid() }
        }
    }
    if (menu) ModalSheet({ menu = false }) {
        Text("Partida", fontSize = 22.sp, fontWeight = FontWeight.Black)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Secondary("Dado y moneda", Modifier.weight(1f)) { menu = false; rollNow = false; dice = true }
            Secondary("Reiniciar vidas", Modifier.weight(1f)) { menu = false; set(newGame(g.players.size, g.start, g.players)) }
        }
        Primary("Terminar partida", Modifier.fillMaxWidth()) { menu = false; ending = true }
        Secondary("Nueva partida (jugadores y comandantes)", Modifier.fillMaxWidth()) { menu = false; last = g; game = null }
        Secondary("Salir al menú principal", Modifier.fillMaxWidth()) { menu = false; onExit() }
        Secondary("Historial de partidas", Modifier.fillMaxWidth()) { menu = false; onHistory() }
        Secondary("Seguir jugando", Modifier.fillMaxWidth()) { menu = false }
        Status("La partida se guarda sola; si sales, sigue aquí cuando regreses.")
    }
    editing?.let { i -> PlayerEditor(app, g.players[i], { editing = null }) { p -> set(g.copy(players = g.players.toMutableList().also { it[i] = p })); editing = null } }
    counters?.let { i -> CountersSheet(g, i, { counters = null }) { set(it) } }
    tokens?.let { i -> TokensSheet(g, i, { tokens = null }) { set(it) } }
    if (dice) DiceSheet(g.players.map { it.name }, rollNow) { dice = false }
}

/** Acomoda a los jugadores alrededor de la mesa: los de los lados miran hacia afuera. */
@Composable
fun Table(n: Int, cell: @Composable (Int, Int) -> Unit) {
    Column(Modifier.fillMaxSize().padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (n) {
            1 -> Box(Modifier.weight(1f)) { cell(0, 0) }
            2 -> { Box(Modifier.weight(1f)) { cell(0, 180) }; Box(Modifier.weight(1f)) { cell(1, 0) } }
            else -> {
                val pairs = n / 2; val odd = n % 2 == 1
                for (r in 0 until pairs) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.weight(1f)) { cell(r * 2, 90) }
                    Box(Modifier.weight(1f)) { cell(r * 2 + 1, 270) }
                }
                if (odd) Box(Modifier.weight(.8f)) { cell(n - 1, 0) }
            }
        }
    }
}

/** Gira el contenido y también su espacio (para paneles de lado). */
fun Modifier.turned(deg: Int) = layout { m, c ->
    val swap = deg % 180 != 0
    val p = m.measure(if (swap) Constraints(c.minHeight, c.maxHeight, c.minWidth, c.maxWidth) else c)
    val w = if (swap) p.height else p.width; val h = if (swap) p.width else p.height
    layout(w, h) { p.placeWithLayer((w - p.width) / 2, (h - p.height) / 2) { rotationZ = deg.toFloat() } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlayerPanel(p: Player, death: String?, rot: Int, onLife: (Int) -> Unit, onCounters: () -> Unit, onTokens: () -> Unit, onEdit: () -> Unit) {
    var delta by remember { mutableStateOf(0) }
    LaunchedEffect(delta) { if (delta != 0) { delay(1600); delta = 0 } }
    val col = Color(PLAYER_COLORS[p.color % PLAYER_COLORS.size])
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(col)) {
        Box(Modifier.fillMaxSize().turned(rot)) {
            // la ilustración queda derecha para quien está sentado de ese lado
            if (p.art != null) AsyncImage(p.art, p.commander, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -.4f))
            Box(Modifier.fillMaxSize().background(if (p.art != null) Brush.radialGradient(listOf(Color.Black.copy(.62f), Color.Black.copy(.28f))) else Brush.verticalGradient(listOf(Color.Black.copy(.15f), Color.Black.copy(.55f)))))
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight().combinedClickable(onClick = { onLife(-1); delta -= 1 }, onLongClick = { onLife(-10); delta -= 10 }), contentAlignment = Alignment.CenterStart) {
                    Icon(Icons.Default.Remove, "Quitar vida a ${p.name}", Modifier.padding(16.dp).size(30.dp), tint = Color.White.copy(.6f))
                }
                Box(Modifier.weight(1f).fillMaxHeight().combinedClickable(onClick = { onLife(1); delta += 1 }, onLongClick = { onLife(10); delta += 10 }), contentAlignment = Alignment.CenterEnd) {
                    Icon(Icons.Default.Add, "Sumar vida a ${p.name}", Modifier.padding(16.dp).size(30.dp), tint = Color.White.copy(.6f))
                }
            }
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Cambiar nombre y comandante", onClick = onEdit).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(p.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    if (p.art == null) Text("+ Comandante", color = Color.White, fontSize = 12.sp, modifier = Modifier.clip(CircleShape).background(Color.Black.copy(.35f)).padding(horizontal = 8.dp, vertical = 3.dp))
                }
                Text("${p.life}", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Black, lineHeight = 72.sp)
                if (delta != 0) Text(if (delta > 0) "+$delta" else "$delta", color = if (delta > 0) Ink.ok else Ink.hot, fontWeight = FontWeight.Bold)
                Row(Modifier.padding(top = 4.dp, start = 8.dp, end = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.clip(CircleShape).background(Color.Black.copy(.45f)).clickable(onClickLabel = "Veneno y daño de comandante", onClick = onCounters).padding(horizontal = 12.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("☠ ${p.poison}", color = if (p.poison > 0) Color(0xFFB6F27A) else Color.White.copy(.8f), fontWeight = FontWeight.Bold)
                        Text("⚔ ${p.cmd.values.maxOrNull() ?: 0}", color = Color.White.copy(.85f), fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.clip(CircleShape).background(Color.Black.copy(.45f)).clickable(onClickLabel = "Tokens de ${p.name}", onClick = onTokens).padding(horizontal = 12.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        (STATES + COUNTS).map { it.id }.filter { it in p.tokens }.plus(p.tokens.keys.filter { it.startsWith("+") }).forEach { id -> val k = tokenKind(id); val n = p.tokens[id] ?: 0
                            Text(k.icon + (if (id.startsWith("+")) " " + k.name.take(12) else "") + if (k.max > 1) " $n" else "", Modifier.semantics { contentDescription = k.name + if (k.max > 1) ": $n" else "" }, color = Color.White, fontWeight = FontWeight.Bold) }
                        Text(if (p.tokens.isEmpty()) "+ Tokens" else "+", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                p.artist?.let { Text("Ilustración: $it", color = Color.White.copy(.6f), fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp)) }
            }
            if (death != null) Column(Modifier.fillMaxSize().background(Color(0xF2080E10)).clickable { }.padding(16.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("💀", fontSize = 44.sp)
                Text(p.name, color = Color.White, fontWeight = FontWeight.Black, fontSize = 20.sp)
                Text(death, color = Color.White, textAlign = TextAlign.Center, fontSize = 16.sp, modifier = Modifier.padding(vertical = 8.dp))
                TextButton(onClick = onCounters) { Text("Corregir contadores", color = Ink.acc) }
                TextButton(onClick = { onLife(1); }) { Text("+1 vida", color = Ink.acc) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModalSheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Color(0xFF0F1F25)) {
        Column(Modifier.hidesKeyboard().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
fun Stepper(label: String, value: Int, color: Color = Ink.ink, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
        IconButton(onClick = { onChange(-1) }) { Icon(Icons.Default.Remove, "Menos $label") }
        Text("$value", Modifier.widthIn(min = 32.dp), textAlign = TextAlign.Center, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = color)
        IconButton(onClick = { onChange(1) }) { Icon(Icons.Default.Add, "Más $label") }
    }
}

@Composable
fun CountersSheet(g: LifeGame, i: Int, onClose: () -> Unit, onSet: (LifeGame) -> Unit) {
    val p = g.players[i]
    fun upd(np: Player) = onSet(g.copy(players = g.players.toMutableList().also { it[i] = np }))
    ModalSheet(onClose) {
        Text(p.name, fontSize = 22.sp, fontWeight = FontWeight.Black)
        Stepper("Vidas", p.life) { upd(p.copy(life = p.life + it)) }
        Stepper("☠ Veneno", p.poison, if (p.poison >= 10) Ink.hot else Ink.ink) { upd(p.copy(poison = (p.poison + it).coerceAtLeast(0))) }
        Status("Con 10 de veneno, pierde.")
        if (g.players.size > 1) {
            Text("⚔ Daño de comandante recibido", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            Status("También resta vida. Con 21 del mismo comandante, pierde.")
            g.players.forEachIndexed { j, o -> if (j != i) {
                val v = p.cmd[j] ?: 0
                Stepper("De ${o.name}${o.commander?.let { " ($it)" } ?: ""}", v, if (v >= 21) Ink.hot else Ink.ink) { d ->
                    val nv = (v + d).coerceAtLeast(0); if (nv != v) upd(p.copy(cmd = p.cmd + (j to nv), life = p.life - (nv - v)))
                }
            } }
        }
    }
}

@Composable
fun TokensSheet(g: LifeGame, i: Int, onClose: () -> Unit, onSet: (LifeGame) -> Unit) {
    val p = g.players[i]; var own by remember { mutableStateOf("") }
    @Composable fun line(k: TokenKind) { val n = p.tokens[k.id] ?: 0
        if (k.max == 1) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(n > 0, role = Role.Switch) { onSet(g.setToken(i, k, if (it) 1 else 0)) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) { Text("${k.icon} ${k.name}", fontWeight = FontWeight.SemiBold); val who = if (k.one) g.players.filterIndexed { j, o -> j != i && k.id in o.tokens }.firstOrNull() else null; Status(if (who != null) "Ahora la tiene ${who.name}." else k.note) }
            Switch(n > 0, null) }
        else Column { Stepper("${k.icon} ${k.name}", n) { onSet(g.setToken(i, k, n + it)) }; if (k.note.isNotEmpty()) Status(k.note) } }
    ModalSheet(onClose) {
        Text("Tokens de ${p.name}", fontSize = 22.sp, fontWeight = FontWeight.Black)
        STATES.forEach { line(it) }
        HorizontalDivider(color = Ink.line); Text("Fichas y contadores", fontWeight = FontWeight.Bold)
        COUNTS.forEach { line(it) }; p.tokens.keys.filter { it.startsWith("+") }.forEach { line(tokenKind(it)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(own, { own = it.take(24) }, Modifier.weight(1f), label = { Text("Otro token") }, singleLine = true, keyboardOptions = DoneKey)
            Secondary("Agregar") { val t = own.trim(); if (t.isNotEmpty()) { val k = tokenKind("+$t"); onSet(g.setToken(i, k, (p.tokens[k.id] ?: 0) + 1)); own = "" } }
        }
        if (p.tokens.isNotEmpty()) TextButton(onClick = { onSet(g.copy(players = g.players.mapIndexed { j, o -> if (j == i) o.copy(tokens = emptyMap()) else o })) }) { Text("Quitar todos", color = Ink.hot) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Setup(app: AppState, old: LifeGame?, onHistory: () -> Unit, onExit: () -> Unit, onStart: (LifeGame) -> Unit) {
    var n by remember { mutableStateOf(old?.players?.size ?: 4) }
    var start by remember { mutableStateOf(old?.start ?: 40) }
    var ps by remember { mutableStateOf(newGame(6, 40, old?.players ?: emptyList()).players) }; var edit by remember { mutableStateOf<Int?>(null) }
    edit?.let { i -> PlayerEditor(app, ps[i], { edit = null }) { p -> ps = ps.toMutableList().also { it[i] = p }; edit = null } }
    Column(Modifier.fillMaxSize().background(Ink.bg).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Contador de vidas", fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            TextButton(onClick = onHistory) { Text("Historial") }; TextButton(onClick = onExit) { Text("Salir") }
        }
        Text("Jugadores", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (1..6).forEach { Pill("$it", n == it) { n = it } } }
        Text("Vidas iniciales", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(20, 25, 30, 40).forEach { Pill("$it", start == it) { start = it } } }
        Status("Commander se juega con 40.")
        Text("Quién juega y con qué comandante", fontWeight = FontWeight.Bold)
        ps.take(n).forEachIndexed { i, p -> Row(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(14.dp)).background(Color(PLAYER_COLORS[p.color % PLAYER_COLORS.size])).clickable { edit = i }, verticalAlignment = Alignment.CenterVertically) {
            if (p.art != null) AsyncImage(p.art, null, Modifier.width(88.dp).fillMaxHeight(), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(p.name, color = Color.White, fontWeight = FontWeight.Bold); Text(p.commander ?: "Elegir comandante de fondo", color = Color.White.copy(.85f), fontSize = 13.sp) }
            Icon(Icons.Default.Edit, "Editar a ${p.name}", Modifier.padding(14.dp), tint = Color.White) } }
        Primary("Empezar", Modifier.fillMaxWidth()) { onStart(newGame(n, start, ps)) }
    }
}

@Composable
fun PlayerEditor(app: AppState, p: Player, onClose: () -> Unit, onSave: (Player) -> Unit) {
    var name by remember { mutableStateOf(p.name) }
    var q by remember { mutableStateOf("") }
    var sug by remember { mutableStateOf(listOf<String>()) }
    var pick by remember { mutableStateOf(p.commander) }
    var art by remember { mutableStateOf(p.art) }
    var artist by remember { mutableStateOf(p.artist) }
    var busy by remember { mutableStateOf(false) }
    var color by remember { mutableStateOf(p.color) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val mine = remember { app.store.decks.values.mapNotNull { commanderOf(it)?.n }.distinct() }
    LaunchedEffect(q) { if (q.length < 3) { sug = emptyList(); return@LaunchedEffect }; delay(300); sug = runCatching { app.sf.autocomplete(q) }.getOrDefault(emptyList()).take(5) }
    fun choose(n: String) { pick = n; q = ""; sug = emptyList(); busy = true; err = null
        scope.launch { val c = runCatching { app.sf.named(n) }.getOrNull(); art = c?.img("art"); artist = c?.artist; if (c != null) pick = c.name; if (art == null) err = "No pude traer la ilustración. Revisa tu internet e intenta de nuevo."; busy = false } }
    ModalSheet(onClose) {
        Text("Jugador", fontSize = 22.sp, fontWeight = FontWeight.Black)
        OutlinedTextField(name, { name = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true, keyboardOptions = DoneKey)
        Text("Color", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { PLAYER_COLORS.forEachIndexed { i, c -> Box(Modifier.size(36.dp).clip(CircleShape).background(Color(c)).clickable { color = i }.then(if (color == i) Modifier.padding(4.dp).clip(CircleShape).background(Color.White.copy(.35f)) else Modifier)) } }
        Text("Comandante de fondo", fontWeight = FontWeight.Bold)
        if (mine.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(mine) { m -> Pill(m, pick == m) { choose(m) } } }
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text("Buscar otro comandante (en inglés)") }, singleLine = true, keyboardOptions = DoneKey)
        sug.forEach { s -> Text(s, Modifier.fillMaxWidth().clickable { choose(s) }.padding(vertical = 8.dp), fontWeight = FontWeight.SemiBold) }
        if (busy) Status("Buscando la ilustración…")
        err?.let { Status(it, Ink.hot) }
        if (art != null) Box(Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(14.dp))) { AsyncImage(art, pick, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (pick != null) TextButton(onClick = { pick = null; art = null; artist = null }) { Text("Quitar comandante") }
        Primary("Guardar", Modifier.fillMaxWidth()) { onSave(p.copy(name = name.ifBlank { p.name }, commander = pick, art = art, artist = artist, color = color)) }
    }
}

@Composable expect fun KeepScreenOn()
