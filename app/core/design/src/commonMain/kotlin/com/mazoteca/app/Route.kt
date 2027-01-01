package com.mazoteca.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.mazoteca.app.data.*

enum class Tab(private val es: String, val icon: ImageVector) {
    Inicio("Inicio", Icons.Outlined.Home), Coleccion("Colección", Icons.Outlined.GridView), Decks("Decks", Icons.Outlined.Style),
    Vidas("Vidas", Icons.Outlined.FavoriteBorder), Mas("Más", Icons.Outlined.MoreHoriz);

    val label get() = tr(es)
}

/** [pr] y [img]: impresión e imagen de una carta que no tienes (álbum). */
data class CardRef(val key: String, val group: String? = null, val pr: String? = null, val img: String? = null)

/** Pantallas que se abren encima de las pestañas. */
sealed interface Route {
    data class DeckView(val id: String, val build: Boolean = false) : Route { var asked = false; var analysis: Any? = null }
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
    data class DeckIdeas(val id: String) : Route { var model: Any? = null }
    /** Análisis de una lista que aún no guardas; el de tus decks es una pestaña del deck. */
    data class Analysis(val p: Proposal) : Route { var model: Any? = null }
    data class View(val p: Proposal) : Route
    data object Ideas : Route
    data object SimPick : Route
    data class Simulate(val id: String) : Route { var model: Any? = null }
    /** [cmd]: comandante ya elegido, al venir de una idea. */
    data class Build(val cmd: String = "") : Route
    data class AutoSim(val id: String) : Route { var model: Any? = null }
    data class TopFor(val card: String) : Route { var rows: kotlin.collections.List<TopRow>? = null }
    data class Album(val code: String) : Route { var model: Any? = null }
    data class Rename(val key: String) : Route
}

/** Cómo pasa una pantalla a otra. Las partes de la app no se conocen entre sí: solo conocen las rutas. */
class Nav(val go: (Route) -> Unit, val back: () -> Unit, val tab: (Tab) -> Unit)

@Composable expect fun PlatformBack(enabled: Boolean, onBack: () -> Unit)

/** Cada vez que la app se abre o vuelve al frente. */
@Composable expect fun OnResume(f: () -> Unit)
/** Cuando deja de estar al frente ([pause]) y cuando ya no se ve ([stop]). */
@Composable expect fun OnLeave(pause: () -> Unit, stop: () -> Unit)
