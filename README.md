# Mana Mapplers

App para organizar una colección de Magic: The Gathering y sus decks: qué está armado, qué cartas chocan, cuáles sobran y cuáles faltan.

- `docs/`: la app. Se publica con GitHub Pages desde la rama `main`, carpeta `/docs`.
- `supabase/migrations/`: tablas y consultas de decks de torneo.
- Arma tu mazo: usa Scryfall desde el navegador para colores, tipos y legalidad. Las reglas de brackets y la lista de Game Changers son del 14 de diciembre de 2026 y están en `docs/index.html`; hay que actualizarlas cuando Wizards las cambie.
- `supabase/functions/sync-topdeck/`: descarga los decks desde TopDeck.gg.

## Activar el servidor

1. Guarda `TOPDECK_API_KEY` en Supabase, en Edge Functions > Secrets. Nunca la pongas en este repositorio.
2. Publica la función `sync-topdeck` con la verificación de JWT desactivada.
3. Ejecuta el archivo de `supabase/migrations/` en el SQL Editor.

La función no recibe datos. La base decide cuándo hay algo que descargar, así que llamarla de más no hace nada.

## Dónde se guardan los datos

- Sin cuenta: solo en el navegador de cada persona.
- Con Google: en la carpeta privada de la app dentro del Drive de cada persona (`drive.appdata`). No pasa por Supabase.
- Para activarlo, pon el ID de cliente de Google Cloud en `GOOGLE_CLIENT_ID`, en `docs/index.html`. El ID es público. El secreto de cliente no se usa y no debe estar aquí.
- Las apps de iOS y Android deben usar el mismo proyecto de Google Cloud para leer el mismo archivo.

## Cómo está organizada la app

- `app/core/data`: datos, reglas, precios, Google Drive, seguridad y textos (`Text.kt` y `English.kt`). No tiene pantallas.
- Dentro de `core/data`: `Formats.kt` (reglas de cada formato), `Themes.kt` (de qué trata una carta), `Builder.kt` (armar mazos con presupuesto e ideas de comandantes) y `AutoSim.kt` (simulación automática).
- `app/core/design`: colores, botones, rutas y piezas que comparten las pantallas.
- `app/feature/scanner`, `app/feature/life`, `app/feature/cards`: escáner, contador de vidas, y colección con decks. No se conocen entre sí; se abren por rutas (`Route.kt`).
- `app/composeApp`: une todo en Android y iPhone. También tiene las pruebas.

Los textos se escriben en español dentro de `tr("…")` y su traducción va en `English.kt`; una prueba avisa si falta alguna. Al cambiar de versión hay que actualizar `APP_VERSION`, `composeApp/build.gradle.kts` e `Info.plist`; otra prueba revisa que coincidan.

## Créditos

Data provided by [TopDeck.gg](https://topdeck.gg). Listas oficiales: [magic-preconstructed-decks-data](https://github.com/taw/magic-preconstructed-decks-data).

Mana Mapplers is unofficial Fan Content permitted under the Fan Content Policy. Not approved/endorsed by Wizards. Portions of the materials used are property of Wizards of the Coast. ©Wizards of the Coast LLC.
