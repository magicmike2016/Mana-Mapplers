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

/** Primero la librería del teléfono; Scryfall solo si la carta no está ahí. */
class LibLookup(private val lib: () -> Library?, private val net: Lookup) : Lookup {
    override suspend fun prints(name: String, onPage: (List<SfCard>) -> Unit) { val l = lib()?.prints(name).orEmpty(); if (l.isNotEmpty()) onPage(l) else net.prints(name, onPage) }
    override suspend fun other(r: Reading): Hit? {
        val c = if (r.set != null && r.num != null) lib()?.print(r.set, r.num) else null
        return if (c != null && confirms(c, r)) Hit(c, true, r.lang ?: "en", r.foil) else net.other(r)
    }
    override suspend fun print(set: String, num: String) = lib()?.print(set, num) ?: net.print(set, num)
}
val SfCard.key get() = set.uppercase() + "/" + collector_number.uppercase()

/** Lo que falta por decidir de una carta reconocida. */
data class Doubt(val name: String, val prints: List<SfCard>, val lang: String, val foil: Boolean)

/** Lo que usa la cámara. Todo esto corre en su hilo, no en el de la pantalla. */
interface Eye {
    /** Busca el contorno. Dice si la carta está quieta como para leerla. */
    fun look(g: Gray): Boolean
    /** Si toca procesar el cuadro que acaba de llegar; los demás se descartan sin gastar. */
    fun due(): Boolean = true
    /** Dónde está la carta, si se distingue. */
    val quad: Quad?
    fun zones(framed: Boolean): List<Zone>
    fun read(lines: List<OcrLine>, framed: Boolean): Reading
}

