package com.mazoteca.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import com.mazoteca.app.data.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Bar(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, fontWeight = FontWeight.Bold, maxLines = 1) },
        navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Regresar")) } },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink.bg),
    )
}

@Composable
fun Status(text: String, color: Color = Ink.mut, modifier: Modifier = Modifier) = Text(text, modifier, color = color, fontSize = 13.sp)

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
    return if (d.built) { val lack = s.total - s.have; if (lack > 0) tr("Le faltan {0}", lack) to Ink.hot else tr("Armado") to Ink.ok }
    else if (s.free == s.total) tr("Listo para armar") to Ink.ok else tr("En lista, {0} sin libres", s.busy + s.miss) to Ink.mut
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
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold); TextButton(onClick = onClear) { Text(tr("Ninguna")) } }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
}

/** Elegir un deck y si va a la lista o a posibles cartas. */
@Composable
fun DeckPicker(app: AppState, title: String, except: String?, onClose: () -> Unit, onPick: (String, String) -> Unit) = com.mazoteca.app.ui.ModalSheet(onClose) {
    Text(title, fontSize = 22.sp, fontWeight = FontWeight.Black)
    val ds = app.x.decks.filter { it.id != except }
    if (ds.isEmpty()) Text(tr("No tienes otro deck."))
    ds.forEach { d -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) { Text(d.name, fontWeight = FontWeight.Bold); Status(tr(d.fmt)) }
        if (d.fmt == "Commander") TextButton(onClick = { onPick(d.id, "S") }) { Text(tr("A posibles")) }
        Button(onClick = { onPick(d.id, "") }) { Text(tr("Al deck")) }
    } }
}

/** Tocar un espacio vacío o deslizar la pantalla cierra el teclado (en iPhone no hay otro modo de quitarlo). */
@Composable
fun Modifier.hidesKeyboard(): Modifier {
    val focus = LocalFocusManager.current
    return pointerInput(focus) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); var moved = false
            while (true) {
                val c = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
                val d = c.position - down.position
                if (!moved && d.getDistance() > viewConfiguration.touchSlop) {
                    moved = true
                    // mantener presionado y arrastrar es mover el cursor del texto: ahí no se cierra
                    if (kotlin.math.abs(d.y) > kotlin.math.abs(d.x) && c.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) focus.clearFocus()
                }
                if (!c.pressed) { if (!moved && !down.isConsumed && !c.isConsumed) focus.clearFocus(); break }
            }
        }
    }
}
/** Teclado con botón para cerrarlo. */
val DoneKey = KeyboardOptions(imeAction = ImeAction.Done)

val PIPS = mapOf('W' to Color(0xFFF4E7B8), 'U' to Color(0xFF7DB7E8), 'B' to Color(0xFFA99AA6), 'R' to Color(0xFFF08C6E), 'G' to Color(0xFF7CC995), 'C' to Color(0xFFB9C3C6))

/** Costo de maná en discos de color con su letra. Las cartas de dos caras muestran la primera. */
@Composable
fun Pips(mc: String, modifier: Modifier = Modifier, label: String = tr("Costo"), size: Int = 18) {
    val l = remember(mc) { Regex("\\{([^}]+)\\}").findAll(mc.split("//")[0]).map { it.groupValues[1].uppercase() }.toList() }
    if (l.isEmpty()) return
    val said = l.joinToString { s -> if (s.length == 1) COLOR_NAMES[s[0]] ?: s else s }
    Row(modifier.clearAndSetSemantics { contentDescription = "$label: $said" }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        l.forEach { s ->
            val cs = s.mapNotNull { PIPS[it] }
            Box(Modifier.size(size.dp).clip(CircleShape).background(if (cs.size > 1) Brush.linearGradient(0f to cs[0], .5f to cs[0], .5f to cs[1], 1f to cs[1]) else SolidColor(cs.firstOrNull() ?: Color(0xFFD5DCDE))), contentAlignment = Alignment.Center) {
                Text(s.replace("/", ""), color = Color(0xFF14232A), fontSize = (if (s.length > 1) size * .42f else size * .62f).sp, lineHeight = size.sp, fontWeight = FontWeight.Black, maxLines = 1)
            }
        }
    }
}
