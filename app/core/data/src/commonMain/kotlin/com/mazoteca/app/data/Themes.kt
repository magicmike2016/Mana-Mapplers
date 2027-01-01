package com.mazoteca.app.data

/**
 * De qué trata una carta, leyendo su texto: fichas, cementerio, Goblins… Con esto se sabe qué cartas se ayudan entre sí,
 * sin depender solo de qué tan populares son. [w] es qué tan distintivo es el tema y [q] cómo buscarlo en Scryfall.
 */
class Theme(val id: String, private val es: String, val w: Double, val q: String, pat: String) { val re = Regex(pat); val label get() = tr(es) }
private val THEMES = listOf(
    Theme("tokens", "fichas", .7, "o:/create .* creature token/", "create [^.]*creature token|tokens you control|for each token|one or more tokens"),
    Theme("counters", "contadores +1/+1", .9, "o:\"+1/+1 counter\"", "\\+1/\\+1 counters?|proliferate"),
    Theme("grave", "cementerio", .8, "o:\"from your graveyard\"", "from your graveyard|cards? in your graveyard|\\bmills?\\b|surveil|flashback|\\bescape\\b|dredge|threshold|delirium|undergrowth|reanimate"),
    Theme("sac", "sacrificio", .8, "o:/sacrifice (a|another)/", "sacrifice (a|an|another|one or more|x|two)\\b(?! land)[^.:]*(creature|permanent|artifact|token|treasure)|whenever [^.]*\\bdies|whenever you sacrifice"),
    Theme("life", "ganar vida", .9, "o:\"gain life\"", "whenever you gain life|you gain [^.]*life|lifelink|if you gained life"),
    Theme("drain", "drenar y dañar a todos", .7, "o:\"each opponent loses\"", "each opponent loses|damage to each opponent|deals? [^.]*damage to each (opponent|player)|opponents? lose"),
    Theme("artifacts", "artefactos", .9, "o:\"artifact you control\"", "artifacts? you control|whenever [^.]*artifact|affinity for artifacts|metalcraft|improvise|artifact (spells?|cards?)|\\btreasures? you control|for each artifact|historic"),
    Theme("ench", "encantamientos", 1.0, "o:\"enchantment you control\"", "enchantments? you control|whenever [^.]*enchantment|constellation|enchantment (spells?|cards?)|for each enchantment|eerie"),
    Theme("spells", "instantáneos y conjuros", 1.0, "o:\"instant or sorcery\"", "instant (or|and|and/or) sorcery|magecraft|prowess|noncreature spell|\\bstorm\\b|copy target (instant|sorcery|spell)"),
    Theme("equip", "equipo", 1.1, "(t:equipment or o:equipped)", "equipped creature|\\bequipment\\b|\\bequip\\b"),
    Theme("auras", "auras", 1.1, "(t:aura or o:\"Aura you control\")", "enchanted creature|\\baura(s)?\\b"),
    Theme("lands", "tierras", 1.0, "(o:landfall or o:\"additional land\")", "landfall|whenever a land[^.]*enters|additional lands?|lands? cards? from your graveyard|whenever you play a land|lands you control (are|become)"),
    Theme("draw", "robar cartas", .8, "o:\"whenever you draw\"", "whenever you draw|draw your second card|each player draws|whenever [^.]*draws a card|no maximum hand size|cards in your hand"),
    Theme("discard", "descarte", .9, "o:discard", "whenever [^.]*discards?|each (opponent|player) discards|madness|target (player|opponent) discards"),
    Theme("blink", "entrar y salir de la mesa", .9, "o:/exile .* return .* to the battlefield/", "exile [^.]*(creature|permanent)s? you (control|own)[^\\n]*return|whenever another [^.]*creature[^.]*enters|whenever a (nontoken )?creature[^.]*enters|creatures? entering[^.]*cause|return [^.]*you control to (its|their) owner's hand"),
    Theme("attack", "atacar", .6, "o:\"whenever you attack\"", "whenever [^.]*attacks?|additional combat|attacking creatures?|creatures you control (get|gain|have) [^.]*(haste|trample|double strike)"),
    Theme("hit", "daño de combate", .8, "o:\"deals combat damage to a player\"", "deals combat damage to (a|one or more) (player|opponent)s?|can't be blocked"),
    Theme("exilecast", "jugar desde el exilio", 1.0, "o:/exile the top .* (play|cast)/", "exile the top [^\\n]*(play|cast)|cast [^.]*from exile|from anywhere other than your hand|cascade|discover \\d|foretell|plot\\b"),
    Theme("top", "la parte de arriba del mazo", .9, "o:\"top card of your library\"", "top card of your library|scry \\d"),
    Theme("steal", "robar lo ajeno", 1.1, "o:\"gain control of\"", "gain control of|you don't own|don't control but own|card an opponent owns"),
    Theme("politic", "provocar y pactar", 1.0, "(o:goad or o:monarch)", "\\bgoad|monarch|\\bvotes?\\b|each other player|initiative"),
    Theme("poison", "veneno", 1.3, "(o:toxic or o:infect or o:\"poison counter\")", "\\btoxic|infect\\b|poison counters?|corrupted"),
    Theme("energy", "energía", 1.3, "o:{E}", "\\{e\\}"),
    Theme("big", "criaturas enormes", .9, "o:/power (4|5) or greater/", "power (4|5|6|7) or greater|greatest power|equal to (its|that creature's|their) power|total power"),
    Theme("small", "criaturas pequeñas", 1.0, "o:/power (1|2) or less/", "power (1|2) or less|power or toughness 1 or less"),
    Theme("defend", "resistencia y defensores", 1.2, "(o:defender or o:toughness)", "defender|assigns combat damage equal to its toughness|greatest toughness|equal to (its|their) toughness"),
    Theme("fly", "voladoras", .9, "o:\"creatures with flying\"", "creatures? (you control )?with flying"),
    Theme("legends", "legendarias", 1.0, "o:/legendary (creature|permanent|spell)/", "legendary (creatures?|permanents?|spells?|cards?)|historic"),
    Theme("walkers", "planeswalkers", 1.2, "(o:planeswalkers or o:loyalty)", "planeswalkers? you control|loyalty (ability|abilities|counter)|planeswalker spell"),
    Theme("vehicles", "vehículos", 1.2, "(t:vehicle or o:vehicle)", "\\bvehicles?\\b|\\bcrews?\\b|\\bpilot"),
    Theme("tap", "girar y enderezar", .9, "o:/untap (target|all|another)/", "untap (target|all|another|up to|each)|becomes tapped|whenever you tap"),
    Theme("copy", "copias", .9, "o:\"token that's a copy\"", "that's a copy of|becomes a copy of|copy of (target|another|a)"),
    Theme("x", "hechizos con X", 1.1, "o:{X}", "spells? with \\{x\\}|\\{x\\} in (its|their)"),
    Theme("dice", "dados y monedas", 1.3, "(o:\"roll a\" or o:\"flip a coin\")", "roll (a|one or more|two|that)|flip (a|two|one or more) coins?"),
    Theme("clue", "pistas, comida y sangre", 1.0, "(o:clue or o:food or o:blood)", "\\b(clue|food|blood|map) tokens?|investigate|sacrifice (a|three) (clue|food|blood)"),
    Theme("down", "cartas boca abajo", 1.3, "(o:\"face down\" or o:morph or o:disguise)", "face[- ]down|\\bmorph|megamorph|disguise|\\bcloak|manifest|turned face up"),
    Theme("time", "contadores de tiempo", 1.3, "(o:suspend or o:\"time counter\")", "\\bsuspend|time counters?|time travel|vanishing"),
    Theme("kind", "un tipo de criatura", .4, "o:\"chosen type\"", "creatures? (of )?(the|that) chosen type|creature type of your choice|share a creature type|choose a creature type|shares? (a|at least one) creature type"),
)
private val BY = THEMES.associateBy { it.id }

