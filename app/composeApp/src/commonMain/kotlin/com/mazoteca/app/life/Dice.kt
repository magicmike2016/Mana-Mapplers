package com.mazoteca.app.life

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.mazoteca.app.ui.*
import kotlinx.coroutines.*
import kotlin.math.*
import kotlin.random.Random

/** Dado de 20 caras dibujado, con el número al frente. */
@Composable
fun D20Shape(n: String, size: Dp, modifier: Modifier = Modifier, turn: Float = 0f, zoom: Float = 1f, tint: Color = Ink.acc) {
    Box(modifier.size(size).graphicsLayer { rotationZ = turn; scaleX = zoom; scaleY = zoom }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center; val r = this.size.minDimension / 2 * .97f; val ri = r * .6f
            fun p(rad: Float, deg: Double) = Offset(c.x + rad * cos(deg * PI / 180).toFloat(), c.y + rad * sin(deg * PI / 180).toFloat())
            val o = List(6) { p(r, -90.0 + it * 60) }; val t = List(3) { p(ri, -90.0 + it * 120) }
            fun face(col: Color, v: List<Offset>) = drawPath(Path().apply { moveTo(v[0].x, v[0].y); v.drop(1).forEach { lineTo(it.x, it.y) }; close() }, col)
            face(tint.copy(alpha = 1f), o)
            for (i in 0 until 3) {
                face(Color.Black.copy(.10f + .12f * i), listOf(o[i * 2], o[(i * 2 + 1) % 6], t[i])); face(Color.Black.copy(.16f + .12f * i), listOf(o[(i * 2 + 1) % 6], o[(i * 2 + 2) % 6], t[(i + 1) % 3]))
                face(Color.Black.copy(.22f + .1f * i), listOf(o[(i * 2 + 1) % 6], t[i], t[(i + 1) % 3]))
            }
            face(tint, t)
            val w = Stroke(this.size.minDimension * .012f, join = StrokeJoin.Round); val edge = Color(0xFF062A23).copy(.55f)
            for (i in 0 until 3) { drawLine(edge, o[i * 2], t[i], w.width); drawLine(edge, o[(i * 2 + 1) % 6], t[i], w.width); drawLine(edge, o[(i * 2 + 1) % 6], t[(i + 1) % 3], w.width); drawLine(edge, t[i], t[(i + 1) % 3], w.width) }
        }
        Text(n, color = Ink.onAcc, fontWeight = FontWeight.Black, fontSize = (size.value * .25f).sp, lineHeight = (size.value * .27f).sp, modifier = Modifier.padding(top = size * .04f))
    }
}

val CRIT_LINES = listOf("¡CRÍTICO! La mesa tiembla.", "20 natural. Hoy sí compras lotería.", "¡Veinte! Que alguien lo grabe.")
val FAIL_LINES = listOf("1 natural. El dado te odia.", "Pifia. Finge que se cayó de la mesa.", "Uno. Al menos no fue tu carro.")

/** Dado de 20, dado de 6, moneda y quién empieza, sobre la partida. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiceSheet(players: List<String>, rollNow: Boolean, onClose: () -> Unit) {
    var face by remember { mutableStateOf("20") }
    var note by remember { mutableStateOf<String?>(null) }
    var kind by remember { mutableStateOf("d20") }
    var table by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var job by remember { mutableStateOf<Job?>(null) }
    val turn = remember { Animatable(0f) }; val zoom = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    fun roll(k: String, pick: () -> String, end: (String) -> Unit = {}) {
        if (job?.isActive == true) return
        kind = k; note = null; table = emptyList()
        job = scope.launch {
            launch { turn.snapTo(0f); turn.animateTo(720f, tween(1000, easing = FastOutSlowInEasing)) }
            launch { zoom.animateTo(.7f, tween(150)); zoom.animateTo(1.12f, tween(700)); zoom.animateTo(1f, spring(dampingRatio = .4f)) }
            repeat(11) { face = pick(); delay(40L + it * 9) }
            face = pick(); end(face)
        }
    }
    fun d20() = roll("d20", { "${Random.nextInt(1, 21)}" }) { note = when (it) { "20" -> CRIT_LINES.random(); "1" -> FAIL_LINES.random(); else -> null } }
    fun first() {
        // Todos tiran un D20; si empatan arriba, los empatados tiran otra vez
        roll("d20", { "${Random.nextInt(1, 21)}" }) {
            val rolls = players.indices.associateWith { Random.nextInt(1, 21) }
            var top = rolls.filterValues { it == rolls.values.max() }.keys.toList(); val tie = top.size > 1
            while (top.size > 1) { val again = top.associateWith { Random.nextInt(1, 21) }; top = again.filterValues { it == again.values.max() }.keys.toList() }
            face = "${rolls[top[0]]}"; table = players.mapIndexed { i, p -> p to rolls[i]!! }.sortedByDescending { it.second }
            note = "Empieza ${players[top[0]]}" + if (tie) " (ganó el desempate)" else ""
        }
    }
    LaunchedEffect(Unit) { if (rollNow) d20() }
    ModalSheet(onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.surface).padding(vertical = 18.dp, horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (kind == "d20") D20Shape(face, 190.dp, Modifier.clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClickLabel = "Tirar D20") { d20() }, turn.value, zoom.value, when { job?.isActive == true -> Ink.acc; face == "20" && note != null -> Color(0xFFFFD166); face == "1" && note != null -> Ink.hot; else -> Ink.acc })
            else Box(Modifier.size(190.dp).graphicsLayer { if (kind == "coin") rotationY = turn.value else rotationZ = turn.value; scaleX = zoom.value; scaleY = zoom.value }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(if (kind == "coin") 170.dp else 140.dp).clip(RoundedCornerShape(if (kind == "coin") 85.dp else 26.dp)).background(if (kind == "coin") Color(0xFFFFD166) else Ink.acc), contentAlignment = Alignment.Center) { Text(face, color = Ink.onAcc, fontWeight = FontWeight.Black, fontSize = if (kind == "coin") 34.sp else 72.sp) }
            }
            Text(note ?: "Toca el dado para tirar", color = if (note != null) Ink.ink else Ink.mut, fontWeight = if (note != null) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center)
            if (table.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { table.forEach { (p, n) -> Status("$p: $n") } }
        }
        Primary("Tirar D20", Modifier.fillMaxWidth()) { d20() }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Secondary("D6", Modifier.weight(1f)) { roll("d6", { "${Random.nextInt(1, 7)}" }) }
            Secondary("Moneda", Modifier.weight(1f)) { roll("coin", { if (Random.nextBoolean()) "Cara" else "Cruz" }) }
        }
        if (players.size > 1) Secondary("¿Quién empieza? Todos tiran D20", Modifier.fillMaxWidth()) { first() }
    }
}
