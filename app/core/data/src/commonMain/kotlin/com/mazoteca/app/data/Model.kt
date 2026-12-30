package com.mazoteca.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Misma forma que usa la web (respaldo y archivo de Google Drive): {app, v, cards, decks}. */
@Serializable
data class Card(
    val n: String,
    val s: String = "",
    val sn: String = "",
    val c: String = "",
    val f: String = "",
    val q: Int = 1,
    val lang: String? = null,
    val cond: String? = null,
)

@Serializable
data class DeckCard(val n: String, val q: Int = 1, val s: String = "")

@Serializable
data class Deck(
    val id: String,
    val name: String,
    val fmt: String = "Commander",
    val col: Int = 0,
    val cards: List<DeckCard> = emptyList(),
    val alloc: Map<String, Int> = emptyMap(),
    val built: Boolean = false,
)

@Serializable
data class Store(
    val app: String = "mazoteca",
    val v: Int = 1,
    val cards: Map<String, Card> = emptyMap(),
    val decks: Map<String, Deck> = emptyMap(),
)

val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false; isLenient = true }

private val accents = Regex("\\p{Mn}+")
private val ws = Regex("\\s+")
private val faces = Regex("\\s+/{1,2}\\s+")

/** Igual que key() de la web: sin acentos, minúsculas, solo la primera cara. */
fun keyOf(name: String): String {
    // casi todos los nombres son letras simples: se ahorra la parte lenta
    var plain = true; for (i in name.indices) { val c = name[i]; if (c.code !in 32..126 || c == '`' || c == '/' || (c == ' ' && i > 0 && name[i - 1] == ' ')) { plain = false; break } }
    if (plain) return name.lowercase().trim()
    val s = normalizeNfd(name).replace(accents, "").lowercase().replace('’', '\'').replace('‘', '\'').replace('`', '\'')
    return s.split(faces)[0].replace(ws, " ").trim()
}

val BASIC = setOf("plains", "island", "swamp", "mountain", "forest", "wastes", "llanura", "isla", "pantano", "montana", "bosque")

val DECK_COLORS = listOf(0xFFA63A2B, 0xFF1F6F8B, 0xFF7A4A1E, 0xFF3D4F8A, 0xFF8A2F5C, 0xFF4B5A60, 0xFF8A6200, 0xFF2F6B4F)
val FORMATS = listOf("Commander", "Standard", "Pioneer", "Modern", "Legacy", "Pauper", "Otro")

fun cardId(c: Card): String {
    val s = c.s.uppercase()
    val ex = if ((c.lang != null && c.lang != "en") || (c.cond != null && c.cond != "NM")) "|${c.lang ?: "en"}|${c.cond ?: "NM"}" else ""
    return listOf(keyOf(c.n), s, c.c, c.f).joinToString("|") + ex
}

fun newId(): String = kotlin.random.Random.nextLong(0, Long.MAX_VALUE).toString(36).take(9)

expect fun normalizeNfd(s: String): String
