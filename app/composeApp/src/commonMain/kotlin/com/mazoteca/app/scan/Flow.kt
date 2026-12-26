package com.mazoteca.app.scan

import com.mazoteca.app.data.*
import kotlinx.coroutines.*
import kotlin.concurrent.Volatile

/** De dónde salen las ediciones de una carta. */
interface Lookup {
    suspend fun prints(name: String, onPage: (List<SfCard>) -> Unit)
    suspend fun other(r: Reading): Hit?
}

class SfLookup(private val sf: Scryfall) : Lookup {
    private val seen = LinkedHashMap<String, List<SfCard>>()
    override suspend fun prints(name: String, onPage: (List<SfCard>) -> Unit) {
        seen[name]?.let { onPage(it); return }
        val l = ArrayList<SfCard>(); sf.prints(name, true) { l += it; onPage(it) }
        if (seen.size > 150) seen.remove(seen.keys.first()); seen[name] = l
    }
    override suspend fun other(r: Reading) = findCard(sf, r)
}

/** Lo que falta por decidir de una carta reconocida. */
data class Doubt(val name: String, val prints: List<SfCard>, val lang: String, val foil: Boolean)

/**
 * Lleva el escaneo de una carta: el nombre se reconoce en el teléfono al primer cuadro claro, y mientras llegan sus ediciones
 * se siguen juntando pistas del renglón de abajo. Si al llegar basta, la entrega; si no, espera un momento y pregunta.
 */
class ScanFlow(private val scope: CoroutineScope, private val look: Lookup, private val now: () -> Long,
               private val onHit: (Hit, List<SfCard>) -> Unit, private val onDoubt: (Doubt) -> Unit, private val onMsg: (String?) -> Unit) {
    private class Cur(val name: String) { val frames = ArrayList<List<String>>(); val prints = ArrayList<SfCard>(); var loaded = false; val lang = HashMap<String, Int>(); var foil = 0; var reads = 0 }
    private var cur: Cur? = null
    private var job: Job? = null
    private var done: String? = null
    private var doneRaw: String? = null
    private var weak: String? = null
    private val votes = Votes()
    private var seenAt = 0L
    private var hold = 0L
    private var frame = 0
    @Volatile private var mode = 0

    /** Con el nombre ya reconocido solo se lee el renglón de la edición. De vez en cuando se ve todo, por si la carta está chueca. */
    fun zones(g: Guide): List<Zone> = when {
        mode == 1 -> listOf(editionZone(g))
        mode == 2 -> listOf(nameZone(g))
        frame++ % 4 == 3 -> listOf(wideZone(g))
        else -> listOf(nameZone(g), editionZone(g))
    }

    fun onReading(r: Reading) {
        val t = now()
        val c0 = cur
        if (r.card == null && r.name == null && r.print == null && (c0 == null || r.bottom.isEmpty())) {
            if (t - seenAt > 450) { done = null; weak = null; votes.clear(); mode = if (c0 != null) 1 else 0 }
            return
        }
        seenAt = t
        if (t < hold) return
        if (r.card != null) {
            // la misma carta no se vuelve a leer hasta que la quites
            if (r.card == done) return
            if (c0 == null || c0.name != r.card) { if (r.score < .88 && weak != r.card) { weak = r.card; return }; doneRaw = null; begin(r.card) }
        }
        val c = cur
        if (c != null) {
            c.reads++; if (r.bottom.isNotEmpty()) { c.frames += r.bottom; if (c.frames.size > 14) c.frames.removeAt(0) }
            r.lang?.let { c.lang[it] = (c.lang[it] ?: 0) + 1 }; if (r.foil) c.foil++
            settle(c, false); return
        }
        // nombre que no está en la lista: carta en otro idioma, o la lista aún no se descarga
        if (done != null && r.name != null) { if (listOfNotNull(done!!.split(" // ")[0], doneRaw).any { similar(r.name, it) > .6 }) return; mode = 0 }
        val v = votes.add(r) ?: return
        if (job?.isActive == true) return
        onMsg("Buscando ${v.name ?: v.print}…")
        job = scope.launch {
            try {
                val h = look.other(v); if (h != null) doneRaw = v.name
                if (h == null) { onMsg("No la reconocí. Acércala, con buena luz y sin reflejos."); hold = now() + 700 }
                else if (h.card.name == done) onMsg(null)
                else if (h.sure) finish(h, emptyList())
                else begin(h.card.name).let { h.lang.let { l -> cur?.lang?.put(l, 1) } }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { fail(e) }
            votes.clear()
        }
    }

    private fun begin(name: String) {
        val c = Cur(name); cur = c; mode = 1; weak = null; votes.clear(); onMsg("$name…")
        job = scope.launch {
            try {
                // si nadie más la lee (ya quitaste la carta), se decide de todos modos
                launch { while (cur === c && !c.loaded) delay(60); delay(WAIT); if (cur === c) settle(c, true) }
                look.prints(name) { p -> if (cur === c) { c.prints += p; c.loaded = true; settle(c, false) } }
                if (cur === c && !c.loaded) { cur = null; mode = 0; onMsg("No encontré las ediciones de $name."); hold = now() + 1500; coroutineContext.cancelChildren() }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { if (cur === c) fail(e) }
        }
    }

    private fun settle(c: Cur, last: Boolean) {
        if (cur !== c || !c.loaded) return
        val p = pickPrint(c.prints, c.frames); val lang = c.lang.maxByOrNull { it.value }?.key ?: "en"
        if (p.sure) finish(Hit(p.ranked[0], true, lang, c.foil > 0), c.prints.toList())
        else if (last) { stop(c.name); onDoubt(Doubt(c.name, p.ranked, lang, c.foil > 0)) }
    }
    private fun finish(h: Hit, prints: List<SfCard>) { stop(h.card.name); onHit(h, prints) }
    private fun stop(name: String) { done = name; cur = null; mode = 2; votes.clear(); onMsg(null) }
    private fun fail(e: Exception) { cur = null; mode = 0; votes.clear(); hold = now() + 3000; onMsg((e.message ?: "No se pudo buscar.") + " Para saber la edición se necesita internet.") }
    /** Permite volver a leer la misma carta. */
    fun again() { done = null; mode = 0 }
    companion object { /** Cuánto se espera a leer la edición antes de preguntar. */ const val WAIT = 700L }
}
