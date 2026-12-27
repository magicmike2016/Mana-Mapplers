package com.mazoteca.app.scan

import com.mazoteca.app.data.*
import kotlinx.coroutines.*
import kotlin.concurrent.Volatile

/** De dónde salen las ediciones de una carta. */
interface Lookup {
    suspend fun prints(name: String, onPage: (List<SfCard>) -> Unit)
    /** Carta en otro idioma, buscada por el nombre impreso. */
    suspend fun other(r: Reading): Hit?
    /** La carta con ese código y número. */
    suspend fun print(set: String, num: String): SfCard?
}

class SfLookup(private val sf: Scryfall) : Lookup {
    private val seen = LinkedHashMap<String, List<SfCard>>()
    private val byNum = LinkedHashMap<String, SfCard?>()
    override suspend fun prints(name: String, onPage: (List<SfCard>) -> Unit) {
        seen[name]?.let { onPage(it); return }
        val l = ArrayList<SfCard>(); sf.prints(name, true) { l += it; onPage(it) }
        if (seen.size > 150) seen.remove(seen.keys.first()); seen[name] = l
    }
    override suspend fun other(r: Reading) = findCard(sf, r)
    override suspend fun print(set: String, num: String): SfCard? { val k = "$set/$num"; if (k !in byNum) { if (byNum.size > 200) byNum.clear(); byNum[k] = sf.print(set, num) }; return byNum[k] }
}

/** Lo que falta por decidir de una carta reconocida. */
data class Doubt(val name: String, val prints: List<SfCard>, val lang: String, val foil: Boolean)

/** Lo que usa la cámara. Todo esto corre en su hilo, no en el de la pantalla. */
interface Eye {
    /** Busca el contorno. Dice si la carta está quieta como para leerla. */
    fun look(g: Gray): Boolean
    /** Dónde está la carta, si se distingue. */
    val quad: Quad?
    fun zones(framed: Boolean): List<Zone>
    fun read(lines: List<OcrLine>, framed: Boolean): Reading
}

/** Sigue el contorno de la carta de un cuadro a otro para que no brinque. */
class Tracker(private val now: () -> Long) {
    private val finder = CardFinder()
    @Volatile var quad: Quad? = null; private set
    /** Sube cada vez que la carta sale de cuadro o cambia de golpe. */
    @Volatile var jumps = 0; private set
    private var at = 0L
    fun look(g: Gray): Boolean {
        val q = finder.find(g); val old = quad; val t = now()
        if (q == null) { if (old != null && t - at > 280) { quad = null; jumps++ }; return old == null }
        at = t; if (old == null) { quad = q; jumps++; return true }
        val d = old.far(q); quad = if (d < .1f) old.mix(q, .65f) else { if (d > .25f) jumps++; q }
        return d < .045f
    }
}

/**
 * Lleva el escaneo. El nombre se reconoce en el teléfono al primer cuadro claro y de una vez se avisa; la edición se busca aparte,
 * así que se puede pasar a la siguiente carta sin esperar. Si la edición no queda clara, se pregunta.
 */
