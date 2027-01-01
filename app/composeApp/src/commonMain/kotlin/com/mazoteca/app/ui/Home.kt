package com.mazoteca.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*
import com.mazoteca.app.scan.library
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(app: AppState, nav: Nav) {
    val x = app.x; var q by rememberSaveable { mutableStateOf("") }
    PlatformBack(enabled = q.isNotEmpty()) { q = "" }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Mazoteca", fontSize = 32.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = { nav.go(Route.AddCard()) }) { Text(tr("+ Cartas")) }
        }
        SearchField(q) { if (q.isEmpty() && it.isNotEmpty()) app.scope.launch { app.library.ready() }; q = it }
        if (q.isNotEmpty()) { SearchResults(app, nav, q); Spacer(Modifier.height(96.dp)); return@Column }
        if (x.decks.isEmpty() && x.own.isEmpty()) {
            Spacer(Modifier.height(30.dp))
            Text(tr("Empieza agregando tus cartas o pegando la lista de un deck."), color = Ink.mut)
            Spacer(Modifier.height(16.dp))
            Primary(tr("Agregar cartas")) { nav.go(Route.AddCard()) }
            Spacer(Modifier.height(10.dp))
            Secondary(tr("Pegar lista o restaurar respaldo de la web")) { nav.go(Route.Import) }
            Spacer(Modifier.height(10.dp))
            Secondary(tr("Agregar un deck")) { nav.go(Route.DeckEdit(null)) }
            return@Column
        }
        val hero = x.decks.firstOrNull { it.built && x.stat(it).free > 0 } ?: x.decks.firstOrNull()
        if (hero != null) {
            val s = x.stat(hero); val cmd = commanderOf(hero); val v = app.deckValue(hero)
            Box(Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(min = 250.dp).clip(RoundedCornerShape(18.dp))
                .background(Brush.radialGradient(listOf(deckColor(hero), deckColor(hero).copy(alpha = .45f), Color(0xFF07120F)), radius = 900f))
                .clickable { nav.go(Route.DeckView(hero.id)) }.padding(20.dp)) {
                if (cmd != null) CardPic(app.imageFor(cmd.n), cmd.n, Modifier.width(118.dp).align(Alignment.TopEnd).offset(x = 22.dp).rotate(7f), deckColor(hero))
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(.66f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (hero.built) tr("DECK ARMADO") else tr("EN TU LISTA"), color = Color.White.copy(.8f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(hero.name, fontSize = 30.sp, fontWeight = FontWeight.Black, lineHeight = 32.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(v?.let { money(it.first).let { m -> tr("Vale {0}", m) } }, tr("{0} de {1} cartas", s.have, s.total)).joinToString(" · "), color = Color.White.copy(.85f))
                    Primary(tr("Abrir deck")) { nav.go(Route.DeckView(hero.id)) }
                }
            }
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(tr("Choques {0}", x.clashes().size)) { nav.go(Route.List("choques")) }
            Pill(tr("Faltantes {0}", x.missing(false).size)) { nav.go(Route.List("faltantes")) }
            Pill(tr("Dobles {0}", x.doubles().size)) { nav.go(Route.List("dobles")) }
        }
        app.collectionValue()?.let { v -> Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(14.dp)).background(Ink.surface).clickable { nav.go(Route.Prices) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Status(tr("Tu colección vale")); Text(money(v), fontSize = 20.sp, fontWeight = FontWeight.Black) }; Text((app.trend() ?: tr("Ver precios")) + " ›", color = Ink.acc, fontSize = 14.sp, fontWeight = FontWeight.Bold) } }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Primary(tr("Arma tu mazo"), Modifier.weight(1f)) { nav.go(Route.Build()) }
            Secondary(tr("Ideas"), Modifier.weight(1f)) { nav.go(Route.Ideas) }
        }
        SectionTitle(tr("Mis decks")) { TextButton(onClick = { nav.tab(Tab.Decks) }) { Text(tr("Ver todo")) } }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(x.decks, key = { it.id }) { d ->
                val cmd = commanderOf(d); val (st, c) = app.deckStatus(d)
                Column(Modifier.width(124.dp).clickable { nav.go(Route.DeckView(d.id)) }) {
                    CardPic(cmd?.let { app.imageFor(it.n) }, cmd?.n ?: d.name, Modifier.fillMaxWidth(), deckColor(d), dim = !d.built)
                    Text(d.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    Status(st, c)
                }
            }
        }
        val recent = app.store.cards.values.reversed().distinctBy { keyOf(it.n) }.take(14)
        if (recent.isNotEmpty()) {
            SectionTitle(tr("Agregadas hace poco")) { TextButton(onClick = { nav.tab(Tab.Coleccion) }) { Text(tr("Colección")) } }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(recent) { i, c ->
                    Column(Modifier.width(98.dp).clickable { nav.go(Route.CardView(keyOf(c.n), list = recent.map { CardRef(keyOf(it.n)) }, start = i)) }) {
                        CardPic(app.image(c), c.n, Modifier.fillMaxWidth())
                        Status(listOf(c.s, c.c).filter { it.isNotEmpty() }.joinToString(" #"))
                    }
                }
            }
        }
        val free = remember(x) { x.freeKeys() }
        if (free.isNotEmpty()) {
            SectionTitle(tr("Libres para jugar · {0}", free.size)) { TextButton(onClick = { nav.go(Route.Ideas) }) { Text(tr("Ideas")) } }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(free.take(20)) { i, k -> CardPic(app.imageFor(x.nameOf(k)), x.nameOf(k), Modifier.width(98.dp).clickable { nav.go(Route.CardView(k, list = free.take(20).map { CardRef(it) }, start = i)) }) }
            }
        }
        val miss = x.missing(false)
        if (miss.isNotEmpty()) {
            val cost = miss.sumOf { (app.oneUsd(it.k) ?: 0.0) * it.lack }
            SectionTitle(tr("Te faltan") + (app.mxn(cost)?.let { " ≈ $it" } ?: "")) { TextButton(onClick = { nav.go(Route.List("faltantes")) }) { Text(tr("Lista")) } }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(miss.take(20)) { i, l ->
                    Column(Modifier.width(98.dp).clickable { nav.go(Route.CardView(l.k, list = miss.take(20).map { CardRef(it.k) }, start = i)) }) {
                        CardPic(app.imageFor(x.nameOf(l.k)), x.nameOf(l.k), Modifier.fillMaxWidth())
                        Status(if (l.lack > 1) tr("Faltan {0}", l.lack) else tr("Falta 1"), Ink.hot)
                        app.mxn(app.oneUsd(l.k))?.let { Status(it) }
                    }
                }
            }
        }
        Spacer(Modifier.height(96.dp))
    }
}
