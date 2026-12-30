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
import com.mazoteca.app.data.httpClient
import com.mazoteca.app.life.LifeScreen
import com.mazoteca.app.ui.*
import kotlinx.coroutines.delay

enum class Tab(val label: String, val icon: ImageVector) {
    Inicio("Inicio", Icons.Outlined.Home), Coleccion("Colección", Icons.Outlined.GridView), Decks("Decks", Icons.Outlined.Style),
    Vidas("Vidas", Icons.Outlined.FavoriteBorder), Mas("Más", Icons.Outlined.MoreHoriz)
}

/** [pr] y [img]: impresión e imagen de una carta que no tienes (álbum). */
data class CardRef(val key: String, val group: String? = null, val pr: String? = null, val img: String? = null)

/** Pantallas que se abren encima de las pestañas. */
sealed interface Route {
    data class DeckView(val id: String, val build: Boolean = false) : Route { var asked = false; var analysis: AnalysisModel? = null }
    data class DeckEdit(val id: String?) : Route
    /** [list] son las cartas de la pantalla de donde vienes, para pasar a la siguiente deslizando. */
    data class CardView(val key: String, val group: String? = null, val fromDeck: String? = null, val list: kotlin.collections.List<CardRef> = emptyList(), val start: Int = 0) : Route {
        /** Dónde vas en la lista; se conserva al ir a otra pantalla y regresar. */
        var at: Int = start
    }
    data class AddCard(val name: String = "", val editId: String? = null) : Route
    data object Import : Route
    data object Prices : Route
    data object History : Route
    data class Scan(val deck: String? = null) : Route
    data class List(val kind: String) : Route
    data class DeckAdd(val id: String) : Route
    data class CommanderPick(val id: String) : Route
    data class DeckIdeas(val id: String) : Route { var model: IdeasModel? = null }
    /** Análisis de una lista que aún no guardas; el de tus decks es una pestaña del deck. */
    data class Analysis(val p: Proposal) : Route { var model: AnalysisModel? = null }
    data class View(val p: Proposal) : Route
    data object Ideas : Route
    data object SimPick : Route
    data class Simulate(val id: String) : Route { var model: SimModel? = null }
    data object Build : Route
    data class TopFor(val card: String) : Route { var rows: kotlin.collections.List<TopRow>? = null }
    data class Album(val code: String) : Route { var model: AlbumModel? = null }
    data class Rename(val key: String) : Route
}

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
    val lock = remember { AppLock() }
    OnResume { lock.back(); app.sync.soon(); app.refreshPrices() }
    OnLeave({ lock.away() }) { lock.stopped() }
    LaunchedEffect(Unit) { if (Vault.rescued) { Vault.rescued = false; app.toast = AppState.Toast("El archivo de tu colección estaba dañado. Recuperé la última copia buena.", false) } }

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
        ConflictDialog(app)
        val top = stack.lastOrNull()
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
                if (top == null && !app.selecting && tab in setOf(Tab.Inicio, Tab.Coleccion, Tab.Decks)) ExtendedFloatingActionButton(onClick = { go(Route.Scan()) }, containerColor = Ink.acc, contentColor = Ink.onAcc, icon = { Icon(Icons.Default.PhotoCamera, "Escanear cartas") }, text = { Text("Escanear") })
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
                    Route.Ideas -> IdeasScreen(app, nav)
                    Route.Build -> BuildScreen(app, nav)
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
/** Cuando deja de estar al frente ([pause]) y cuando ya no se ve ([stop]). */
@Composable expect fun OnLeave(pause: () -> Unit, stop: () -> Unit)
