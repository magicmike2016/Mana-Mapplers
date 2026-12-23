package com.mazoteca.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*

/** Una tarjeta por edición: misma edición, número y acabado se juntan. */
data class Group(val k: String, val gk: String, val card: Card, val q: Int)
fun groupKey(c: Card) = listOf(c.s.uppercase(), c.c, c.f).joinToString("|")

@Composable
fun CollectionScreen(app: AppState, nav: Nav) {
    val x = app.x
    var q by remember { mutableStateOf("") }
    var flt by remember { mutableStateOf("all") }
    val groups = remember(app.store, q, flt) {
        val t = keyOf(q)
        x.prints.keys.filter { k -> (flt == "all" || (flt == "free" && x.free(k) > 0) || (flt == "used" && x.inUse(k) > 0) || (flt == "foil" && x.prints[k]!!.any { it.second.f.isNotEmpty() })) }
            .sortedBy { it }.flatMap { k ->
                val byName = t.isEmpty() || k.contains(t)
                x.prints[k]!!.map { it.second }.filter { byName || keyOf(it.sn).contains(t) || it.s.lowercase() == t }
                    .groupBy { groupKey(it) }.map { (gk, cs) -> Group(k, gk, cs.first(), cs.sumOf { it.q }) }
                    .sortedBy { it.card.sn.ifEmpty { "~" } }
            }
    }
    val total = app.store.cards.values.sumOf { it.q }; val used = x.used.keys.sumOf { x.inUse(it) }
    LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                app.collectionValue()?.let {
                    Text("TU COLECCIÓN VALE", color = Ink.mut, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(money(it), color = Ink.acc, fontSize = 36.sp, fontWeight = FontWeight.Black)
                }
                Text(plural(total, "carta", "cartas") + " en tu colección", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Status("$used en uso en decks armados, ${total - used} libres.")
                app.priceMsg?.let { Status(it, Ink.hot) }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Primary("+ Cartas") { nav.go(Route.AddCard()) }
                    Secondary("Pegar lista") { nav.go(Route.Import) }
                }
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(top = 12.dp), placeholder = { Text("Buscar carta o edición") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
                LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Pill("Todas", flt == "all") { flt = "all" } }
                    item { Pill("Libres", flt == "free") { flt = "free" } }
                    item { Pill("En uso", flt == "used") { flt = "used" } }
                    item { Pill("Foil", flt == "foil") { flt = "foil" } }
                }
                if (groups.isEmpty()) Text(if (x.own.isEmpty()) "Todavía no hay cartas." else "Ninguna carta coincide.", color = Ink.mut, modifier = Modifier.padding(top = 16.dp))
            }
        }
        itemsIndexed(groups, key = { _, g -> g.k + "§" + g.gk }) { i, g ->
            val f = x.free(g.k); val own = x.own[g.k] ?: 0
            Column(Modifier.clickable { nav.go(Route.CardView(g.k, g.gk, list = groups.map { CardRef(it.k, it.gk) }, start = i)) }) {
                CardPic(app.image(g.card), g.card.n, Modifier.fillMaxWidth(), dim = f <= 0)
                Text(buildString { if (g.q > 1) append("×${g.q} · "); append(if (g.card.s.isNotEmpty()) g.card.s + (if (g.card.c.isNotEmpty()) " #" + g.card.c else "") else "Sin edición"); if (g.card.f.isNotEmpty()) append(" · Foil") },
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
                Status(if (f > 0) (if (f == own) "Libre" else "$f de $own libres") else "En uso", if (f > 0) Ink.ok else Ink.mut)
                app.mxn(app.usd(g.card))?.let { Status(it) }
            }
        }
    }
}
