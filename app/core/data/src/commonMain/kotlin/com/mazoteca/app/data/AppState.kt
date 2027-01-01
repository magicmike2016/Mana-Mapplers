package com.mazoteca.app.data

import androidx.compose.runtime.*
import io.ktor.client.HttpClient
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.*

/** [ty]: tipo principal de la carta (Creature, Instant…), para separar el deck. Vacío: Scryfall no la encontró. */
@Serializable data class Price(val u: Double? = null, val f: Double? = null, val e: Double? = null, val i: String? = null, val t: Long = 0, val ty: String? = null)

/** Todo el estado de la app: colección, decks, precios. Guarda en el teléfono en cada cambio. */
class AppState(val scope: CoroutineScope, val http: HttpClient) {
    val sf = Scryfall(http)
    val oracle = Oracle(http, sf)
    private val parts = HashMap<String, Any>()
    /** Lugar para que otra parte de la app guarde su estado aquí sin que este módulo la conozca. */
    @Suppress("UNCHECKED_CAST") fun <T : Any> part(key: String, make: () -> T): T = parts.getOrPut(key, make) as T
    /** Con cartas seleccionadas se esconde el botón de escanear. */
    var selecting by mutableStateOf(false)
    /** Nombres de cartas que no están en tu colección ni en tus decks (álbum, ideas, torneos). */
    val names = HashMap<String, String>()
    fun nameOf(k: String) = x.name[k] ?: names[k] ?: oracle.info[k]?.n ?: k
    /** null: todavía no elige cómo entrar. */
    var account by mutableStateOf(Files.read("cuenta.json")?.let { runCatching { json.decodeFromString(Account.serializer(), it) }.getOrNull() })
        private set
    var store by mutableStateOf(load())
        private set
    val x by derivedStateOf { Index(store) }
    var prices by mutableStateOf(loadPrices())
        private set
    /** Pesos por dólar. */
    var rate by mutableStateOf<Double?>(Files.read("fx.txt")?.toDoubleOrNull())
        private set
    /** Precios guardados día con día. */
    var log by mutableStateOf(loadLog())
        private set
    var priceMsg by mutableStateOf<String?>(null)
        private set
    var toast by mutableStateOf<Toast?>(null)
    private var undo: Store? = null
    private var saveJob: Job? = null
    private var priceJob: Job? = null
    private var extraJob: Job? = null
    private var priceAgain = false
    private var extraWant: List<Card> = emptyList()
    val sync = Sync(scope, http, this)
    private val file get() = account?.file ?: "mazoteca.json"

    data class Toast(val text: String, val canUndo: Boolean, val id: Long = nowMs())

    private fun load(): Store = Vault.load(account?.file ?: "mazoteca.json")
    private fun loadLog(): PriceLog = Files.read("precios-dia-" + (account?.file ?: "mazoteca.json"))?.let { runCatching { json.decodeFromString(PriceLog.serializer(), it) }.getOrNull() } ?: PriceLog()
    /** Por cuánto se multiplica un precio en dólares para mostrarlo. */
    val fx: Double? get() = if (Money.usd) 1.0 else rate
    private suspend fun writeLog() { val r = rate ?: return; val f = "precios-dia-$file"
        val own = LinkedHashMap<String, Pair<Double, Int>>(); for (c in store.cards.values) usd(c)?.let { u -> val k = logKey(c); own[k] = u to (own[k]?.second ?: 0) + c.q }
        val old = log; val n = withContext(Dispatchers.Default) { old.record(today(), own, r) }; if (n != old && f == "precios-dia-$file") { log = n; withContext(Dispatchers.Default) { Files.write(f, json.encodeToString(PriceLog.serializer(), n)) } } }
    private fun loadPrices(): Map<String, Price> = Files.read("precios.json")?.let { runCatching { json.decodeFromString(MapSerializer(String.serializer(), Price.serializer()), it) }.getOrNull() } ?: emptyMap()

