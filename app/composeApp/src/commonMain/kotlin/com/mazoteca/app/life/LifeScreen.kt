package com.mazoteca.app.life

import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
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
)

@Serializable
data class LifeGame(val start: Int = 40, val players: List<Player> = emptyList(), val deaths: Map<Int, String> = emptyMap())

val PLAYER_COLORS = listOf(0xFF8A2F5C, 0xFF1F6F8B, 0xFF2F6B4F, 0xFFA63A2B, 0xFF8A6200, 0xFF3D4F8A)

/** Frases para cuando alguien muere. Todas escritas para Mazoteca. */
val DEATH_LINES = listOf(
    "Se fue a la pila de descarte de la vida.", "Tapped out. Para siempre.", "Ni el Sol Ring lo salvó.",
    "Mulligan a la siguiente partida.", "Murió como vivió: con la mano llena de tierras.", "F en el chat del cementerio.",
    "Exiliado de esta mesa.", "Su plan era perfecto… para el turno 12.", "Le faltó un counterspell.", "Ya puede ir por las pizzas.",
    "Sacrificado al dios del RNG.", "Game over. Barájalo y vuelve.", "Se le acabaron las vidas y las excusas.",
    "Su comandante pidió cambio de jugador.", "Ahora es oficialmente el que reparte.", "Descansa en paz, en el fondo de la biblioteca.",
)
val POISON_LINES = listOf("Lo infectaron más que un resfriado de oficina.", "Diez venenos, cero antídotos.", "Phyrexia manda saludos.")
val CMD_LINES = listOf("21 golpes del mismo comandante. Eso fue personal.", "Ese comandante le traía ganas.", "Comandante: 21. Víctima: 0.")

fun Player.deadBy(): String? = when {
    life <= 0 -> "life"; poison >= 10 -> "poison"; cmd.values.any { it >= 21 } -> "cmd"; else -> null
}

private fun loadGame(): LifeGame? = Files.read("vidas.json")?.let { runCatching { json.decodeFromString(LifeGame.serializer(), it) }.getOrNull() }?.takeIf { it.players.isNotEmpty() }
private fun saveGame(g: LifeGame) = Files.write("vidas.json", json.encodeToString(LifeGame.serializer(), g))

fun newGame(n: Int, start: Int, old: List<Player>) = LifeGame(start, (0 until n).map { i ->
    val o = old.getOrNull(i)
    Player(o?.name ?: "Jugador ${i + 1}", start, commander = o?.commander, art = o?.art, artist = o?.artist, color = i)
})

