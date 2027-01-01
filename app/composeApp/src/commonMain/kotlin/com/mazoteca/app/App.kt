package com.mazoteca.app

import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.ktor3.KtorNetworkFetcherFactory
import com.mazoteca.app.data.*
import com.mazoteca.app.scan.library
import com.mazoteca.app.data.httpClient
import com.mazoteca.app.life.LifeScreen
import com.mazoteca.app.ui.*
import kotlinx.coroutines.delay


@Composable
fun App() {
    val http = remember { httpClient() }
    setSingletonImageLoaderFactory { ctx -> ImageLoader.Builder(ctx).components { add(KtorNetworkFetcherFactory(http)) }.build() }
    val scope = rememberCoroutineScope()
    val app = remember { AppState(scope, http) }
    var tab by remember { mutableStateOf(Tab.Inicio) }
    val stack = remember { mutableStateListOf<Route>() }
    LaunchedEffect(Unit) { app.refreshPrices(); delay(4000); if (app.library.info != null) app.library.check() }
    // al abrir o volver a la app se revisa si hay cambios hechos en otro lado
    val lock = remember { Crashes.start(); AppLock() }
    OnResume { lock.back(); app.sync.soon(); app.refreshPrices() }
    OnLeave({ lock.away() }) { lock.stopped() }
    LaunchedEffect(Unit) { if (Vault.rescued) { Vault.rescued = false; app.toast = AppState.Toast(tr("El archivo de tu colección estaba dañado. Recuperé la última copia buena."), false) } }

    // cada pantalla recuerda su búsqueda y hasta dónde bajaste mientras siga abierta
    val holder = rememberSaveableStateHolder(); val ids = remember { mutableStateListOf<Int>() }; val seq = remember { intArrayOf(0) }
    fun go(r: Route) { app.selecting = false; ids.add(++seq[0]); stack.add(r) }
    fun back() { if (stack.isNotEmpty()) { app.selecting = false; stack.removeAt(stack.size - 1); holder.removeState("r" + ids.removeAt(ids.size - 1)) } }
    fun clear() { stack.clear(); ids.forEach { holder.removeState("r$it") }; ids.clear() }
    LaunchedEffect(app.account?.id, app.account?.kind) { clear(); if (app.account == null) tab = Tab.Inicio }
    val nav = Nav(::go, ::back) { clear(); tab = it }

    // en Android, atrás cierra la pantalla de encima; en una pestaña regresa a Inicio, y solo en Inicio sale de la app
    PlatformBack(enabled = stack.isNotEmpty() || (tab != Tab.Inicio && app.account != null)) { if (stack.isNotEmpty()) back() else { app.selecting = false; tab = Tab.Inicio } }

    MazoTheme {
        if (lock.locked) { LockScreen(lock, true); return@MazoTheme }
        if (app.account == null) { Surface(color = Ink.bg, contentColor = Ink.ink, modifier = Modifier.fillMaxSize()) { Box(Modifier.safeDrawingPadding().hidesKeyboard()) { WelcomeScreen(app) } }; return@MazoTheme }
        ConflictDialog(app); CrashDialog(app)
        val top = stack.lastOrNull(); SideEffect { Crashes.screen = top?.let { it::class.simpleName } ?: tab.name }
        Box(Modifier.fillMaxSize()) { Scaffold(
            containerColor = Ink.bg,
            bottomBar = {
                if (top == null && tab != Tab.Vidas) NavigationBar(containerColor = Ink.bg, tonalElevation = 0.dp) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(selected = tab == t, onClick = { app.selecting = false; tab = t }, icon = { Icon(t.icon, null) }, label = { Text(t.label) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = Ink.acc, selectedTextColor = Ink.acc, indicatorColor = Ink.acc.copy(alpha = .15f), unselectedIconColor = Ink.mut, unselectedTextColor = Ink.mut))
                    }
                }
            },
            floatingActionButton = {
                if (top == null && !app.selecting && tab in setOf(Tab.Inicio, Tab.Coleccion, Tab.Decks)) ExtendedFloatingActionButton(onClick = { go(Route.Scan()) }, containerColor = Ink.acc, contentColor = Ink.onAcc, icon = { Icon(Icons.Default.PhotoCamera, tr("Escanear cartas")) }, text = { Text(tr("Escanear")) })
            },
            snackbarHost = { ToastHost(app) },
        ) { pad ->
            Box(Modifier.fillMaxSize().padding(if (tab == Tab.Vidas && top == null) PaddingValues(0.dp) else pad).hidesKeyboard()) {
                holder.SaveableStateProvider(if (top == null) "t$tab" else "r" + ids.last()) { when (top) {
                    null -> when (tab) {
                        Tab.Inicio -> HomeScreen(app, nav)
                        Tab.Coleccion -> CollectionScreen(app, nav)
                        Tab.Decks -> DecksScreen(app, nav)
                        Tab.Vidas -> LifeScreen(app, onHistory = { go(Route.History) }, onExit = { tab = Tab.Inicio })
                        Tab.Mas -> MoreScreen(app, nav, lock)
                    }
                    is Route.DeckView -> DeckScreen(app, nav, top)
                    is Route.CommanderPick -> CommanderPickScreen(app, nav, top.id)
                    is Route.DeckIdeas -> DeckIdeasScreen(app, nav, top)
                    is Route.Analysis -> AnalysisScreen(app, nav, top)
                    is Route.View -> ProposalScreen(app, nav, top.p)
                    Route.SimPick -> SimPickScreen(app, nav)
                    is Route.Simulate -> SimScreen(app, nav, top)
                    is Route.AutoSim -> AutoSimScreen(app, nav, top)
                    Route.Ideas -> IdeasScreen(app, nav)
                    is Route.Build -> BuildScreen(app, nav, top.cmd)
                    is Route.TopFor -> TopForScreen(app, nav, top)
                    is Route.Album -> AlbumScreen(app, nav, top)
                    is Route.Rename -> RenameScreen(app, nav, top.key)
                    is Route.DeckAdd -> DeckAddScreen(app, nav, top.id)
                    is Route.DeckEdit -> DeckEditScreen(app, nav, top.id)
                    is Route.CardView -> CardScreen(app, nav, top)
                    is Route.AddCard -> AddCardScreen(app, nav, top)
                    Route.Import -> ImportScreen(app, nav)
                    Route.Prices -> PricesScreen(app, nav)
                    Route.History -> com.mazoteca.app.life.MatchesScreen(nav)
                    is Route.Scan -> com.mazoteca.app.scan.ScanScreen(app, nav, top.deck)
                    is Route.List -> ListScreen(app, nav, top.kind)
                } }
            }
        }
            if (lock.covered) LockScreen(lock, false) }
    }
}


@Composable
private fun ToastHost(app: AppState) {
    val t = app.toast
    LaunchedEffect(t?.id) { if (t != null) { delay(if (t.canUndo) 7000 else 3500); if (app.toast?.id == t.id) app.toast = null } }
    AnimatedVisibility(t != null) {
        if (t != null) Snackbar(
            modifier = Modifier.padding(12.dp), containerColor = Ink.ink, contentColor = Ink.bg,
            action = if (t.canUndo) ({ TextButton(onClick = { app.undoLast() }) { Text(tr("Deshacer"), color = Ink.bg) } }) else null,
        ) { Text(t.text) }
    }
}