    /** Cambia la colección, guarda y ofrece deshacer. */
    fun change(msg: String?, undoable: Boolean = true, f: (Store) -> Store) {
        val before = store
        store = f(store).reconcile()
        if (undoable) undo = before
        if (msg != null) toast = Toast(msg, undoable)
        save(300); sync.touched()
        refreshPrices()
    }

    private fun save(wait: Long = 0) {
        val f = file; saveJob?.cancel()
        if (wait == 0L) { Files.write(f, exportJson()); return }
        saveJob = scope.launch(Dispatchers.Default) { delay(wait); Files.write(f, exportJson()) }
    }

    /** Cambia de cuenta: cada una tiene su propio archivo. */
    fun open(a: Account?) {
        if (saveJob?.isActive == true) save()
        account = a; Files.write("cuenta.json", if (a == null) "" else json.encodeToString(Account.serializer(), a))
        undo = null; toast = null; store = load(); log = loadLog(); refreshPrices()
    }
    fun rename(email: String) { account = account?.copy(email = email)?.also { Files.write("cuenta.json", json.encodeToString(Account.serializer(), it)) } }
    /** Reemplaza la colección con la que llegó de Drive (o de la cuenta anterior). */
    fun adopt(s: Store) { undo = null; toast = null; store = s.reconcile(); save(); refreshPrices() }

    fun undoLast() { val u = undo ?: return; undo = null; store = u; toast = Toast(tr("Cambio deshecho."), false); save(); sync.touched() }

    /** Reemplaza todo (restaurar respaldo). */
    fun replaceAll(s: Store, msg: String) = change(msg) { s }

    fun exportJson(): String = json.encodeToString(Store.serializer(), store)

    /* ---------- precios ---------- */
    fun priceKey(c: Card) = if (c.s.isNotEmpty() && c.c.isNotEmpty()) "${c.s.uppercase()}/${c.c}" else "n:" + keyOf(c.n)

    fun usd(c: Card): Double? {
        val e = prices[priceKey(c)] ?: prices["n:" + keyOf(c.n)] ?: return null
        return when (c.f) { "foil" -> e.f ?: e.u; "etched" -> e.e ?: e.f ?: e.u; else -> e.u ?: e.f ?: e.e }
    }
    fun typeOf(k: String): String = if (k in BASIC) "Land" else oracle.info[k]?.ty?.ifEmpty { null } ?: x.prints[k].orEmpty().firstNotNullOfOrNull { prices[priceKey(it.second)]?.ty?.ifEmpty { null } } ?: prices["n:$k"]?.ty ?: ""
    fun image(c: Card): String? = (prices[priceKey(c)] ?: prices["n:" + keyOf(c.n)])?.i

    /** El precio de una carta por nombre: el de la copia que tienes o la edición más barata. */
    fun oneUsd(k: String): Double? {
        val ps = x.prints[k]
        if (!ps.isNullOrEmpty()) ps.mapNotNull { usd(it.second) }.minOrNull()?.let { return it }
        return usd(Card(x.nameOf(k)))
    }
    fun mxn(usd: Double?): String? { val r = fx ?: return null; usd ?: return null; return money(usd * r) }
    fun collectionValue(): Double? { if (fx == null) return null; var t = 0.0; var any = false
        for (c in store.cards.values) usd(c)?.let { t += it * c.q; any = true }
        return if (any) t * fx!! else null }
    fun deckValue(d: Deck): Pair<Double, Double>? = valueOf(d.main())
    /** Cuánto vale una lista y cuánto falta comprar. */
    fun valueOf(cards: List<DeckCard>): Pair<Double, Double>? { if (fx == null) return null; var t = 0.0; var b = 0.0; var any = false
        for (c in cards) { val k = keyOf(c.n); val p = oneUsd(k) ?: continue; any = true; t += p * c.q; b += p * maxOf(0, c.q - (x.own[k] ?: 0)) }
        return if (any) (t * fx!!) to (b * fx!!) else null }

