package com.mazoteca.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.*
import com.mazoteca.app.data.*
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.launch


/** La ficha: la carta al centro, sus vecinas a los lados, y abajo precio y texto. Se pasa de carta deslizando el dedo. */
@Composable
fun CardScreen(app: AppState, nav: Nav, r: Route.CardView) {
    val refs = remember(r) { r.list.ifEmpty { listOf(CardRef(r.key, r.group)) } }
    val pager = rememberPagerState(r.at.coerceIn(0, refs.lastIndex)) { refs.size }
    val scope = rememberCoroutineScope()
    val big = remember(r) { mutableStateMapOf<Int, String>() }
    val scroll = rememberScrollState()
    var tr by remember { mutableStateOf(false) }
    LaunchedEffect(pager.settledPage) { r.at = pager.settledPage }
    val at = pager.settledPage
    fun go(d: Int) { val t = at + d; if (t in refs.indices) scope.launch { pager.animateScrollToPage(t) } }

    Column(Modifier.fillMaxSize()) {
        Bar(app.nameOf(refs[at].key), nav.back) { if (refs.size > 1) Text(tr("{0} de {1}", at + 1, refs.size), color = Ink.mut, fontSize = 14.sp, modifier = Modifier.padding(end = 16.dp)) }
        Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val w = minOf(300.dp, maxWidth * .7f)
                HorizontalPager(pager, Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = (maxWidth - w) / 2), beyondViewportPageCount = 1, pageSpacing = 2.dp) { p ->
                    val ref = refs[p]; val name = app.nameOf(ref.key)
                    val c = app.x.prints[ref.key].orEmpty().let { ps -> ps.firstOrNull { groupKey(it.second) == ref.group } ?: ps.firstOrNull() }?.second
                    CardPic(big[p] ?: ref.img?.takeIf { c == null } ?: ((c?.let { app.image(it) } ?: app.imageFor(name))?.replace("/small/", "/normal/")), name, Modifier.fillMaxWidth().padding(vertical = 6.dp).graphicsLayer {
                        val off = kotlin.math.abs((pager.currentPage - p) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                        val z = 1f - .12f * off; scaleX = z; scaleY = z; alpha = 1f - .5f * off
                    })
                }
            }
            // También se puede deslizar sobre el precio y el texto
            Box(Modifier.pointerInput(refs, at) {
                var sum = 0f
                detectHorizontalDragGestures(onDragStart = { sum = 0f }, onDragEnd = { if (sum < -60.dp.toPx()) go(1) else if (sum > 60.dp.toPx()) go(-1) }) { ch, d -> ch.consume(); sum += d }
            }) { key(refs[at], at) { CardBody(app, nav, refs[at], tr, { tr = it }) { big[at] = it } } }
        }
    }
}

