package com.mazoteca.app.life

import com.mazoteca.app.data.Files
import com.mazoteca.app.data.json
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** Frases para cuando alguien muere. Todas escritas para Mazoteca. */
val DEATH_LINES = listOf(
    "Se fue a la pila de descarte de la vida.", "Tapped out. Para siempre.", "Ni el Sol Ring lo salvó.",
    "Mulligan a la siguiente partida.", "Murió como vivió: con la mano llena de tierras.", "F en el chat del cementerio.",
    "Exiliado de esta mesa.", "Su plan era perfecto… para el turno 12.", "Le faltó un counterspell.", "Ya puede ir por las pizzas.",
    "Sacrificado al dios del azar.", "Fin del juego. Barájalo y vuelve.", "Se le acabaron las vidas y las excusas.",
    "Su comandante pidió cambio de jugador.", "Ahora es oficialmente el que reparte.", "Descansa en paz, en el fondo de la biblioteca.",
    "Dijo “no me ataquen, no tengo nada”. Era cierto.", "Tenía la respuesta. En la siguiente carta.", "Se quedó a una tierra de la gloria.",
    "Hizo enojar a toda la mesa en el turno 3. Mala idea.", "“Yo no soy la amenaza”: sus últimas palabras.", "Confió en una alianza. Clásico.",
    "Su deck costó más que su defensa.", "Pasó turno. A mejor vida.", "La mesa votó y perdió por unanimidad.", "Atacó con todo y se le olvidó bloquear.",
    "Leyó mal la carta. Otra vez.", "Sus criaturas mandan el pésame.", "Murió con siete cartas en la mano y cero maná.", "Ascendió a espectador profesional.",
    "Ahora puede opinar de todas las jugadas sin consecuencias.", "Lo suyo era el modo historia.", "Su último deseo: que alguien recoja sus tokens.",
    "Guardó el removal para una emergencia. Esta era.", "Se le hizo tarde para el turno siguiente.", "Fue por el combo y regresó sin vidas.",
    "Le ganó la curva de maná.", "Su cementerio tenía más vida que él.", "Que alguien le avise a su comandante.", "Perdió, pero con estilo. Bueno, perdió.",
    "Hoy no era. Mañana tampoco promete.", "Dejó la mesa como dejó sus tierras: giradas.", "El dado lo amaba. Las cartas no.",
    "Prometió venganza. La próxima semana, si hay chance.", "Se fue temprano para evitar el tráfico.", "Va a decir que fue por el shuffle.",
    "Su estrategia fue sorprender. Sí nos sorprendió.", "Bloqueó con esperanza. No tenía resistencia.", "Oficialmente en modo Netflix hasta la revancha.",
    "Quería jugar largo. La mesa no.", "Tanto proxy para esto.", "Hasta sus tokens lo superaron en número y en ánimo.", "Le quedaba un turno. Solo uno. Siempre queda uno.",
    "El héroe que nadie pidió, eliminado.", "Se despide agradeciendo a su familia y a sus fetch lands.", "Ganó experiencia. Vidas, no.",
    "Su deck ya está pidiendo cambios.", "Iba ganando, según él.", "Cayó en combate. Bueno, en el paso de daño.", "Pidió un minuto para pensar. Fue el último.",
)
val POISON_LINES = listOf(
    "Lo infectaron más que un resfriado de oficina.", "Diez venenos, cero antídotos.", "Phyrexia manda saludos.", "Se tomó en serio lo de “una gotita más”.",
    "Le proliferaron los problemas.", "Con 40 vidas y envenenado. Qué elegancia.", "Debió leer los ingredientes.", "Ahora brilla en la oscuridad.",
    "Bienvenido a la gran obra. No era opcional.", "Diez de diez. En veneno.", "Ni con limón se le quita.", "El suero llegó en el turno 11.",
)
val CMD_LINES = listOf(
    "21 golpes del mismo comandante. Eso fue personal.", "Ese comandante le traía ganas.", "Comandante: 21. Víctima: 0.", "Conoció al comandante. De cerca. Veintiuna veces.",
    "Lo mataron con la carta de la portada.", "El comandante pasó lista y lo tachó.", "Tenía vidas de sobra. No sirvieron.", "Blackjack: 21 y se acabó.",
    "Debió bloquear al jefe.", "El comandante no pidió permiso, pidió 21.", "Lo ascendieron a daño colateral.", "Subestimó al de la zona de mando.",
)

/** Saca frases al azar sin repetir ninguna hasta que salieron todas, aunque cierres la app. */
class PhraseBag(private val file: String = "frases.json") {
    private val ser = MapSerializer(String.serializer(), ListSerializer(Int.serializer()))
    private val left: MutableMap<String, List<Int>> = (Files.read(file)?.let { runCatching { json.decodeFromString(ser, it) }.getOrNull() } ?: emptyMap()).toMutableMap()
    fun next(kind: String, all: List<String>): String {
        val rest = left[kind].orEmpty().filter { it in all.indices }.ifEmpty { all.indices.shuffled() }
        left[kind] = rest.drop(1); Files.write(file, json.encodeToString(ser, left))
        return all[rest[0]]
    }
}