fun themeIds() = THEMES.map { it.id }

private const val TYPES_ES = "Advisor=Consejero,Ally=Aliado,Angel=Ángel,Ape=Simio,Archer=Arquero,Artificer=Artífice,Assassin=Asesino,Avatar=Avatar,Barbarian=Bárbaro,Bard=Bardo,Bat=Murciélago,Bear=Oso,Beast=Bestia,Berserker=Berserker,Bird=Ave,Boar=Jabalí,Cat=Felino,Centaur=Centauro,Cephalid=Cefálido,Cleric=Clérigo,Construct=Constructo,Crab=Cangrejo,Crocodile=Cocodrilo,Dalek=Dalek,Demon=Demonio,Detective=Detective,Devil=Diablo,Dinosaur=Dinosaurio,Djinn=Djinn,Doctor=Doctor,Dog=Perro,Dragon=Dragón,Drake=Draco,Druid=Druida,Dryad=Dríada,Dwarf=Enano,Eldrazi=Eldrazi,Elemental=Elemental,Elephant=Elefante,Elf=Elfo,Elk=Alce,Faerie=Hada,Fish=Pez,Fox=Zorro,Frog=Rana,Fungus=Hongo,Gargoyle=Gárgola,Giant=Gigante,Gnome=Gnomo,Goat=Cabra,God=Dios,Goblin=Goblin,Golem=Gólem,Gorgon=Gorgona,Griffin=Grifo,Halfling=Mediano,Hero=Héroe,Horror=Horror,Horse=Caballo,Human=Humano,Hydra=Hidra,Illusion=Ilusión,Imp=Diablillo,Insect=Insecto,Jellyfish=Medusa,Kavu=Kavu,Kithkin=Kithkin,Knight=Caballero,Kobold=Kobold,Kor=Kor,Kraken=Kraken,Leviathan=Leviatán,Lizard=Lagarto,Merfolk=Tritón,Minotaur=Minotauro,Monk=Monje,Moonfolk=Selenita,Mouse=Ratón,Mutant=Mutante,Myr=Myr,Necron=Necrón,Nightmare=Pesadilla,Ninja=Ninja,Noble=Noble,Octopus=Pulpo,Ogre=Ogro,Ooze=Cieno,Orc=Orco,Otter=Nutria,Peasant=Campesino,Pegasus=Pegaso,Performer=Artista,Phoenix=Fénix,Phyrexian=Pirexiano,Pilot=Piloto,Pirate=Pirata,Plant=Planta,Rabbit=Conejo,Raccoon=Mapache,Ranger=Explorador de bosque,Rat=Rata,Rebel=Rebelde,Robot=Robot,Rogue=Bribón,Salamander=Salamandra,Samurai=Samurái,Saproling=Saprolín,Satyr=Sátiro,Scarecrow=Espantapájaros,Scientist=Científico,Scout=Explorador,Serpent=Sierpe,Shade=Sombra,Shaman=Chamán,Shapeshifter=Cambiaformas,Shark=Tiburón,Skeleton=Esqueleto,Sliver=Fragmentado,Snake=Serpiente,Soldier=Soldado,Specter=Espectro,Sphinx=Esfinge,Spider=Araña,Spirit=Espíritu,Squid=Calamar,Squirrel=Ardilla,Symbiote=Simbionte,Thopter=Tóptero,Thrull=Thrull,Tiefling=Tiefling,Treefolk=Ent,Troll=Trol,Turtle=Tortuga,Unicorn=Unicornio,Vampire=Vampiro,Vedalken=Vedalken,Villain=Villano,Wall=Muro,Warlock=Brujo,Warrior=Guerrero,Weird=Extraño,Werewolf=Hombre lobo,Whale=Ballena,Wizard=Hechicero,Wolf=Lobo,Worm=Gusano,Wraith=Ánima,Wurm=Sierpe gigante,Yeti=Yeti,Zombie=Zombie"
private val KINDS: Map<String, String> = TYPES_ES.split(',').associate { it.substringBefore('=') to it.substringAfter('=') }
/** Subtipos que no son criaturas: sirven para buscar, no cuentan como tribu. */
private val OTHERS = mapOf("Equipment" to "Equipo", "Aura" to "Aura", "Vehicle" to "Vehículo", "Saga" to "Saga", "Treasure" to "Tesoro", "Food" to "Comida", "Clue" to "Pista", "Curse" to "Maldición", "Shrine" to "Santuario", "Class" to "Clase", "Room" to "Habitación", "Adventure" to "Aventura", "Arcane" to "Arcano", "Lesson" to "Lección", "Trap" to "Trampa", "Plains" to "Llanura", "Island" to "Isla", "Swamp" to "Pantano", "Mountain" to "Montaña", "Forest" to "Bosque", "Gate" to "Portal", "Cave" to "Cueva", "Desert" to "Desierto", "Town" to "Pueblo")
private fun many(s: String) = when { s.endsWith("f") -> s.dropLast(1) + "ves"; s == "Mouse" -> "Mice"; s.endsWith("y") -> s.dropLast(1) + "ies"; s in setOf("Fish", "Merfolk", "Treefolk", "Moonfolk", "Kithkin", "Eldrazi", "Samurai", "Ninja", "Myr", "Kor") -> s; s == "Fungus" -> "Fungi"; s.endsWith("s") || s.endsWith("x") || s.endsWith("ch") -> s + "es"; else -> s + "s" }
private val WORD: Map<String, String> = HashMap<String, String>().also { m -> for (k in KINDS.keys) { m[k] = k; m[many(k)] = k } }
private val CAP = Regex("\\b[A-Z][a-z]+\\b")

