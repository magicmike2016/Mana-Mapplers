package com.mazoteca.app.life

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.Nav
import com.mazoteca.app.data.*
import com.mazoteca.app.ui.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

@Serializable data class Seat(val n: String, val c: String? = null, val life: Int = 0, val by: String? = null)
/** Una partida terminada. [win]: lugar del ganador; -1 si fue empate. [min]: minutos que duró, 0 si no se sabe. */
@Serializable data class Match(val at: Long, val min: Int = 0, val seats: List<Seat> = emptyList(), val win: Int = -1)

object Matches {
    fun load(): List<Match> = Files.read("partidas.json")?.let { runCatching { json.decodeFromString(ListSerializer(Match.serializer()), it) }.getOrNull() } ?: emptyList()
    fun save(l: List<Match>) = Files.write("partidas.json", json.encodeToString(ListSerializer(Match.serializer()), l))
    fun add(m: Match) = save(listOf(m) + load())
}

fun LifeGame.toMatch(win: Int, now: Long): Match {
    val m = if (at > 0) ((now - at) / 60_000).toInt() else 0
    // más de 12 horas: se quedó abierta de otro día, no se sabe cuánto duró
    return Match(now, if (m in 1..720) m else 0, players.map { Seat(it.name, it.commander, it.life, it.deadBy()) }, win)
}

data class Tally(val name: String, val won: Int, val played: Int) { val rate get() = won * 100 / played }
/** Ganadas y jugadas, por jugador o por comandante. Mayúsculas y acentos no cuentan. */
fun tally(l: List<Match>, by: (Seat) -> String?): List<Tally> {
    val m = LinkedHashMap<String, Tally>()
    for (g in l) g.seats.forEachIndexed { i, s -> val n = by(s)?.trim()?.ifEmpty { null } ?: return@forEachIndexed; val k = keyOf(n); val o = m[k] ?: Tally(n, 0, 0); m[k] = o.copy(won = o.won + if (g.win == i) 1 else 0, played = o.played + 1) }
    return m.values.sortedWith(compareByDescending<Tally> { it.won }.thenByDescending { it.rate }.thenBy { it.name })
}
fun minutes(n: Int) = if (n < 60) "$n min" else "${n / 60} h" + if (n % 60 > 0) " ${n % 60} min" else ""

@Composable
fun FinishSheet(g: LifeGame, onClose: () -> Unit, onSave: (Int) -> Unit) {
    val alive = g.players.indices.filter { g.players[it].deadBy() == null }
    var win by remember { mutableStateOf(if (alive.size == 1 && g.players.size > 1) alive[0] else null) }
    ModalSheet(onClose) {
        Text(tr("¿Quién ganó?"), fontSize = 22.sp, fontWeight = FontWeight.Black)
        (g.players.mapIndexed { i, p -> Triple(i, p.name, p.commander) } + Triple(-1, tr("Empate o sin ganador"), null)).forEach { (i, n, c) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.RadioButton) { win = i }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(win == i, null); Column(Modifier.padding(start = 12.dp)) { Text(n, fontWeight = FontWeight.SemiBold); c?.let { Status(it) } } } }
        Primary(tr("Guardar partida"), Modifier.fillMaxWidth(), enabled = win != null) { onSave(win!!) }
        Secondary(tr("Seguir jugando"), Modifier.fillMaxWidth(), onClick = onClose)
    }
}

@Composable
fun MatchesScreen(nav: Nav) {
    var l by remember { mutableStateOf(Matches.load()) }; var drop by remember { mutableStateOf<Match?>(null) }; var cmd by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Bar(tr("Historial de partidas"), nav.back)
        if (l.isEmpty()) { Column(Modifier.padding(16.dp)) { Text(tr("Aún no hay partidas guardadas."), fontWeight = FontWeight.Bold); Status(tr("En el contador de vidas, abre el menú del centro y toca Terminar partida. Si solo queda un jugador vivo, te lo pregunta la app.")) }; return@Column }
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 40.dp)) {
            item {
                val t = l.filter { it.min > 0 }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { listOfNotNull(tr("Partidas") to "${l.size}", if (t.isNotEmpty()) tr("Duración media") to minutes(t.sumOf { it.min } / t.size) else null).forEach { (a, b) ->
                    Surface(Modifier.weight(1f), RoundedCornerShape(14.dp), Ink.surface) { Column(Modifier.padding(12.dp)) { Status(a); Text(b, fontSize = 22.sp, fontWeight = FontWeight.Black) } } } }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(tr("Jugadores"), !cmd) { cmd = false }; Pill(tr("Comandantes"), cmd) { cmd = true } }
                val rows = tally(l) { if (cmd) it.c else it.n }
                if (rows.isEmpty()) Status(tr("Elige el comandante de cada jugador al preparar la partida y aquí verás cuántas gana cada uno."))
                rows.take(20).forEach { r -> Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(r.name, fontWeight = FontWeight.SemiBold); LinearProgressIndicator({ r.rate / 100f }, Modifier.fillMaxWidth().padding(top = 5.dp).height(5.dp), color = Ink.acc, trackColor = Ink.surface, gapSize = 0.dp, drawStopIndicator = {}) }
                    Column(horizontalAlignment = Alignment.End) { Text("${r.rate} %", fontWeight = FontWeight.Bold); Status(tr("Ganó {0} de {1}", r.won, r.played)) } } }
                SectionTitle(tr("Partidas"))
            }
            items(l) { m ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Status(dayText(dayOf(m.at), true) + if (m.min > 0) " · " + minutes(m.min) else "")
                        val w = m.seats.getOrNull(m.win); Text(if (w == null) tr("Empate") else tr("Ganó {0}", w.n), fontWeight = FontWeight.Bold); w?.c?.let { Text(it, color = Ink.acc, fontSize = 14.sp) }
                        val o = m.seats.filterIndexed { i, _ -> i != m.win }; if (o.isNotEmpty()) Status((if (w == null) "" else tr("Contra ")) + o.joinToString { it.n + (it.c?.let { c -> " ($c)" } ?: "") })
                    }
                    IconButton(onClick = { drop = m }) { Icon(Icons.Default.Delete, tr("Borrar partida"), tint = Ink.mut) }
                }
                HorizontalDivider(color = Ink.line)
            }
            item { Status(tr("El historial se guarda solo en este teléfono."), modifier = Modifier.padding(top = 14.dp)) }
        }
    }
    drop?.let { m -> AlertDialog({ drop = null }, title = { Text(tr("¿Borrar esta partida?")) }, text = { Text(tr("También deja de contar en las estadísticas.")) }, confirmButton = { TextButton(onClick = { l = l - m; Matches.save(l); drop = null }) { Text(tr("Borrar"), color = Ink.hot) } }, dismissButton = { TextButton(onClick = { drop = null }) { Text(tr("Cancelar")) } }) }
}