/** Sigue el contorno de la carta de un cuadro a otro para que no brinque. */
class Tracker(private val now: () -> Long) {
    private val finder = CardFinder()
    @Volatile var quad: Quad? = null; private set
    private var at = 0L
    fun look(g: Gray): Boolean {
        val q = finder.find(g); val old = quad; val t = now()
        if (q == null) { if (old != null && t - at > 280) quad = null; return old == null }
        at = t; if (old == null) { quad = q; return true }
        val d = old.far(q); quad = if (d < .1f) old.mix(q, .65f) else q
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
    private inner class Cur(val name: String, val foreign: String?, val byArt: Boolean) {
        val reads = ArrayList<Reading>(); val prints = ArrayList<SfCard>(); var loaded = false; var over = false; var job: Job? = null
        fun add(r: Reading) { reads += r; if (reads.size > 16) reads.removeAt(0) }
        val foil get() = reads.count { it.foil } > 0
        /** Si el nombre se leyó en inglés, la carta está en inglés, salvo que otro idioma salga una y otra vez. */
        val lang: String get() { if (foreign != null) return foreign; val l = reads.mapNotNull { it.lang }.groupingBy { it }.eachCount().maxByOrNull { it.value } ?: return "en"; return if (l.key == "en" || l.value < (if (byArt) 2 else 4)) "en" else l.key }
        val types get() = reads.flatMap { it.types }.groupingBy { it }.eachCount().filter { it.value * 2 >= reads.count { r -> r.types.isNotEmpty() } }.keys
        /** Las ediciones que llevan el dibujo que se ve, si dos lecturas coinciden. */
        val alike: Set<String> get() = reads.map { it.alike }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 2 }?.key ?: emptySet()
        val code get() = reads.mapNotNull { it.print }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    }
    private var cur: Cur? = null
    /** La última carta entregada mientras siga a la vista: nombre, código y lo que se leía arriba. */
    private var done: String? = null
    private var doneCode: String? = null
    private val doneRaw = ArrayDeque<String>()
    /** Ediciones con el dibujo de la última carta: si el nombre es igual pero el dibujo no, es otra carta (pasa con las tierras). */
    private var doneArt: Set<String> = emptySet()
    private var others = 0
    /** Cuándo se vio por última vez cada carta ya contada, y si ya se quitó o se tapó con otra. */
    private class Seen(var at: Long, var free: Boolean)
    private val counted = HashMap<String, Seen>()
    private var special = false
    private var maybe: Pair<String, Int>? = null
    private val refused = HashSet<String>()
    private val recent = ArrayDeque<String>()
    private val votes = Votes()
    private var side: Job? = null
    private var last = 0L
    /** Cuánto lleva sin verse ninguna carta. Con la cámara en pausa no avanza. */
    private var away = 0L
    private var hold = 0L
    private var frame = 0
    @Volatile private var mode = 0
    /** Lo actualiza la pantalla: si se distingue el contorno de una carta. */
    var framed = false
    /** La carta que se ve ya se contó. */
    val held get() = mode == 2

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
        val t = now(); val art = r.art; val some = r.card != null || r.name != null || r.print != null || r.art != null
        // una pausa (elegir edición, ver la lista) no significa que la carta se haya quitado
        if (framed || r.card != null || r.print != null || art != null || (r.name != null && doneRaw.any { similar(it, r.name) > .6 })) away = 0 else away += minOf(t - last, 450); last = t
        if (away > 500 && cur != null) { cur = null; mode = 0 }
        if (away > AWAY) { counted.values.forEach { it.free = true }; done = null; doneCode = null; doneRaw.clear(); doneArt = emptySet(); others = 0; special = false; refused.clear(); maybe = null; codes.clear(); votes.clear(); if (cur == null) mode = 0 }
        if (!some && r.bottom.isEmpty() && r.types.isEmpty()) return
        if (t < hold) return
        // el dibujo manda si el nombre no se lee o quedó en duda
        val n = if (r.card == null || (art != null && (r.loose || r.score < .9))) art?.name ?: r.card else r.card
        val backed = art != null && same(art.name, n) && (same(r.card, n) || art.clear)
        if (done != null && (same(n, done) || (n == null && r.print != null && r.print == doneCode) || (n == null && r.print == null && r.name != null && doneRaw.any { similar(it, r.name) > .6 }))) {
            val drawn = if (same(r.card, done)) r.alike else art?.prints ?: emptySet()
            val other = same(n, done) && drawn.isNotEmpty() && doneArt.isNotEmpty() && drawn.none { it in doneArt }
            if (drawn.isNotEmpty()) others = if (other) others + 1 else 0
            if (others < 4) { counted[done!!]?.at = t; if (r.name != null && doneRaw.none { it == r.name }) { doneRaw.addLast(r.name); if (doneRaw.size > 6) doneRaw.removeFirst() }; return }
            counted.remove(done!!); done = null
        }
        // ya se contó y no ha dejado de verse: una lectura equivocada de por medio no la vuelve a contar
        if (n != null && !same(cur?.name, n)) counted[n]?.let { val fresh = t - it.at < AWAY; it.at = t; if (!it.free || fresh) return; counted.remove(n) }
        val c = cur
        if (n != null && n !in refused && !(c != null && same(c.name, n))) {
            // un nombre a medias, o que cambia a media lectura, tiene que salir dos veces
            val need = if (backed) 1 else if (r.card == null || r.score < .9 || r.loose || c != null || done != null) 2 else 1
            val k = (maybe?.takeIf { it.first == n }?.second ?: 0) + 1; maybe = n to k
            if (k >= need || (same(r.card, n) && r.print != null && !r.loose && r.score > .9)) { begin(n, r, byArt = !same(r.card, n)); return }
            if (r.card == null) return
        }
        if (c != null) { c.add(r); settle(c); return }
        if (done != null && r.name != null && r.card == null) mode = 0 // otra carta encima, con un nombre que no se entiende
        if (r.print != null) { byCode(r); if (cur != null || r.card != null) return }
        // carta en otro idioma sin código legible, o la lista de nombres aún no se descarga
        if (r.card != null || r.name == null) return
        val v = votes.add(r) ?: return
        if (side?.isActive == true) return
        onMsg(tr("Buscando {0}…", v.name ?: v.print))
        side = scope.launch {
            try { val h = look.other(v)
                if (h == null) { onMsg(tr("No la reconocí. Acércala, con buena luz y sin reflejos.")); hold = now() + 500 }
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
        counted[card.name]?.let { val fresh = now() - it.at < AWAY; it.at = now(); if (!it.free || fresh) return; counted.remove(card.name) }
        // en una pila puede asomarse el código de la carta de abajo, que ya se contó: ahí el artista no basta
        val old = key in recent; if (c.reads.none { named(card, it) || (!old && signed(card, it)) } && (old || c.seen < 3)) return
        if (c.reads.all { clashes(card, it.types) } && c.reads.any { it.types.isNotEmpty() }) return
        val l = c.reads.mapNotNull { it.lang }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: "en"
        val english = c.reads.any { r -> r.name != null && similar(r.name, card.name.split(" // ")[0]) > .8 }
        deliver(Hit(card, true, if (english) "en" else l, c.reads.any { it.foil }), emptyList(), c.reads.last()); special = true
    }

    private fun begin(name: String, r: Reading, foreign: String? = null, byArt: Boolean = false) {
        val old = cur
        // "Genesis" era en realidad "Genesis Wave": la primera lectura no cuenta
        if (old != null && !old.over && (name.startsWith(old.name) || old.reads.size < 3)) drop(old)
        val c = Cur(name, foreign, byArt); c.add(r); cur = c; mode = 1; maybe = null; votes.clear(); codes.clear(); done = null; others = 0; special = false; onMsg(null); onSeen(name)
        c.job = scope.launch {
            try {
                // si se leyó el código, basta pedir esa carta: es lo más rápido
                c.code?.let { k -> val (s, n) = k.split('/'); val p = look.print(s, n)
                    if (p != null && !c.over && !against(c, p) && (same(p.name, name) || c.reads.any { confirms(p, it) && !clashes(p, it.types) } && p.name.startsWith(name))) { finish(c, Hit(p, true, c.lang, c.foil)); return@launch } }
                look.prints(name) { p -> if (!c.over) { c.prints += p; c.loaded = true; settle(c) } }
                if (c.over) return@launch
                if (!c.loaded) { drop(c); onMsg(tr("No encontré las ediciones de {0}.", name)); return@launch }
                // mientras siga a la vista se le da un momento para leer la edición
                val end = now() + WAIT; while (!c.over && cur === c && now() < end) delay(50)
                if (!c.over) {
                    // con el dibujo reconocido solo queda distinguir entre reimpresiones iguales; las de promoción llevan sello y son raras
                    val l = drawn(c).ifEmpty { c.reads.lastOrNull { it.alike.isNotEmpty() }?.let { r -> c.prints.filter { it.key in r.alike } } ?: emptyList() }; val plain = l.filter { !promo(it) }
                    if (plain.size == 1) { finish(c, Hit(plain[0], true, c.lang, c.foil)); return@launch }
                    val all = pickPrint(c.prints, c.reads.map { it.bottom }).ranked; val top = pickPrint(l, c.reads.map { it.bottom }).ranked
                    c.over = true; if (cur === c) leave(c, null); onDoubt(Doubt(name, top + all.filter { p -> top.none { it.key == p.key } }, c.lang, c.foil))
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { if (!c.over) { drop(c); fail(e) } }
        }
    }
    private fun settle(c: Cur) {
        if (c.over || !c.loaded) return
        // el renglón de tipo dice otra cosa: ese nombre estaba mal leído
        val l = drawn(c); if (l.isEmpty() && clashes(c.prints[0], c.types)) { refused += c.name; drop(c); return }
        val low = c.reads.map { it.bottom }; val p = pickPrint(c.prints, low)
        // en una pila puede leerse el código de la carta de abajo: si el dibujo no coincide, no cuenta
        if (p.sure && (if (l.isEmpty()) !against(c, p.ranked[0]) else l.any { it.key == p.ranked[0].key })) finish(c, Hit(p.ranked[0], true, c.lang, c.foil))
        else if (l.isNotEmpty()) pickPrint(l, low).let { if (it.sure) finish(c, Hit(it.ranked[0], true, c.lang, c.foil)) }
    }
    /** Alguna lectura del dibujo dice que no es esa edición. */
    private fun against(c: Cur, p: SfCard) = c.reads.any { it.alike.isNotEmpty() && p.key !in it.alike }
    /** Las ediciones que llevan el dibujo que se está viendo. */
    private fun drawn(c: Cur): List<SfCard> { val a = c.alike; return if (a.isEmpty()) emptyList() else c.prints.filter { it.key in a } }
    /** Versión de presentación o de promoción de otra que es igual: "PFDN 221s". */
    private fun promo(p: SfCard) = p.collector_number.lastOrNull()?.let { it == 's' || it == 'p' || it == '★' } == true || p.set == "plst" || (p.set.length == 4 && p.set[0] == 'p')
    private fun finish(c: Cur, h: Hit) { if (c.over) return; c.over = true; if (cur === c) leave(c, c.code); onHit(h, c.prints.toList()) }
    private fun leave(c: Cur, code: String?) { cur = null; mark(c.name, code, c.reads.mapNotNull { it.name }, c.alike.ifEmpty { c.reads.lastOrNull { it.alike.isNotEmpty() }?.alike ?: emptySet() }) }
    private fun drop(c: Cur) { c.over = true; if (cur === c) { cur = null; mode = 0 }; c.job?.cancel(); onSeen("") }
    private fun deliver(h: Hit, prints: List<SfCard>, r: Reading) { cur = null; mark(h.card.name, r.print, listOfNotNull(r.name), r.alike); onMsg(null); onHit(h, prints) }
    private fun mark(name: String, code: String?, raws: List<String>, art: Set<String>) {
        counted.values.forEach { it.free = true }; counted[name] = Seen(now(), false); if (counted.size > 60) counted.entries.minByOrNull { it.value.at }?.let { counted.remove(it.key) }; doneArt = art; others = 0
        if (code != null) { recent.addLast(code); if (recent.size > 15) recent.removeFirst() }; done = name; doneCode = code; doneRaw.clear(); raws.distinct().takeLast(5).forEach { doneRaw.addLast(it) }; mode = 2; votes.clear(); codes.clear(); maybe = null }
    private fun fail(e: Exception) { mode = 0; votes.clear(); hold = now() + 2500; onMsg((e.message ?: tr("No se pudo buscar.")) + tr(" Para saber la edición se necesita internet.")) }
    /** Permite volver a leer la misma carta. */
    fun again() { done?.let { counted.remove(it) }; done = null; doneCode = null; doneRaw.clear(); special = false; mode = 0 }
    companion object { /** Cuánto se espera a leer la edición antes de preguntar. */ const val WAIT = 600L
        /** Cuánto tiene que dejar de verse una carta para que la misma cuente otra vez. */ const val AWAY = 1100L }
}