    /** Precios de cartas sueltas, como las que se escanean: se juntan y se piden en una sola consulta. */
    fun wantPrices(l: List<Card>) { extraWant = (extraWant + l).takeLast(400); if (extraJob?.isActive != true) extraJob = scope.launch { delay(2500); extraJob = null; refreshPrices() } }

    fun refreshPrices(extra: List<Card> = emptyList()) {
        extraWant = (extraWant + extra).takeLast(400)
        if (priceJob?.isActive == true) { priceAgain = true; return }
        extraJob?.cancel()
        priceAgain = false
        priceJob = scope.launch {
            val now = nowMs(); val day = 86_400_000L
            val s = store; val x = x; val have = prices; val more = extraWant
            val need = withContext(Dispatchers.Default) {
            val want = LinkedHashMap<String, Card>()
            for (c in s.cards.values) want[priceKey(c)] = c
            for (l in x.missing(true)) want["n:" + l.k] = Card(x.nameOf(l.k))
            for (d in s.decks.values) for (c in d.cards) if (keyOf(c.n) !in x.own) want["n:" + keyOf(c.n)] = Card(c.n)
            for (c in more) want[priceKey(c)] = c
            want.filter { (k, _) -> (have[k]?.t ?: 0) < now - day || have[k]?.ty == null } }
            if (rate == null || (Files.read("fx-t.txt")?.toLongOrNull() ?: 0) < now - day) {
                sf.usdToMxn()?.let { rate = it; Files.write("fx.txt", it.toString()); Files.write("fx-t.txt", now.toString()) }
            }
            if (need.isEmpty()) { priceMsg = null; writeLog(); return@launch }
            try {
                val ids = need.values.map { c -> if (c.s.isNotEmpty() && c.c.isNotEmpty()) buildJsonObject { put("set", c.s.lowercase()); put("collector_number", c.c) } else buildJsonObject { put("name", c.n.split(" // ")[0]) } }
                val got = withContext(Dispatchers.Default) { sf.collection(ids) }
                val p = prices.toMutableMap()
                for (sc in got.data) {
                    fun d(s: String?) = s?.toDoubleOrNull()
                    val pr = Price(d(sc.prices.usd), d(sc.prices.usd_foil), d(sc.prices.usd_etched), sc.img("small"), now, mainType(sc.type_line ?: sc.card_faces?.firstOrNull()?.type_line ?: ""))
                    p["${sc.set.uppercase()}/${sc.collector_number}"] = pr
                    val nk = "n:" + keyOf(sc.name)
                    if ((p[nk]?.t ?: 0) < now) p[nk] = pr
                }
                for ((k, _) in need) if (k !in p || p[k]!!.t < now) p[k] = (p[k] ?: Price()).let { it.copy(t = now, ty = it.ty ?: "") }
                prices = p; priceMsg = null; writeLog()
                // cartas que se agregaron mientras se consultaba
                if (priceAgain) scope.launch { priceJob?.join(); if (priceAgain) refreshPrices() }
                withContext(Dispatchers.Default) { Files.write("precios.json", json.encodeToString(MapSerializer(String.serializer(), Price.serializer()), p)); Files.write("precios-ok.txt", now.toString()) }
            } catch (e: Exception) {
                priceMsg = (e.message ?: tr("No se pudo conectar con Scryfall.")) + if (prices.isNotEmpty()) tr(" Te muestro el último precio guardado.") else ""
            }
        }
    }

