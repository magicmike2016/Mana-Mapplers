package com.mazoteca.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.data.*

enum class Sort(private val es: String) { Name("Nombre"), High("Más caras primero"), Low("Más baratas primero"), Cost("Costo de maná"); val label get() = tr(es) }
/** Exact: justo esos colores. Has: los incluye. Fit: cabe en un mazo de esos colores. */
enum class ColorMode(private val es: String, private val tip: String) { Exact("Exactos", "Solo cartas de justo esos colores."), Has("Los incluye", "Cartas que tengan esos colores, aunque tengan otros."), Fit("Caben en ese mazo", "Cartas que puedes usar en un mazo de esos colores, también las incoloras."); val label get() = tr(es); val about get() = tr(tip) }

private val GUILDS = mapOf("WU" to "Azorius", "UB" to "Dimir", "BR" to "Rakdos", "RG" to "Gruul", "WG" to "Selesnya", "WB" to "Orzhov", "UR" to "Izzet", "BG" to "Golgari", "WR" to "Boros", "UG" to "Simic", "WUB" to "Esper", "UBR" to "Grixis", "BRG" to "Jund", "WRG" to "Naya", "WUG" to "Bant", "WBG" to "Abzan", "WUR" to "Jeskai", "UBG" to "Sultai", "WBR" to "Mardu", "URG" to "Temur")
fun colorsName(c: String) = GUILDS[c] ?: c.map { COLOR_NAMES[it] ?: "" }.joinToString(tr(" y "))

data class Filter(val types: Set<String> = emptySet(), val kinds: Set<String> = emptySet(), val colors: String = "", val mode: ColorMode = ColorMode.Exact, val sort: Sort = Sort.Name) {
    val count get() = types.size + kinds.size + if (colors.isNotEmpty()) 1 else 0
    val needsInfo get() = count > 0 || sort == Sort.Cost
    fun ok(i: Info?, k: String): Boolean {
        if (count == 0) return true; if (i == null || i.miss) return false; val line = i.tl.ifEmpty { i.ty }
        if (types.isNotEmpty() && types.none { it in line }) return false
        if (kinds.isNotEmpty() && kinds.none { it in i.kinds }) return false
        if (colors.isEmpty()) return true; if (colors == "C") return i.co.isEmpty()
        return when (mode) { ColorMode.Exact -> i.co.length == colors.length && colors.all { it in i.co }; ColorMode.Has -> colors.all { it in i.co }; ColorMode.Fit -> i.ci.all { it in colors } }
    }
    fun text() = (types.map { t -> TYPES.first { it.first == t }.second } + kinds.map { kindName(it) } + listOfNotNull(colors.takeIf { it.isNotEmpty() }?.let { c -> colorsName(c).replaceFirstChar { it.uppercase() } })).joinToString(" · ")
    /** Se conserva al ir a una carta y regresar. */
    companion object { var last = Filter() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterSheet(app: AppState, f: Filter, load: String?, found: Int, on: (Filter) -> Unit, close: () -> Unit) = ModalSheet(close) {
    val x = app.x; val info = app.oracle.info; var q by remember { mutableStateOf("") }
    // los subtipos que de verdad tienes, del más repetido al menos
    val kinds = remember(x, info) { val n = HashMap<String, Int>(); for (k in x.own.keys) if (k !in BASIC) info[k]?.takeIf { !it.miss }?.kinds?.forEach { n[it] = (n[it] ?: 0) + 1 }; n.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key to it.value } }
    Row { Text(tr("Filtros"), Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Black); if (f.count > 0) TextButton(onClick = { on(Filter(sort = f.sort)) }) { Text(tr("Quitar filtros")) } }
    load?.let { Status(it) }
    Text(tr("Color"), fontWeight = FontWeight.Bold); ColorPicker(f.colors, { on(f.copy(colors = it.let { c -> if (c.length > 1) c.replace("C", "") else c })) }, none = true)
    if (f.colors.isNotEmpty() && f.colors != "C") { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ColorMode.entries.forEach { m -> Pill(m.label, f.mode == m) { on(f.copy(mode = m)) } } }; Status(colorsName(f.colors).replaceFirstChar { it.uppercase() } + ". " + f.mode.about) }
    Text(tr("Tipo de carta"), fontWeight = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TYPES.forEach { (t, l) -> Pill(l, t in f.types) { on(f.copy(types = if (t in f.types) f.types - t else f.types + t)) } } }
    Text(tr("Subtipo"), fontWeight = FontWeight.Bold)
    OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text(tr("Zombie, dinosaurio, equipo…")) }, singleLine = true, keyboardOptions = DoneKey)
    val show = f.kinds.map { k -> k to (kinds.firstOrNull { it.first == k }?.second ?: 0) } + kinds.filter { it.first !in f.kinds && kindMatches(it.first, q) }.take(if (q.isBlank()) 14 else 30)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { show.forEach { (k, n) -> Pill("${kindName(k)} $n", k in f.kinds) { on(f.copy(kinds = if (k in f.kinds) f.kinds - k else f.kinds + k)) } } }
    if (show.isEmpty() && load == null) Status(tr("No tienes cartas de ese subtipo."))
    Text(tr("Ordenar por"), fontWeight = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Sort.entries.forEach { s -> Pill(s.label, f.sort == s) { on(f.copy(sort = s)) } } }
    Primary(if (found == 1) tr("Ver 1 carta") else tr("Ver {0} cartas", found), Modifier.fillMaxWidth(), onClick = close)
}