@Composable
fun LifeScreen(app: AppState, onExit: () -> Unit) {
    var game by remember { mutableStateOf(loadGame()) }
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var counters by remember { mutableStateOf<Int?>(null) }
    var dice by remember { mutableStateOf(false) }
    KeepScreenOn()
    fun set(g: LifeGame) {
        // anota frase cuando alguien acaba de morir
        val deaths = g.deaths.toMutableMap()
        g.players.forEachIndexed { i, p ->
            val by = p.deadBy()
            if (by == null) deaths.remove(i) else if (i !in deaths) deaths[i] = when (by) { "poison" -> POISON_LINES; "cmd" -> CMD_LINES; else -> DEATH_LINES }.random()
        }
        game = g.copy(deaths = deaths); saveGame(game!!)
    }
    val g = game
    if (g == null) { Setup(app, null, onExit) { set(it) }; return }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Table(g.players.size) { i, rot ->
            PlayerPanel(g.players[i], g.deaths[i], rot,
                onLife = { d -> set(g.copy(players = g.players.toMutableList().also { it[i] = it[i].copy(life = it[i].life + d) })) },
                onCounters = { counters = i }, onEdit = { editing = i })
        }
        // botón central
        FilledIconButton(onClick = { menu = true }, Modifier.align(Alignment.Center).size(56.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Ink.bg, contentColor = Ink.acc)) {
            Icon(Icons.Default.Menu, "Menú de la partida")
        }
    }
    if (menu) ModalSheet({ menu = false }) {
        Text("Partida", fontSize = 22.sp, fontWeight = FontWeight.Black)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Primary("Dado y moneda", Modifier.weight(1f)) { menu = false; dice = true }
            Secondary("Reiniciar vidas", Modifier.weight(1f)) { menu = false; set(newGame(g.players.size, g.start, g.players)) }
        }
        Secondary("Nueva partida (jugadores y comandantes)", Modifier.fillMaxWidth()) { menu = false; game = null }
        Secondary("Salir del contador", Modifier.fillMaxWidth()) { menu = false; onExit() }
        Status("La partida se guarda sola; si sales, sigue aquí cuando regreses.")
    }
    editing?.let { i -> PlayerEditor(app, g.players[i], { editing = null }) { p -> set(g.copy(players = g.players.toMutableList().also { it[i] = p })); editing = null } }
    counters?.let { i -> CountersSheet(g, i, { counters = null }) { set(it) } }
    if (dice) DiceSheet { dice = false }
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
fun PlayerPanel(p: Player, death: String?, rot: Int, onLife: (Int) -> Unit, onCounters: () -> Unit, onEdit: () -> Unit) {
    var delta by remember { mutableStateOf(0) }
    LaunchedEffect(delta) { if (delta != 0) { delay(1600); delta = 0 } }
    val col = Color(PLAYER_COLORS[p.color % PLAYER_COLORS.size])
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(col)) {
        if (p.art != null) AsyncImage(p.art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = .55f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(.15f), Color.Black.copy(.55f)))))
        Box(Modifier.fillMaxSize().turned(rot)) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight().combinedClickable(onClick = { onLife(-1); delta -= 1 }, onLongClick = { onLife(-10); delta -= 10 }), contentAlignment = Alignment.CenterStart) {
                    Icon(Icons.Default.Remove, "Quitar vida a ${p.name}", Modifier.padding(16.dp).size(30.dp), tint = Color.White.copy(.6f))
                }
                Box(Modifier.weight(1f).fillMaxHeight().combinedClickable(onClick = { onLife(1); delta += 1 }, onLongClick = { onLife(10); delta += 10 }), contentAlignment = Alignment.CenterEnd) {
                    Icon(Icons.Default.Add, "Sumar vida a ${p.name}", Modifier.padding(16.dp).size(30.dp), tint = Color.White.copy(.6f))
                }
            }
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(p.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onEdit).padding(horizontal = 10.dp, vertical = 4.dp))
                Text("${p.life}", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Black, lineHeight = 72.sp)
                if (delta != 0) Text(if (delta > 0) "+$delta" else "$delta", color = if (delta > 0) Ink.ok else Ink.hot, fontWeight = FontWeight.Bold)
                Row(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(.35f)).clickable(onClick = onCounters).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("☠ ${p.poison}", color = if (p.poison > 0) Color(0xFFB6F27A) else Color.White.copy(.8f), fontWeight = FontWeight.Bold)
                    Text("⚔ ${p.cmd.values.maxOrNull() ?: 0}", color = Color.White.copy(.85f), fontWeight = FontWeight.Bold)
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
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Color(0xFF0F1F25)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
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
fun DiceSheet(onClose: () -> Unit) {
    var result by remember { mutableStateOf<String?>(null) }
    var rolling by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun roll(f: () -> String) { scope.launch { rolling = true; repeat(8) { result = f(); delay(60L + it * 15) }; result = f(); rolling = false } }
    ModalSheet(onClose) {
        Text("Dado y moneda", fontSize = 22.sp, fontWeight = FontWeight.Black)
        Box(Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(18.dp)).background(Ink.surface), contentAlignment = Alignment.Center) {
            Text(result ?: "Toca un botón", fontSize = if (result != null && result!!.length <= 4) 64.sp else 26.sp, fontWeight = FontWeight.Black, color = if (rolling) Ink.mut else Ink.acc)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Primary("Dado de 6", Modifier.weight(1f)) { roll { "${Random.nextInt(1, 7)}" } }
            Primary("Dado de 20", Modifier.weight(1f)) { roll { "${Random.nextInt(1, 21)}" } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Secondary("Moneda", Modifier.weight(1f)) { roll { if (Random.nextBoolean()) "Cara" else "Cruz" } }
            Secondary("¿Quién empieza?", Modifier.weight(1f)) { roll { "Jugador ${Random.nextInt(1, 7)}" } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Setup(app: AppState, old: LifeGame?, onExit: () -> Unit, onStart: (LifeGame) -> Unit) {
    var n by remember { mutableStateOf(old?.players?.size ?: 4) }
    var start by remember { mutableStateOf(old?.start ?: 40) }
    Column(Modifier.fillMaxSize().background(Ink.bg).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Contador de vidas", fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            TextButton(onClick = onExit) { Text("Salir") }
        }
        Text("Jugadores", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (1..6).forEach { Pill("$it", n == it) { n = it } } }
        Text("Vidas iniciales", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(20, 25, 30, 40).forEach { Pill("$it", start == it) { start = it } } }
        Status("Commander se juega con 40. Al empezar, toca el nombre de cada jugador para cambiarlo y elegir su comandante.")
        Primary("Empezar", Modifier.fillMaxWidth()) { onStart(newGame(n, start, (Files.read("vidas-nombres.json")?.let { runCatching { json.decodeFromString(LifeGame.serializer(), it) }.getOrNull()?.players }) ?: emptyList())) }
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
    val scope = rememberCoroutineScope()
    val mine = remember { app.store.decks.values.mapNotNull { commanderOf(it)?.n }.distinct() }
    LaunchedEffect(q) { if (q.length < 3) { sug = emptyList(); return@LaunchedEffect }; delay(300); sug = runCatching { app.sf.autocomplete(q) }.getOrDefault(emptyList()).take(5) }
    fun choose(n: String) { pick = n; q = ""; sug = emptyList(); busy = true
        scope.launch { val c = runCatching { app.sf.named(n) }.getOrNull(); art = c?.img("art"); artist = c?.artist; if (c != null) pick = c.name; busy = false } }
    ModalSheet(onClose) {
        Text("Jugador", fontSize = 22.sp, fontWeight = FontWeight.Black)
        OutlinedTextField(name, { name = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true)
        Text("Color", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { PLAYER_COLORS.forEachIndexed { i, c -> Box(Modifier.size(36.dp).clip(CircleShape).background(Color(c)).clickable { color = i }.then(if (color == i) Modifier.padding(4.dp).clip(CircleShape).background(Color.White.copy(.35f)) else Modifier)) } }
        Text("Comandante de fondo", fontWeight = FontWeight.Bold)
        if (mine.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(mine) { m -> Pill(m, pick == m) { choose(m) } } }
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text("Buscar otro comandante (en inglés)") }, singleLine = true)
        sug.forEach { s -> Text(s, Modifier.fillMaxWidth().clickable { choose(s) }.padding(vertical = 8.dp), fontWeight = FontWeight.SemiBold) }
        if (busy) Status("Buscando la ilustración…")
        if (art != null) Box(Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(14.dp))) { AsyncImage(art, pick, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (pick != null) TextButton(onClick = { pick = null; art = null; artist = null }) { Text("Quitar comandante") }
        Primary("Guardar", Modifier.fillMaxWidth()) { onSave(p.copy(name = name.ifBlank { p.name }, commander = pick, art = art, artist = artist, color = color)) }
    }
}

@Composable expect fun KeepScreenOn()