    /** Consulta el precio de estas cartas si no se sabe o ya tiene más de un día. Espera a tenerlos. */
    suspend fun priceAll(keys: Collection<String>, onStep: (Int, Int) -> Unit = { _, _ -> }) {
        val now = nowMs(); val need = keys.distinct().filter { k -> x.prints[k].isNullOrEmpty() && (prices["n:$k"]?.t ?: 0) < now - 86_400_000L }; var done = 0
        for (b in need.chunked(75)) {
            val got = sf.collection(b.map { k -> buildJsonObject { put("name", (oracle.info[k]?.n ?: nameOf(k)).split(" // ")[0]) } }); val m = HashMap<String, Price>()
            fun d(s: String?) = s?.toDoubleOrNull()
            for (c in got.data) m["n:" + keyOf(c.name)] = Price(d(c.prices.usd), d(c.prices.usd_foil), d(c.prices.usd_etched), c.img("small"), now, mainType(c.type_line ?: c.card_faces?.firstOrNull()?.type_line ?: ""))
            prices = prices + m; done += b.size; onStep(done, need.size)
        }
        if (need.isNotEmpty()) { val p = prices; withContext(Dispatchers.Default) { Files.write("precios.json", json.encodeToString(MapSerializer(String.serializer(), Price.serializer()), p)) } }
    }
    /** Pesos por dólar, aunque todavía no se haya consultado hoy. */
    suspend fun rateNow(): Double? = rate ?: sf.usdToMxn()?.also { rate = it; Files.write("fx.txt", it.toString()); Files.write("fx-t.txt", nowMs().toString()) }
    suspend fun purse(b: Budget): Purse = Purse(b, b.usd(if (b.mxn == null || b.mxn == 0.0) null else rateNow())) { k -> oneUsd(k) }

    /** Guarda precio e imagen de una carta que llegó por otra vía (búsqueda de ediciones). */
    fun remember(sc: SfCard) {
        fun d(s: String?) = s?.toDoubleOrNull()
        val pr = Price(d(sc.prices.usd), d(sc.prices.usd_foil), d(sc.prices.usd_etched), sc.img("small"), nowMs(), mainType(sc.type_line ?: sc.card_faces?.firstOrNull()?.type_line ?: ""))
        val nk = "n:" + keyOf(sc.name); val k = "${sc.set.uppercase()}/${sc.collector_number}"
        // de la librería llega sin precio: se conserva el que había y se pide el de hoy
        if (pr.u == null && pr.f == null && pr.e == null) { val old = prices[k]; val n = old?.copy(i = old.i ?: pr.i, ty = old.ty ?: pr.ty) ?: pr.copy(t = 0); if (n != old) prices = prices + (k to n) + (if (prices[nk]?.i == null) mapOf(nk to pr.copy(t = 0)) else emptyMap()); return }
        prices = prices + ("${sc.set.uppercase()}/${sc.collector_number}" to pr) + (if (prices[nk]?.i == null) mapOf(nk to pr) else emptyMap())
    }
}

val TYPES get() = listOf("Creature" to tr("Criaturas"), "Planeswalker" to tr("Planeswalkers"), "Battle" to tr("Batallas"), "Instant" to tr("Instantáneos"), "Sorcery" to tr("Conjuros"), "Artifact" to tr("Artefactos"), "Enchantment" to tr("Encantamientos"), "Land" to tr("Tierras"))
private val TYPE_KEYS = listOf("Creature", "Planeswalker", "Battle", "Instant", "Sorcery", "Artifact", "Enchantment", "Land")
fun mainType(line: String): String = line.split(" // ")[0].let { l -> TYPE_KEYS.firstOrNull { it in l } ?: "" }

/** Moneda en la que se muestran los precios. Sin elegir: pesos en español, dólares en otro idioma. */
object Money {
    var pick by mutableStateOf(Files.read("moneda.txt").orEmpty().trim().takeIf { it == "MXN" || it == "USD" } ?: ""); private set
    val usd get() = pick.ifEmpty { if (Lang.en) "USD" else "MXN" } == "USD"
    fun choose(v: String) { pick = v; Files.write("moneda.txt", v) }
}
fun money(v: Double): String {
    if (Money.usd && v < 100) { val c = kotlin.math.round(v * 100).toLong(); return "$" + c / 100 + "." + (c % 100).toString().padStart(2, '0') + " USD" }
    val n = kotlin.math.round(v).toLong()
    val s = n.toString().reversed().chunked(3).joinToString(",").reversed()
    return "$$s " + if (Money.usd) "USD" else "MXN"
}

fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
