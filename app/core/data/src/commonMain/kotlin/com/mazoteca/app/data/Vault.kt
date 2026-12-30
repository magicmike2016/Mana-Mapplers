package com.mazoteca.app.data

/**
 * Lee la colección guardada en el teléfono. Una vez al día deja una copia de la última que abrió bien: si una actualización o un
 * corte de batería daña el archivo, se recupera de ahí en vez de empezar en blanco, y el dañado se aparta sin borrarlo.
 */
object Vault {
    private fun parse(t: String): Store? = runCatching { json.decodeFromString(Store.serializer(), t) }.getOrNull()?.takeIf { it.app == "mazoteca" }
    /** Se recuperó de la copia: conviene avisarlo. */
    var rescued = false

    fun load(file: String): Store {
        val t = Files.read(file); if (t.isNullOrBlank()) return Store()
        val s = parse(t)
        if (s != null) {
            val stamp = "$file.dia"; val d = today().toString()
            if (Files.read(stamp) != d && !s.isEmpty()) { Files.write("$file.copia", t); Files.write(stamp, d) }
            return s
        }
        Files.write("$file.danado", t); val c = Files.read("$file.copia")?.let(::parse) ?: return Store()
        rescued = true; Files.write(file, json.encodeToString(Store.serializer(), c)); return c
    }
}
