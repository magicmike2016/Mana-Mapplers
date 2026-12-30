package com.mazoteca.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.data.*
import kotlinx.coroutines.launch

/** Después de una falla: pregunta antes de enviar nada. Con permiso permanente se envía sola. */
@Composable
fun CrashDialog(app: AppState) {
    val r = Crashes.pending ?: return; val scope = rememberCoroutineScope(); var see by remember { mutableStateOf(false) }
    if (Crashes.choice == Crashes.Choice.Always) { LaunchedEffect(r) { Crashes.send(app.http) }; return }
    fun send() { scope.launch { app.toast = AppState.Toast(if (Crashes.send(app.http)) tr("Gracias. El reporte se envió.") else tr("No se pudo enviar el reporte."), false) } }
    AlertDialog({ Crashes.drop() }, title = { Text(tr("La app se cerró por un error")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("¿Quieres enviar un reporte para arreglarlo? Es anónimo: lleva la versión de la app, el modelo de tu teléfono y dónde falló. No lleva tu correo, tu colección ni tus decks."))
            TextButton(onClick = { see = !see }, contentPadding = PaddingValues(0.dp)) { Text(tr(if (see) "Ocultar detalles" else "Ver qué se envía"), color = Ink.acc) }
            if (see) Text("${r.version}\n${r.device}\n${r.screen}\n${r.trace}", fontSize = 11.sp, lineHeight = 14.sp, color = Ink.mut)
        }
    }, confirmButton = { Column(horizontalAlignment = Alignment.End) { TextButton(onClick = { send() }) { Text(tr("Enviar")) }; TextButton(onClick = { Crashes.choose(Crashes.Choice.Always); send() }) { Text(tr("Enviar siempre")) } } }, dismissButton = { TextButton(onClick = { Crashes.drop() }) { Text(tr("No enviar"), color = Ink.mut) } })
}

@Composable
fun ReportsCard() {
    val uri = LocalUriHandler.current; val on = Crashes.choice == Crashes.Choice.Always
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr("Privacidad"), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(tr("Enviar reportes de fallas")); Status(tr(if (on) "Se envían solos y son anónimos." else if (Crashes.choice == Crashes.Choice.Never) "No se envía nada." else "Se te pregunta cada vez que la app falle.")) }
            Switch(on, { Crashes.choose(if (it) Crashes.Choice.Always else Crashes.Choice.Never) }, colors = SwitchDefaults.colors(checkedTrackColor = Ink.acc, checkedThumbColor = Ink.onAcc))
        }
        TextButton(onClick = { uri.openUri("https://magicmike2016.github.io/Mana-Mapplers/privacidad.html") }, contentPadding = PaddingValues(0.dp)) { Text(tr("Aviso de privacidad"), color = Ink.acc) }
        Status(tr("Mazoteca {0}", APP_VERSION))
    } }
}