/** El nombre de un tipo de criatura en el idioma de la app. */
fun kindName(t: String) = if (Lang.en) t else KINDS[t] ?: OTHERS[t] ?: t
/** Lo que alguien escribiría al buscar un tipo: "zombi", "dinosaurio", "zombie", "Elves". */
fun kindMatches(t: String, q: String): Boolean { val k = keyOf(q).trim(); if (k.isEmpty()) return true; return keyOf(t).startsWith(k) || (KINDS[t] ?: OTHERS[t])?.let { keyOf(it).startsWith(k.removeSuffix("s")) } == true || keyOf(many(t)) == k }

/** Los temas de una carta, separados por espacio. Los tipos de criatura que menciona van como "t:Goblin". */
fun themesIn(name: String, oracle: String): String {
    if (oracle.isEmpty()) return ""
    // el texto entre paréntesis solo explica la habilidad; el nombre propio no cuenta como tipo
    val o = oracle.replace(Regex("\\([^)]*\\)"), " ").let { t -> name.split(" // ").fold(t) { a, n -> a.replace(n, "~").let { z -> val s = n.substringBefore(","); if (s != n) z.replace(s, "~") else z } } }
    val t = o.lowercase(); val out = LinkedHashSet<String>()
    for (m in CAP.findAll(o)) WORD[m.value]?.let { out += "t:$it" }
    for (h in THEMES) if (h.re.containsMatchIn(t)) out += h.id
    return out.joinToString(" ")
}

