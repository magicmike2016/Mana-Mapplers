package com.mazoteca.app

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
import com.mazoteca.app.data.AppState
import com.mazoteca.app.data.httpClient
import com.mazoteca.app.life.LifeScreen
import com.mazoteca.app.ui.*
import kotlinx.coroutines.delay

enum class Tab(val label: String, val icon: ImageVector) {
    Inicio("Inicio", Icons.Outlined.Home), Coleccion("Colección", Icons.Outlined.GridView), Decks("Decks", Icons.Outlined.Style),
    Vidas("Vidas", Icons.Outlined.FavoriteBorder), Mas("Más", Icons.Outlined.MoreHoriz)
}

data class CardRef(val key: String, val group: String? = null)

/** Pantallas que se abren encima de las pestañas. */
sealed interface Route {
    data class DeckView(val id: String) : Route
    data class DeckEdit(val id: String?) : Route
    /** [list] son las cartas de la pantalla de donde vienes, para pasar a la siguiente deslizando. */
    data class CardView(val key: String, val group: String? = null, val fromDeck: String? = null, val list: kotlin.collections.List<CardRef> = emptyList(), val start: Int = 0) : Route {
        /** Dónde vas en la lista; se conserva al ir a otra pantalla y regresar. */
        var at: Int = start
    }
    data class AddCard(val name: String = "", val editId: String? = null) : Route
    data object Import : Route
    data class Scan(val deck: String? = null) : Route
    data class List(val kind: String) : Route
    data class DeckAdd(val id: String) : Route
}

@Composable
fun App() {
    val http = remember { httpClient() }
    setSingletonImageLoaderFactory { ctx -> ImageLoader.Builder(ctx).components { add(KtorNetworkFetcherFactory(http)) }.build() }
    val scope = rememberCoroutineScope()
    val app = remember { AppState(scope, http) }
    var tab by remember { mutableStateOf(Tab.Inicio) }
    val stack = remember { mutableStateListOf<Route>() }
    LaunchedEffect(Unit) { app.refreshPrices() }
    // al abrir o volver a la app se revisa si hay cambios hechos en otro lado
    OnResume { app.sync.soon() }
    LaunchedEffect(app.account?.id, app.account?.kind) { stack.clear(); if (app.account == null) tab = Tab.Inicio }

    fun go(r: Route) { stack.add(r) }
    fun back() { if (stack.isNotEmpty()) stack.removeAt(stack.size - 1) }
    val nav = Nav(::go, ::back) { stack.clear(); tab = it }

    PlatformBack(enabled = stack.isNotEmpty()) { back() }

    MazoTheme {
        if (app.account == null) { Surface(color = Ink.bg, contentColor = Ink.ink, modifier = Modifier.fillMaxSize()) { Box(Modifier.safeDrawingPadding()) { WelcomeScreen(app) } }; return@MazoTheme }
        ConflictDialog(app)
        val top = stack.lastOrNull()
        Scaffold(
            containerColor = Ink.bg,
            bottomBar = {
                if (top == null && tab != Tab.Vidas) NavigationBar(containerColor = Ink.bg, tonalElevation = 0.dp) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(selected = tab == t, onClick = { tab = t }, icon = { Icon(t.icon, null) }, label = { Text(t.label) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = Ink.acc, selectedTextColor = Ink.acc, indicatorColor = Ink.acc.copy(alpha = .15f), unselectedIconColor = Ink.mut, unselectedTextColor = Ink.mut))
                    }
                }
            },
            floatingActionButton = {
                if (top == null && tab in setOf(Tab.Inicio, Tab.Coleccion, Tab.Decks)) ExtendedFloatingActionButton(onClick = { go(Route.Scan()) }, containerColor = Ink.acc, contentColor = Ink.onAcc, icon = { Icon(Icons.Default.PhotoCamera, "Escanear cartas") }, text = { Text("Escanear") })
            },
            snackbarHost = { ToastHost(app) },
        ) { pad ->
            Box(Modifier.fillMaxSize().padding(if (tab == Tab.Vidas && top == null) PaddingValues(0.dp) else pad)) {
                when (top) {
                    null -> when (tab) {
                        Tab.Inicio -> HomeScreen(app, nav)
                        Tab.Coleccion -> CollectionScreen(app, nav)
                        Tab.Decks -> DecksScreen(app, nav)
                        Tab.Vidas -> LifeScreen(app, onExit = { tab = Tab.Inicio })
                        Tab.Mas -> MoreScreen(app, nav)
                    }
                    is Route.DeckView -> DeckScreen(app, nav, top.id)
                    is Route.DeckAdd -> DeckAddScreen(app, nav, top.id)
                    is Route.DeckEdit -> DeckEditScreen(app, nav, top.id)
                    is Route.CardView -> CardScreen(app, nav, top)
                    is Route.AddCard -> AddCardScreen(app, nav, top)
                    Route.Import -> ImportScreen(app, nav)
                    is Route.Scan -> com.mazoteca.app.scan.ScanScreen(app, nav, top.deck)
                    is Route.List -> ListScreen(app, nav, top.kind)
                }
            }
        }
    }
}

class Nav(val go: (Route) -> Unit, val back: () -> Unit, val tab: (Tab) -> Unit)

@Composable
private fun ToastHost(app: AppState) {
    val t = app.toast
    LaunchedEffect(t?.id) { if (t != null) { delay(if (t.canUndo) 7000 else 3500); if (app.toast?.id == t.id) app.toast = null } }
    AnimatedVisibility(t != null) {
        if (t != null) Snackbar(
            modifier = Modifier.padding(12.dp), containerColor = Ink.ink, contentColor = Ink.bg,
            action = if (t.canUndo) ({ TextButton(onClick = { app.undoLast() }) { Text("Deshacer", color = Ink.bg) } }) else null,
        ) { Text(t.text) }
    }
}

@Composable expect fun PlatformBack(enabled: Boolean, onBack: () -> Unit)

/** Cada vez que la app se abre o vuelve al frente. */
@Composable expect fun OnResume(f: () -> Unit)
