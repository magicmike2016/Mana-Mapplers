package com.mazoteca.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.data.*
import kotlinx.coroutines.launch

@Composable
fun LockScreen(lock: AppLock, ask: Boolean) {
    val scope = rememberCoroutineScope()
    if (ask) LaunchedEffect(Unit) { lock.open() }
    Column(Modifier.fillMaxSize().background(Ink.bg).clickable(remember { MutableInteractionSource() }, null) {}.padding(32.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Icon(Icons.Default.Lock, null, Modifier.size(44.dp), tint = Ink.acc); Text("Mazoteca", color = Ink.ink, fontSize = 32.sp, fontWeight = FontWeight.Black)
        if (ask) { Text(tr("Está bloqueada para cuidar tu colección."), color = Ink.mut, textAlign = TextAlign.Center); Primary(tr("Desbloquear")) { scope.launch { lock.open() } } }
    }
}

@Composable
fun SecurityCard(app: AppState, lock: AppLock) {
    val scope = rememberCoroutineScope(); val uri = LocalUriHandler.current; var err by remember { mutableStateOf<String?>(null) }; val can = remember { DeviceLock.available() }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr("Seguridad"), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(tr("Bloquear con {0}", DeviceLock.kind)); Status(if (can || lock.on) tr("Se pide al abrir la app y al volver después de un minuto.") else tr("Primero pon un código en los ajustes de tu teléfono.")) }
            Switch(lock.on, { v -> err = null; scope.launch { if (!lock.switch(v)) err = tr("No se pudo comprobar que eres tú. No cambió nada.") } }, enabled = can || lock.on, colors = SwitchDefaults.colors(checkedTrackColor = Ink.acc, checkedThumbColor = Ink.onAcc))
        }
        err?.let { Status(it, Ink.hot) }
        if (app.account?.google == true) { HorizontalDivider(color = Ink.line); Text(tr("Verificación en dos pasos")); Status(tr("Tu cuenta la protege Google. Actívala ahí para que nadie entre solo con tu contraseña."))
            TextButton(onClick = { uri.openUri("https://myaccount.google.com/signinoptions/twosv") }, contentPadding = PaddingValues(0.dp)) { Text(tr("Abrir en mi cuenta de Google"), color = Ink.acc) } }
    } }
}
