package com.mazoteca.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*
import kotlin.math.abs

/** Línea de un valor en el tiempo. Al tocar o arrastrar dice el valor de ese día. */
@Composable
fun LineChart(pts: List<Pair<Int, Double>>, what: String, height: Int = 170) {
    var on by remember(pts) { mutableStateOf<Int?>(null) }
    val a = pts.first(); val b = pts.last(); val lo = pts.minOf { it.second }; val hi = pts.maxOf { it.second }; val gap = ((hi - lo) * .12).coerceAtLeast(hi * .02).coerceAtLeast(.5); val min = maxOf(0.0, lo - gap); val max = hi + gap
    val year = civil(a.first).first != civil(b.first).first
    Column {
        val s = pts[on ?: pts.lastIndex]
        Status(if (on == null) tr("Máximo {0} · mínimo {1}", money(hi), money(lo)) else "${dayText(s.first, true)}: ${money(s.second)}", if (on == null) Ink.mut else Ink.ink)
        Canvas(Modifier.fillMaxWidth().height(height.dp).padding(vertical = 8.dp).semantics { contentDescription = tr("{0}: {1} el {2}, {3} el {4}", what, money(a.second), dayText(a.first, true), money(b.second), dayText(b.first, true)) }.pointerInput(pts) {
            awaitEachGesture {
                val d = awaitFirstDown(requireUnconsumed = false); var side = false
                fun at(x: Float) { val t = a.first + (b.first - a.first) * (x / size.width).coerceIn(0f, 1f); on = pts.indices.minByOrNull { abs(pts[it].first - t) } }
                at(d.position.x)
                while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; val m = c.position - d.position
                    if (!side && abs(m.x) > viewConfiguration.touchSlop && abs(m.x) > abs(m.y)) side = true
                    if (side) c.consume(); at(c.position.x); if (!c.pressed) break }
                on = null
            }
        }) {
            fun p(i: Pair<Int, Double>) = Offset(if (b.first == a.first) size.width else size.width * (i.first - a.first) / (b.first - a.first), (size.height * (1 - (i.second - min) / (max - min))).toFloat())
            for (k in 0..2) { val y = size.height * k / 2; drawLine(Ink.line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx()) }
            val path = Path(); pts.forEachIndexed { i, v -> val o = p(v); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
            val fill = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
            drawPath(fill, Brush.verticalGradient(listOf(Ink.acc.copy(.22f), Ink.acc.copy(0f)))); drawPath(path, Ink.acc, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val c = p(s); if (on != null) drawLine(Ink.mut, Offset(c.x, 0f), Offset(c.x, size.height), 1.dp.toPx())
            val r = 5.dp.toPx(); val cx = c.x.coerceIn(r, size.width - r); drawCircle(Ink.bg, r + 2.dp.toPx(), Offset(cx, c.y)); drawCircle(Ink.acc, r, Offset(cx, c.y))
        }
        Row { Status(dayText(a.first, year), modifier = Modifier.weight(1f)); Status(if (b.first == today()) tr("hoy") else dayText(b.first, year)) }
    }
}

private fun pct(a: Double, b: Double): String { val v = kotlin.math.round((b - a) / a * 1000) / 10; return (if (v >= 0) "+" else "−") + abs(v).toString().removeSuffix(".0") + " %" }
/** Cómo cambió la colección en los últimos [days] días, o null si aún no hay con qué comparar. */
fun AppState.trend(days: Int = 7): String? { val l = log.days; val b = l.lastOrNull() ?: return null; val a = l.lastOrNull { it.d <= b.d - days } ?: l.first(); if (a.d == b.d || a.shown <= 0) return null; return pct(a.shown, b.shown) + if (b.d - a.d == 7) tr(" en 7 días") else tr(" desde el {0}", dayText(a.d)) }

private class Move(val c: Card, val from: Double, val to: Double) { val dif get() = to - from }

@Composable
fun PricesScreen(app: AppState, nav: Nav) {
    var range by rememberSaveable { mutableStateOf(30) }; val fx = app.fx ?: 0.0; val now = today(); val log = app.log
    val all = remember(log, range) { log.days.filter { it.d >= now - range } }
    val moves = remember(log, range, app.store) { app.store.cards.values.distinctBy { app.logKey(it) }.mapNotNull { c -> val k = app.logKey(c); val a = log.at(k, now - range) ?: return@mapNotNull null; val b = log.at(k, now) ?: return@mapNotNull null; Move(c, a, b) }.filter { abs(it.dif) >= .27 && abs(it.dif) >= it.from * .05 } }
    val up = moves.filter { it.dif > 0 }.sortedByDescending { it.dif }.take(15); val down = moves.filter { it.dif < 0 }.sortedBy { it.dif }.take(15)
    Column(Modifier.fillMaxSize()) {
        Bar(tr("Precios en el tiempo"), nav.back)
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 40.dp)) {
            item {
                Status(tr("Tu colección vale")); Text(app.collectionValue()?.let { money(it) } ?: "—", fontSize = 32.sp, fontWeight = FontWeight.Black)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(7 to tr("7 días"), 30 to tr("1 mes"), 90 to tr("3 meses"), 365 to tr("1 año"), 100_000 to tr("Todo")).forEach { (d, t) -> Pill(t, range == d) { range = d } } }
                if (all.size >= 2) { Text(pct(all.first().shown, all.last().shown) + if (all.last().q != all.first().q) tr(", contando {0} {1}", plural(abs(all.last().q - all.first().q), tr("carta"), tr("cartas")), if (all.last().q > all.first().q) tr("más") else tr("menos")) else "", fontWeight = FontWeight.Bold)
                    LineChart(all.map { it.d to it.shown }, tr("Valor de tu colección")) }
                else Text(if (log.days.isEmpty()) tr("Cuando tengas cartas con precio, aquí se verá cuánto vale tu colección cada día.") else tr("El registro empezó el {0}. La gráfica aparece a partir del segundo día que abras la app.", dayText(log.days.first().d)), color = Ink.mut)
            }
            fun section(t: String, l: List<Move>) {
                if (l.isNotEmpty()) item { SectionTitle(t) }
                items(l) { m -> Row(Modifier.fillMaxWidth().clickable { nav.go(Route.CardView(keyOf(m.c.n), groupKey(m.c))) }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    CardPic(app.image(m.c), m.c.n, Modifier.width(44.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(m.c.n, fontWeight = FontWeight.SemiBold); Status(listOf(m.c.s, m.c.c, FINISH[m.c.f].takeIf { m.c.f.isNotEmpty() }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" ")) }
                    Column(horizontalAlignment = Alignment.End) { Text(money(m.to * fx), fontWeight = FontWeight.Bold); Text((if (m.dif > 0) "▲ " else "▼ ") + money(abs(m.dif) * fx), color = if (m.dif > 0) Ink.ok else Ink.hot, fontSize = 13.sp) } }
                    HorizontalDivider(color = Ink.line) }
            }
            section(tr("Las que más subieron"), up); section(tr("Las que más bajaron"), down)
            item { if (log.days.size >= 2 && moves.isEmpty()) Text(tr("Ninguna carta cambió mucho en este periodo."), Modifier.padding(top = 18.dp), color = Ink.mut)
                Status(tr("Se guarda un precio al día, los días que abres la app, solo en este teléfono. Son precios de TCGplayer vía Scryfall convertidos a pesos; sirven para ver tendencias, no como oferta de compra.").let { if (Money.usd) it.replace(" convertidos a pesos", "") else it }, modifier = Modifier.padding(top = 18.dp)) }
        }
    }
}

/** Gráfica de una carta que tienes, cuando ya hay al menos dos precios distintos. */
@Composable
fun CardPrices(app: AppState, c: Card) {
    val fx = app.fx ?: return; val l = remember(app.log, c) { app.log.points(app.logKey(c), today()) }; if (l.size < 2 || l.first().first == l.last().first) return
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(14.dp), Ink.surface) { Column(Modifier.padding(14.dp)) { Text(tr("Precio en el tiempo"), fontWeight = FontWeight.Bold); LineChart(l.map { it.first to it.second * fx }, tr("Precio de {0}", c.n), 130) } }
}
