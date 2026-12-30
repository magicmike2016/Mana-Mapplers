package com.mazoteca.app.data

import kotlinx.serialization.Serializable

/** Valor de la colección un día: en dólares, con el tipo de cambio de ese día y cuántas cartas había. */
@Serializable data class DayValue(val d: Int, val v: Double, val x: Double, val q: Int) { /** En la moneda elegida. */ val shown get() = if (Money.usd) v else v * x }

/** Precios guardados una vez al día en el teléfono. [cards]: por edición, pares de día y centavos de dólar, solo cuando cambió. */
@Serializable data class PriceLog(val days: List<DayValue> = emptyList(), val cards: Map<String, List<Int>> = emptyMap()) {
    /** Precio en dólares que tenía ese día; si aún no se guardaba, el primero que haya. */
    fun at(k: String, day: Int): Double? { val l = cards[k] ?: return null; var v = l.getOrNull(1) ?: return null; for (i in l.indices step 2) if (l[i] <= day) v = l[i + 1]; return v / 100.0 }
    fun points(k: String, today: Int): List<Pair<Int, Double>> { val l = cards[k] ?: return emptyList(); val out = l.chunked(2).map { it[0] to it[1] / 100.0 }; return if (out.isNotEmpty() && out.last().first < today) out + (today to out.last().second) else out }

    /** Anota los precios de hoy. Lo que tiene más de dos meses se queda con un dato por semana para no crecer sin fin. */
    fun record(day: Int, own: Map<String, Pair<Double, Int>>, fx: Double): PriceLog {
        if (own.isEmpty()) return this
        val total = own.values.sumOf { it.first * it.second }; val old = day - 60
        val ds = (days.filter { it.d < day } + DayValue(day, kotlin.math.round(total * 100) / 100, fx, own.values.sumOf { it.second })).let { l -> l.filterIndexed { i, x -> x.d >= old || i == 0 || l[i + 1].d / 7 != x.d / 7 } }
        val cs = cards.toMutableMap()
        for ((k, p) in own) { val c = kotlin.math.round(p.first * 100).toInt(); val l = cs[k]
            if (l == null) cs[k] = listOf(day, c)
            else { val h = if (l[l.size - 2] == day) l.dropLast(2) else l; if (h.isEmpty() || h.last() != c) cs[k] = thin(h + day + c, old) else if (h.size != l.size) cs[k] = h } }
        return PriceLog(ds, cs)
    }
    private fun thin(l: List<Int>, old: Int): List<Int> { if (l.size < 20 || l[0] >= old) return l; val p = l.chunked(2); return p.filterIndexed { i, x -> x[0] >= old || i == 0 || p[i + 1][0] / 7 != x[0] / 7 }.flatten() }
}

/** Las copias de una edición y acabado comparten precio. */
fun AppState.logKey(c: Card) = priceKey(c) + if (c.f.isEmpty()) "" else "|" + c.f

/* ---------- fechas, sin depender de la zona horaria del servidor ---------- */
fun dayOf(ms: Long): Int = ((ms + zoneOffsetMs(ms)) / 86_400_000L).toInt()
fun today() = dayOf(nowMs())
/** Año, mes y día a partir de los días desde 1970. */
fun civil(days: Int): Triple<Int, Int, Int> { val z = days + 719468; val era = z / 146097; val doe = z - era * 146097; val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365; val doy = doe - (365 * yoe + yoe / 4 - yoe / 100); val mp = (5 * doy + 2) / 153
    val m = if (mp < 10) mp + 3 else mp - 9; return Triple(yoe + era * 400 + (if (m <= 2) 1 else 0), m, doy - (153 * mp + 2) / 5 + 1) }
private val MONTHS get() = listOf(tr("ene"), tr("feb"), tr("mar"), tr("abr"), tr("may"), tr("jun"), tr("jul"), tr("ago"), tr("sep"), tr("oct"), tr("nov"), tr("dic"))
fun dayText(d: Int, year: Boolean = false): String { val (y, m, a) = civil(d); return "$a ${MONTHS[m - 1]}" + if (year) " $y" else "" }