@Composable
private fun CardBody(app: AppState, nav: Nav, r: CardRef, tr: Boolean, onTr: (Boolean) -> Unit, onImage: (String) -> Unit) {
    val x = app.x; val k = r.key; val name = app.nameOf(k)
    val all = x.prints[k].orEmpty()
    val sel = r.group?.takeIf { g -> all.any { groupKey(it.second) == g } }
    val ps = if (sel != null) all.sortedBy { if (groupKey(it.second) == sel) 0 else 1 } else all
    val first = ps.firstOrNull()?.second
    var info by remember(k, sel) { mutableStateOf<SfCard?>(null) }
    var err by remember(k, sel) { mutableStateOf<String?>(null) }
    var trText by remember(k) { mutableStateOf<String?>(null) }
    var trErr by remember(k) { mutableStateOf<String?>(null) }
    val lang = deviceLang(); val own0 = x.own[k] ?: 0
    LaunchedEffect(k, sel) {
        kotlinx.coroutines.delay(200) // si pasas rápido, no consulta cada carta
        try {
            info = (if (first != null && first.s.isNotEmpty() && first.c.isNotEmpty() && sel != null) runCatching { app.sf.print(first.s, first.c) }.getOrNull() else if (own0 == 0 && r.pr != null) r.pr!!.split('/').let { p -> runCatching { app.sf.print(p[0], p[1]) }.getOrNull() } else null) ?: app.sf.named(name)
            info?.img()?.let(onImage)
            if (info == null) err = tr("No encontré esta carta en Scryfall.")
        } catch (e: Exception) { err = e.message }
    }
    LaunchedEffect(tr, info) {
        val i = info ?: return@LaunchedEffect
        if (!tr || trText != null || trErr != null) return@LaunchedEffect
        try { trText = app.sf.search("!\"${i.name}\" lang:$lang", "&unique=prints")?.data?.map { it.printedText() }?.firstOrNull { it.isNotBlank() }
            if (trText == null) trErr = tr("No existe una impresión oficial en {0}.", langName(lang).lowercase()) } catch (e: Exception) { trErr = e.message }
    }
    val own = x.own[k] ?: 0; val free = x.free(k); val eds = all.map { groupKey(it.second) }.toSet().size
    val uri = LocalUriHandler.current
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(when {
                sel != null && first != null -> "${first.sn.ifEmpty { first.s.ifEmpty { tr("Edición sin registrar") } }}${if (first.c.isNotEmpty()) " #" + first.c else ""}${if (first.f.isNotEmpty()) " · " + FINISH[first.f] else ""}"
                first != null -> first.sn.ifEmpty { first.s.ifEmpty { tr("Edición sin registrar") } } + if (eds > 1) tr(" y {0} más", eds - 1) else ""
                else -> tr("No la tienes")
            }, color = Ink.mut)
            val pu = info?.prices?.usd?.toDoubleOrNull() ?: first?.let { app.usd(it.copy(f = "")) }
            val pf = info?.prices?.usd_foil?.toDoubleOrNull()
            if (app.fx != null && (pu != null || pf != null)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Normal" to pu, "Foil" to pf).forEach { (l, v) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Ink.surface).padding(12.dp)) { Status(l); Text(app.mxn(v) ?: "—", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                }
            }
            first?.let { CardPrices(app, it) }
            if (lang != "en" && info != null) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ink.surface).padding(4.dp)) {
                    listOf(false to "Original", true to tr("Traducir al {0}", langName(lang).lowercase())).forEach { (v, l) ->
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(if (tr == v) Ink.ink else Ink.surface).clickable { onTr(v) }.padding(10.dp), contentAlignment = Alignment.Center) {
                            Text(l, color = if (tr == v) Ink.bg else Ink.ink, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.surface).padding(14.dp)) {
                Column {
                    when {
                        err != null -> Text(err!!, color = Ink.hot)
                        info == null -> Status(tr("Cargando texto de la carta…"))
                        tr && trText != null -> { Status(tr("Texto impreso en {0} (traducción oficial)", langName(lang).lowercase())); Text(trText!!, fontSize = 16.sp) }
                        tr && trErr != null -> { Status(trErr!! + tr(" Te muestro el original."), Ink.hot); Text(info!!.text(), fontSize = 16.sp)
                            TextButton(onClick = { uri.openUri("https://translate.google.com/?sl=en&tl=${lang.take(2)}&text=" + info!!.text().encodeURLParameter()) }) { Text(tr("Traducir con Google Traductor")) } }
                        tr -> Status(tr("Buscando la traducción…"))
                        else -> { Status(tr("Texto original en inglés")); Text(info!!.text(), fontSize = 16.sp) }
                    }
                }
            }
            if (own > 0) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.surface).padding(14.dp)) {
                Text(tr("Tienes {0}", own), fontWeight = FontWeight.Bold)
                val us = x.used[k].orEmpty()
                Status((if (free > 0) "${free} ${if (free == 1) tr("libre") else tr("libres")}" else tr("Todas en uso")) )
                ps.forEach { (id, c) ->
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Ink.line)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { nav.go(Route.AddCard(c.n, id)) }) {
                            Text(c.sn.ifEmpty { c.s.ifEmpty { tr("Sin edición") } } + if (c.c.isNotEmpty()) " #${c.c}" else "", fontWeight = FontWeight.SemiBold)
                            Status(listOf(FINISH[c.f] ?: "Normal", langName(c.lang ?: "en"), c.cond ?: "NM").joinToString(" · "))
                            Text(if (c.s.isNotEmpty()) tr("Cambiar edición ›") else tr("Elegir edición ›"), color = Ink.acc, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { app.change(null) { it.setQty(id, c.q - 1) } }) { Icon(Icons.Default.Remove, tr("Una copia menos")) }
                        Text("${c.q}", fontWeight = FontWeight.Bold)
                        IconButton(onClick = { app.change(null) { it.setQty(id, c.q + 1) } }) { Icon(Icons.Default.Add, tr("Una copia más")) }
                    }
                }
            }
            // aquí sí van todos los decks: los que la tienen metida y los que solo la piden
            val inn = x.used[k].orEmpty(); val want = x.decks.filter { d -> inn.none { it.deck.id == d.id } && d.cards.any { keyOf(it.n) == k } }
            if (k !in BASIC && inn.size + want.size > 0) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.surface).padding(14.dp)) {
                Text(tr("Está en {0}", plural(inn.size + want.size, tr("deck"), tr("decks"))), fontWeight = FontWeight.Bold)
                (inn.map { it.deck to if (it.q > 1) tr("Usa {0} copias tuyas", it.q) else tr("Usa tu copia") } + want.map { d -> d to if (d.built) tr("La pide, pero le falta") else tr("En su lista, sin armar") }).forEach { (d, t) ->
                    Row(Modifier.fillMaxWidth().clickable { nav.go(Route.DeckView(d.id)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(deckColor(d))); Column(Modifier.padding(start = 10.dp)) { Text(d.name, fontWeight = FontWeight.SemiBold); Status(t) } }
                }
            }
            Primary(tr("Agregar copia"), Modifier.fillMaxWidth()) { nav.go(Route.AddCard(name)) }
            if (own > 0) {
                if (sel != null && eds > 1) Secondary(tr("Eliminar esta edición"), Modifier.fillMaxWidth(), Ink.hot) {
                    val ids = all.filter { groupKey(it.second) == sel }.map { it.first }
                    app.change(tr("{0} ({1}): eliminada.", name, first?.s ?: "")) { it.removeCards(ids) }; nav.back()
                } else Secondary(if (eds > 1) tr("Eliminar las {0} copias", own) else tr("Eliminar"), Modifier.fillMaxWidth(), Ink.hot) {
                    app.change(tr("{0}: eliminada de tu colección.", name)) { it.removeCards(all.map { a -> a.first }) }; nav.back()
                }
            }
            Secondary(tr("Comandantes que la usan"), Modifier.fillMaxWidth()) { nav.go(Route.TopFor(name)) }
            if (own > 0 && err != null && err == tr("No encontré esta carta en Scryfall.")) Secondary(tr("Corregir nombre"), Modifier.fillMaxWidth()) { nav.go(Route.Rename(k)) }
            Secondary(tr("Buscar en tiendas de México"), Modifier.fillMaxWidth()) { uri.openUri("https://www.google.com/search?q=" + "comprar $name magic the gathering México".encodeURLParameter()) }
            Status(tr("Imagen y texto: Scryfall. Precios de TCGplayer vía Scryfall, convertidos a pesos.").let { if (Money.usd) it.replace(", convertidos a pesos", "") else it })
            Spacer(Modifier.height(24.dp))
    }
}