class ScanFlow(private val scope: CoroutineScope, private val look: Lookup, private val now: () -> Long,
               private val onSeen: (String) -> Unit, private val onHit: (Hit, List<SfCard>) -> Unit, private val onDoubt: (Doubt) -> Unit, private val onMsg: (String?) -> Unit) {
    /** Una carta que se está resolviendo. */
    private inner class Cur(val name: String, val foreign: String?) {
        val reads = ArrayList<Reading>(); val prints = ArrayList<SfCard>(); var loaded = false; var over = false; var job: Job? = null
        fun add(r: Reading) { reads += r; if (reads.size > 16) reads.removeAt(0) }
        val foil get() = reads.count { it.foil } > 0
        /** Si el nombre se leyó en inglés, la carta está en inglés, salvo que otro idioma salga una y otra vez. */
        val lang: String get() { if (foreign != null) return foreign; val l = reads.mapNotNull { it.lang }.groupingBy { it }.eachCount().maxByOrNull { it.value } ?: return "en"; return if (l.key == "en" || l.value < 4) "en" else l.key }
        val types get() = reads.flatMap { it.types }.groupingBy { it }.eachCount().filter { it.value * 2 >= reads.count { r -> r.types.isNotEmpty() } }.keys
        val code get() = reads.mapNotNull { it.print }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    }
    private var cur: Cur? = null
    /** La última carta entregada mientras siga a la vista: nombre, código y lo que se leía arriba. */
    private var done: String? = null
    private var doneCode: String? = null
    private val doneRaw = ArrayDeque<String>()
    private var doneAt = 0L
    private var doneJumps = 0
    private var special = false
    private var maybe: Pair<String, Int>? = null
    private val refused = HashSet<String>()
    private val recent = ArrayDeque<String>()
    private val votes = Votes()
    private var side: Job? = null
    private var seenAt = 0L
    private var hold = 0L
    private var frame = 0
    @Volatile private var mode = 0
    /** Lo actualiza la pantalla con lo que dice el seguimiento del contorno. */
    var jumps = 0; var framed = false

    /** Con el nombre ya reconocido solo se lee el renglón de la edición. De vez en cuando se ve toda la carta, por las especiales. */
    fun zones(framed: Boolean): List<Zone> = when {
        !framed -> listOf(OPEN_VIEW)
        mode == 1 -> if (frame++ % 2 == 1) listOf(NAME_ZONE, EDITION_ZONE) else listOf(TYPE_ZONE, EDITION_ZONE)
        mode == 2 -> if (special) listOf(NAME_ZONE, EDITION_ZONE) else listOf(NAME_ZONE)
        frame++ % 3 == 2 -> listOf(WHOLE)
        else -> listOf(NAME_ZONE, TYPE_ZONE, EDITION_ZONE)
    }

    private fun same(n: String?, o: String?) = n != null && o != null && n.split(" // ")[0] == o.split(" // ")[0]

    fun onReading(r: Reading) {
        val t = now(); val some = r.card != null || r.name != null || r.print != null
        if (framed || some) seenAt = t
        // la carta ya no está: a partir de aquí la misma puede volver a contarse
        if (t - seenAt > 600 || (done != null && jumps != doneJumps && t - doneAt > 1200)) { done = null; doneCode = null; doneRaw.clear(); special = false; refused.clear(); maybe = null; codes.clear(); votes.clear(); if (cur == null) mode = 0; if (t - seenAt > 600) { cur = null; mode = 0 } }
        if (!some && r.bottom.isEmpty() && r.types.isEmpty()) return
        if (t < hold) return
        if (done != null && ((same(r.card, done)) || (r.print != null && r.print == doneCode) || (r.card == null && r.print == null && r.name != null && doneRaw.any { similar(it, r.name) > .6 }))) { doneAt = t; if (r.name != null && doneRaw.none { it == r.name }) { doneRaw.addLast(r.name); if (doneRaw.size > 6) doneRaw.removeFirst() }; return }
        val c = cur
        if (r.card != null && r.card !in refused && !(c != null && same(c.name, r.card))) {
            // un nombre a medias, o que cambia a media lectura, tiene que salir dos veces
            val need = if (r.score < .9 || r.loose || c != null || done != null) 2 else 1
            val n = (maybe?.takeIf { it.first == r.card }?.second ?: 0) + 1; maybe = r.card to n
            if (n >= need || (r.print != null && !r.loose && r.score > .9)) { begin(r.card, r); return }
        }
        if (c != null) { c.add(r); settle(c); return }
        if (done != null && r.name != null && r.card == null) mode = 0 // otra carta encima, con un nombre que no se entiende
        if (r.print != null) { byCode(r); if (cur != null || r.card != null) return }
        // carta en otro idioma sin código legible, o la lista de nombres aún no se descarga
        if (r.card != null || r.name == null) return
        val v = votes.add(r) ?: return
        if (side?.isActive == true) return
        onMsg("Buscando ${v.name ?: v.print}…")
        side = scope.launch {
            try { val h = look.other(v)
                if (h == null) { onMsg("No la reconocí. Acércala, con buena luz y sin reflejos."); hold = now() + 500 }
                else if (same(h.card.name, done)) { doneRaw.addLast(v.name ?: ""); onMsg(null) }
                else if (h.sure) deliver(h, emptyList(), v) else begin(h.card.name, v, h.lang)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { fail(e) }
            votes.clear()
        }
    }

    /** Camino del código: dice cuál es la carta aunque el nombre no se entienda, si algo más lo confirma. */
    private class Code { var seen = 0; var card: SfCard? = null; val reads = ArrayList<Reading>() }
    private val codes = HashMap<String, Code>()
    private fun byCode(r: Reading) {
        val key = r.print!!; val c = codes.getOrPut(key) { Code().also { n -> scope.launch { try { n.card = look.print(r.set!!, r.num!!); check(key, n) } catch (e: CancellationException) { throw e } catch (e: Exception) { codes.remove(key); fail(e) } } } }
        c.seen++; c.reads += r; if (c.reads.size > 8) c.reads.removeAt(0); check(key, c)
    }
    private fun check(key: String, c: Code) {
        val card = c.card ?: return; if (codes[key] !== c || cur != null || same(card.name, done)) return
        // en una pila puede asomarse el código de la carta de abajo, que ya se contó: ahí el artista no basta
        val old = key in recent; if (c.reads.none { named(card, it) || (!old && signed(card, it)) } && (old || c.seen < 3)) return
        if (c.reads.all { clashes(card, it.types) } && c.reads.any { it.types.isNotEmpty() }) return
        val l = c.reads.mapNotNull { it.lang }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: "en"
        val english = c.reads.any { r -> r.name != null && similar(r.name, card.name.split(" // ")[0]) > .8 }
        deliver(Hit(card, true, if (english) "en" else l, c.reads.any { it.foil }), emptyList(), c.reads.last()); special = true
    }

    private fun begin(name: String, r: Reading, foreign: String? = null) {
        val old = cur
        // "Genesis" era en realidad "Genesis Wave": la primera lectura no cuenta
        if (old != null && !old.over && (name.startsWith(old.name) || old.reads.size < 3)) drop(old)
        val c = Cur(name, foreign); c.add(r); cur = c; mode = 1; maybe = null; votes.clear(); codes.clear(); done = null; special = false; onMsg(null); onSeen(name)
        c.job = scope.launch {
            try {
                // si se leyó el código, basta pedir esa carta: es lo más rápido
                c.code?.let { k -> val (s, n) = k.split('/'); val p = look.print(s, n)
                    if (p != null && !c.over && (same(p.name, name) || c.reads.any { confirms(p, it) && !clashes(p, it.types) } && p.name.startsWith(name))) { finish(c, Hit(p, true, c.lang, c.foil)); return@launch } }
                look.prints(name) { p -> if (!c.over) { c.prints += p; c.loaded = true; settle(c) } }
                if (c.over) return@launch
                if (!c.loaded) { drop(c); onMsg("No encontré las ediciones de $name."); return@launch }
                // mientras siga a la vista se le da un momento para leer la edición
                val end = now() + WAIT; while (!c.over && cur === c && now() < end) delay(50)
                if (!c.over) { c.over = true; if (cur === c) leave(c, null); onDoubt(Doubt(name, pickPrint(c.prints, c.reads.map { it.bottom }).ranked, c.lang, c.foil)) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { if (!c.over) { drop(c); fail(e) } }
        }
    }
    private fun settle(c: Cur) {
        if (c.over || !c.loaded) return
        // el renglón de tipo dice otra cosa: ese nombre estaba mal leído
        if (clashes(c.prints[0], c.types)) { refused += c.name; drop(c); return }
        val p = pickPrint(c.prints, c.reads.map { it.bottom }); if (p.sure) finish(c, Hit(p.ranked[0], true, c.lang, c.foil))
    }
    private fun finish(c: Cur, h: Hit) { if (c.over) return; c.over = true; if (cur === c) leave(c, c.code); onHit(h, c.prints.toList()) }
    private fun leave(c: Cur, code: String?) { cur = null; mark(c.name, code, c.reads.mapNotNull { it.name }) }
    private fun drop(c: Cur) { c.over = true; if (cur === c) { cur = null; mode = 0 }; c.job?.cancel(); onSeen("") }
    private fun deliver(h: Hit, prints: List<SfCard>, r: Reading) { cur = null; mark(h.card.name, r.print, listOfNotNull(r.name)); onMsg(null); onHit(h, prints) }
    private fun mark(name: String, code: String?, raws: List<String>) { if (code != null) { recent.addLast(code); if (recent.size > 15) recent.removeFirst() }; done = name; doneCode = code; doneRaw.clear(); raws.distinct().takeLast(5).forEach { doneRaw.addLast(it) }; doneAt = now(); doneJumps = jumps; mode = 2; votes.clear(); codes.clear(); maybe = null }
    private fun fail(e: Exception) { mode = 0; votes.clear(); hold = now() + 2500; onMsg((e.message ?: "No se pudo buscar.") + " Para saber la edición se necesita internet.") }
    /** Permite volver a leer la misma carta. */
    fun again() { done = null; doneCode = null; doneRaw.clear(); special = false; mode = 0 }
    companion object { /** Cuánto se espera a leer la edición antes de preguntar. */ const val WAIT = 600L }
}
