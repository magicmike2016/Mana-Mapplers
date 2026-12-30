package com.mazoteca.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazoteca.app.data.*

private fun count(s: Store) = tr("{0} y {1}", plural(s.cards.values.sumOf { it.q }, tr("carta"), tr("cartas")), plural(s.decks.size, tr("deck"), tr("decks")))

@Composable
fun WelcomeScreen(app: AppState) {
    var err by remember { mutableStateOf<String?>(null) }
    val busy = app.sync.busy
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Mazoteca", fontSize = 40.sp, fontWeight = FontWeight.Black)
        Text(tr("Tu colección y tus decks de Magic"), color = Ink.mut, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Primary(if (busy) tr("Entrando…") else tr("Entrar con Google"), Modifier.fillMaxWidth(), !busy) { err = null; app.sync.login { err = it } }
        Text(tr("Se guarda en tu propio Google Drive, en una carpeta privada. Verás lo mismo en la web y en tus otros teléfonos."), color = Ink.mut, fontSize = 13.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Secondary(tr("Usar sin cuenta"), Modifier.fillMaxWidth()) { app.sync.local() }
        Text(tr("Se guarda solo en este teléfono. Si borras la app, se pierde. Puedes entrar con Google después."), color = Ink.mut, fontSize = 13.sp, textAlign = TextAlign.Center)
        err?.let { Text(it, color = Ink.hot, textAlign = TextAlign.Center) }
        if (!app.store.isEmpty()) Text(tr("Ya tienes {0} en este teléfono. Se conservan con cualquiera de las dos opciones.", count(app.store)), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun AccountCard(app: AppState) {
    val a = app.account ?: return; val s = app.sync
    var ask by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Ink.surface, contentColor = Ink.ink)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (a.google) a.email.ifEmpty { tr("Tu cuenta de Google") } else tr("Sin cuenta"), fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Status(s.status, if (s.error != null || s.needLogin) Ink.hot else if (a.google && !s.meta.dirty && !s.busy) Ink.ok else Ink.mut)
            err?.let { Text(it, color = Ink.hot) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!a.google || s.needLogin) Primary(tr("Entrar con Google"), enabled = !s.busy) { err = null; s.login { err = it } }
                else Secondary(tr("Guardar ahora")) { s.soon() }
                if (a.google) TextButton(onClick = { ask = true }) { Text(tr("Cerrar sesión"), color = Ink.hot) }
            }
        }
    }
    if (ask) AlertDialog({ ask = false }, title = { Text(tr("¿Cerrar sesión?")) },
        text = { Text(if (s.meta.dirty) tr("Hay cambios que todavía no suben a tu Drive. Se quedan en este teléfono y se subirán cuando vuelvas a entrar con esta cuenta.") else tr("Tu colección sigue en tu Google Drive.")) },
        confirmButton = { TextButton(onClick = { ask = false; s.logout() }) { Text(tr("Cerrar sesión"), color = Ink.hot) } }, dismissButton = { TextButton(onClick = { ask = false }) { Text(tr("Cancelar")) } })
}

/** Este teléfono y Drive tienen colecciones distintas: la persona elige y la otra se guarda en Respaldo. */
@Composable
fun ConflictDialog(app: AppState) {
    val c = app.sync.conflict ?: return
    AlertDialog({}, title = { Text(tr("¿Cuál colección conservamos?")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("La de este teléfono y la de tu Google Drive son distintas. La que no elijas se guarda en Más → Importar y respaldo, por si la necesitas."))
            Text("Google Drive: ${count(c.remote)}", fontWeight = FontWeight.Bold)
            Status(tr("Guardada el {0}", c.time.take(10)))
            Text(tr("Este teléfono: {0}", count(app.store)), fontWeight = FontWeight.Bold)
        }
    }, confirmButton = { TextButton(onClick = { app.sync.resolve(true) }) { Text(tr("Usar la de Drive")) } }, dismissButton = { TextButton(onClick = { app.sync.resolve(false) }) { Text(tr("Usar la de aquí")) } })
}
