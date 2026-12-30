package com.mazoteca.app.data

/* Nombres de idiomas, estados y acabados, con los códigos que usa Scryfall. */
val LANGS get() = listOf("en" to tr("Inglés"), "es" to tr("Español"), "ja" to tr("Japonés"), "fr" to tr("Francés"), "de" to tr("Alemán"), "it" to tr("Italiano"), "pt" to tr("Portugués"), "ko" to tr("Coreano"), "ru" to tr("Ruso"), "zhs" to tr("Chino simpl."), "zht" to tr("Chino trad."))
val CONDS get() = listOf("NM" to tr("Casi nueva"), "LP" to tr("Poco jugada"), "MP" to tr("Jugada"), "HP" to tr("Muy jugada"), "DMG" to tr("Dañada"))
val FINISH = mapOf("nonfoil" to "Normal", "foil" to "Foil", "etched" to "Etched", "" to "Normal")
fun langName(c: String) = LANGS.firstOrNull { it.first == c }?.second ?: c
