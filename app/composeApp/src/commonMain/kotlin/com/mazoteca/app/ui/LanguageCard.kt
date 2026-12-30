package com.mazoteca.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.data.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguageCard() {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr("Idioma y moneda"), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("" to tr("El del teléfono"), "es" to "Español", "en" to "English").forEach { (k, t) -> Pill(t, Lang.pick == k) { Lang.choose(k) } } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("MXN" to tr("Pesos"), "USD" to tr("Dólares")).forEach { (k, t) -> Pill(t, Money.usd == (k == "USD")) { Money.choose(k) } } }
        Status(tr("El texto de las cartas se queda en su idioma original."))
    } }
}
