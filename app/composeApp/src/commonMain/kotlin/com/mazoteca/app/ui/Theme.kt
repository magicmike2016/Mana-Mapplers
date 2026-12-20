package com.mazoteca.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

object Ink {
    val bg = Color(0xFF0A161B); val surface = Color(0xFF13252C); val line = Color(0xFF1F3A43); val chip = Color(0xFF2A4650)
    val acc = Color(0xFF5FE0C6); val onAcc = Color(0xFF062A23); val ink = Color(0xFFEAF3F5); val mut = Color(0xFF9BB2B9)
    val ok = Color(0xFF7FE3B7); val hot = Color(0xFFFF9C85); val danger = Color(0xFFE5483B)
}

@Composable
fun MazoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Ink.acc, onPrimary = Ink.onAcc, background = Ink.bg, onBackground = Ink.ink,
            surface = Ink.bg, onSurface = Ink.ink, surfaceVariant = Ink.surface, onSurfaceVariant = Ink.mut,
            surfaceContainer = Ink.surface, surfaceContainerHigh = Color(0xFF0F1F25), surfaceContainerLow = Ink.surface,
            secondaryContainer = Ink.acc.copy(alpha = .22f), onSecondaryContainer = Ink.ink, outline = Ink.chip, error = Ink.hot,
        ),
        content = content,
    )
}

val CardShape = RoundedCornerShape(6.dp)

/** Imagen de carta sin recortar; si no hay imagen, un recuadro con el nombre. */
@Composable
fun CardPic(url: String?, name: String, modifier: Modifier = Modifier, tint: Color = Color(0xFF4B5A60), dim: Boolean = false) {
    Box(modifier.aspectRatio(63f / 88f).clip(CardShape).background(Ink.surface)) {
        if (url != null) AsyncImage(url, contentDescription = name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(), alpha = if (dim) .5f else 1f)
        else Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint.copy(alpha = .9f), tint.copy(alpha = .5f)))).border(3.dp, Color(0xFF050B0E), CardShape)) {
            Text(name, Modifier.padding(6.dp).fillMaxWidth().clip(RoundedCornerShape(3.dp)).background(Color(0xEEF2EBDD)).padding(horizontal = 4.dp, vertical = 2.dp),
                color = Color(0xFF10252D), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 20.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
        trailing?.invoke()
    }
}

@Composable
fun Pill(text: String, selected: Boolean = false, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(text) }, shape = RoundedCornerShape(20.dp),
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Ink.acc, selectedLabelColor = Ink.onAcc, containerColor = Ink.surface, labelColor = Ink.ink))
}