fun themeName(id: String): String = if (id.startsWith("t:")) kindName(id.drop(2)) else BY[id]?.label ?: id
fun themeWeight(id: String) = if (id.startsWith("t:")) 1.3 else BY[id]?.w ?: 0.0
fun themeQuery(id: String) = if (id.startsWith("t:")) id.drop(2).lowercase().let { "(t:$it or o:$it)" } else BY[id]?.q ?: ""
/** Los temas más distintivos primero. */
fun mainThemes(l: List<String>, max: Int = 4) = l.filter { it != "kind" }.sortedByDescending { themeWeight(it) }.take(max)

/** Qué tanto se ayuda una carta con esos temas, de 0 a 2. */
fun synergy(want: List<String>, c: Info): Double {
    if (want.isEmpty()) return 0.0
    var s = 0.0; var tribe = false
    for (w in want) { if (w.startsWith("t:")) { tribe = true; val k = w.drop(2); val isOne = k in c.kinds || c.ch; if (isOne) s += .9; if (w in c.themes) s += .6 } else if (w in c.themes) s += themeWeight(w) * .7
        else if (w == "equip" && "Equipment" in c.tl || w == "auras" && "Aura" in c.kinds || w == "artifacts" && "Artifact" in c.tl || w == "ench" && "Enchantment" in c.tl || w == "spells" && (c.ty == "Instant" || c.ty == "Sorcery") || w == "legends" && "Legendary" in c.tl || w == "walkers" && c.ty == "Planeswalker" || w == "vehicles" && "Vehicle" in c.kinds) s += themeWeight(w) * .45 }
    if (tribe && "kind" in c.themes) s += .7
    return minOf(s, 2.0)
}
/** El tema que comparten, para explicarlo. */
fun sharedTheme(want: List<String>, c: Info): String? = want.filter { w -> synergy(listOf(w), c) > .3 }.maxByOrNull { themeWeight(it) } ?: if ("kind" in c.themes) want.firstOrNull { it.startsWith("t:") } else null
/** De qué trata un mazo entero: los temas que más se repiten, pesados por qué tan distintivos son. */
fun deckThemes(cards: List<Pair<Info, Int>>, max: Int = 3): List<String> {
    val n = HashMap<String, Double>(); var tot = 0
    for ((c, q) in cards) { if (c.miss || c.l) continue; tot += q; for (t in c.themes) n[t] = (n[t] ?: 0.0) + q; if (c.cr) for (k in c.kinds) n["t:$k"] = (n["t:$k"] ?: 0.0) + q * .6 }
    return n.filter { (k, v) -> k != "kind" && k != "t:Human" && v >= maxOf(3.0, tot * .1) }.entries.sortedByDescending { it.value * themeWeight(it.key) }.take(max).map { it.key }
}
