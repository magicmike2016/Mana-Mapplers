package com.mazoteca.app.scan

import androidx.compose.runtime.*
import com.mazoteca.app.data.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** Una carta escaneada que todavía no se guarda. */
@Serializable
data class ScanItem(val n: String, val s: String, val sn: String, val c: String, val f: String = "", val q: Int = 1, val lang: String = "en", val cond: String = "NM",
                    val img: String? = null, val usd: String? = null, val foil: String? = null, val etched: String? = null, val fins: List<String> = listOf("nonfoil")) {
    val price get() = (when (f) { "foil" -> foil; "etched" -> etched; else -> usd })?.toDoubleOrNull()
    fun same(o: ScanItem) = n == o.n && s == o.s && c == o.c && f == o.f && lang == o.lang && cond == o.cond
}

fun itemOf(c: SfCard, finish: String, lang: String, q: Int = 1, cond: String = "NM"): ScanItem {
    val fins = c.finishes.ifEmpty { listOf("nonfoil") }; val f = if (finish in fins) finish else fins[0]
    return ScanItem(c.name, c.set.uppercase(), c.set_name, c.collector_number, if (f == "nonfoil") "" else f, q, lang, cond, c.img("small"), c.prices.usd, c.prices.usd_foil, c.prices.usd_etched, fins)
}

/** A dónde van las cartas escaneadas. Sin deck: a la colección. [also]: además del deck, a la colección. */
@Serializable
data class ScanDest(val deck: String? = null, val sec: String = "", val also: Boolean = true)

/** Se guarda en el teléfono: si sales del escáner, la lista sigue ahí. */
class Tray {
    var items by mutableStateOf(Files.read("escaneadas.json")?.let { runCatching { json.decodeFromString(ListSerializer(ScanItem.serializer()), it) }.getOrNull() } ?: emptyList()); private set
    val count get() = items.sumOf { it.q }
    fun set(l: List<ScanItem>) { items = l; Files.write("escaneadas.json", json.encodeToString(ListSerializer(ScanItem.serializer()), l)) }
    /** Las nuevas van arriba; una igual solo suma copias. */
    fun add(i: ScanItem) { val o = items.firstOrNull { it.same(i) }; set(listOf(if (o != null) o.copy(q = o.q + i.q) else i) + items.filter { it !== o }) }
    /** Pone los precios que van llegando. */
    fun fill(f: (ScanItem) -> Price?) { val l = items.map { i -> val p = f(i); if (p == null || (p.u == null && p.f == null && p.e == null)) i else i.copy(usd = p.u?.toString(), foil = p.f?.toString(), etched = p.e?.toString()) }; if (l != items) set(l) }
    fun change(at: Int, i: ScanItem?) {
        val l = items.toMutableList(); if (at !in l.indices) return
        l.removeAt(at)
        if (i != null) { val o = l.indexOfFirst { it.same(i) }; if (o >= 0) l[o] = l[o].copy(q = l[o].q + i.q) else l.add(at, i) }
        set(l)
    }
}

fun Store.saveScans(l: List<ScanItem>, d: ScanDest): Store {
    val x = Index(this); val names = l.associateWith { x.name[keyOf(it.n)] ?: it.n }; var s = this
    if (d.deck == null || d.also) s = s.addCards(l.map { i -> Card(names[i]!!, i.s, i.sn, i.c, i.f, i.q, i.lang, i.cond) })
    return if (d.deck == null) s else s.addAll(d.deck, l.map { DeckCard(names[it]!!, it.q, d.sec) })
}
