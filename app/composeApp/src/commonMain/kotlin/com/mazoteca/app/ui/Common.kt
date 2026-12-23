package com.mazoteca.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.data.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Bar(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, fontWeight = FontWeight.Bold, maxLines = 1) },
        navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Regresar") } },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink.bg),
    )
}

@Composable
fun Status(text: String, color: Color = Ink.mut) = Text(text, color = color, fontSize = 13.sp)

fun deckColor(d: Deck) = Color(DECK_COLORS[d.col.coerceIn(0, DECK_COLORS.lastIndex)])

/** La carta que representa a un deck: su comandante o la primera que no sea tierra básica. */
fun commanderOf(d: Deck): DeckCard? = d.cards.firstOrNull { it.s == "C" } ?: d.cards.firstOrNull { keyOf(it.n) !in BASIC } ?: d.cards.firstOrNull()

fun AppState.imageFor(name: String): String? {
    val k = keyOf(name)
    x.prints[k]?.firstNotNullOfOrNull { image(it.second) }?.let { return it }
    return image(Card(name))
}

fun AppState.deckStatus(d: Deck): Pair<String, Color> {
    val s = x.stat(d)
    return if (d.built) { val lack = s.total - s.have; if (lack > 0) "Le faltan $lack" to Ink.hot else "Armado" to Ink.ok }
    else if (s.free == s.total) "Listo para armar" to Ink.ok else "En lista, ${s.busy + s.miss} sin libres" to Ink.mut
}

@Composable
fun Primary(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled, colors = ButtonDefaults.buttonColors(containerColor = Ink.acc, contentColor = Ink.onAcc)) { Text(text, fontWeight = FontWeight.ExtraBold) }

@Composable
fun Secondary(text: String, modifier: Modifier = Modifier, color: Color = Ink.ink, onClick: () -> Unit) =
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = color)) { Text(text, fontWeight = FontWeight.SemiBold) }

/** Barra de abajo con lo que se puede hacer con las cartas seleccionadas. */
@Composable
fun SelectionBar(title: String, onClear: () -> Unit, actions: @Composable RowScope.() -> Unit) = Column(Modifier.fillMaxWidth().background(Ink.surface).padding(horizontal = 16.dp, vertical = 8.dp)) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold); TextButton(onClick = onClear) { Text("Ninguna") } }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
}

/** Elegir un deck y si va a la lista o a posibles cartas. */
@Composable
fun DeckPicker(app: AppState, title: String, except: String?, onClose: () -> Unit, onPick: (String, String) -> Unit) = com.mazoteca.app.life.ModalSheet(onClose) {
    Text(title, fontSize = 22.sp, fontWeight = FontWeight.Black)
    val ds = app.x.decks.filter { it.id != except }
    if (ds.isEmpty()) Text("No tienes otro deck.")
    ds.forEach { d -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) { Text(d.name, fontWeight = FontWeight.Bold); Status(d.fmt) }
        if (d.fmt == "Commander") TextButton(onClick = { onPick(d.id, "S") }) { Text("A posibles") }
        Button(onClick = { onPick(d.id, "") }) { Text("Al deck") }
    } }
}
