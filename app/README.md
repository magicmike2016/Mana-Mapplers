# Mazoteca: app para Android y iPhone

Una sola app en Kotlin con Compose Multiplatform. Casi todo el código está en `composeApp/src/commonMain` y se comparte entre Android e iPhone.

## Qué trae esta versión (0.9)

- **Colección**: una tarjeta por edición con imagen y precio, valor total en pesos, búsqueda y filtros.
- **Ficha de carta**: imagen, texto, traducción oficial, precios normal y foil, copias por edición con − y +, cambiar edición, eliminar solo una edición.
- **Agregar carta**: buscador con sugerencias, todas las ediciones con imagen, código y número, acabado, idioma, estado y cantidad.
- **Decks**: portada con el comandante, valor y lo que falta comprar, armar, desarmar, meter libres, editar, exportar `.txt` y `.csv`, eliminar.
- **Escáner con la cámara**: lee el código y número de la carta (o su nombre) en el teléfono, con ML Kit en Android y Vision en iPhone.
- **Agregar al deck**: buscador en tu colección o en todas las cartas, con − y +; quitar, mover a posibles cartas o hacer comandante desde el deck.
- **Commander**: aviso de reglas, elegir comandante, análisis (bracket, combos, curva, cambios sugeridos), ideas para completar, arma tu mazo por bracket, top de torneos y decks oficiales.
- **Colección**: vista por colección, álbum de cada set, selección múltiple, corregir nombres e importar CSV de ManaBox, Moxfield o Archidekt.
- **Compartir decks por enlace**, compatible con la web.
- **Escáner de cámara abierta**: sigue el contorno de la carta, la endereza y lee solo lo necesario; se puede pasar de una a otra sin esperar. Reconoce las cartas de marcos especiales por su código y número, y las demás por el nombre. Reconoce el nombre en el teléfono, deduce la edición con varias pistas y junta las cartas en una lista para guardarlas en la colección, en un deck o en ambos.
- **Colecciones plegables** y **tokens por jugador** en el contador de vidas.
- **Ya las tengo**: agrega a tu colección las cartas de un deck que no estaban registradas, de una en una o juntas.
- **Vista del deck** con tres pestañas (Cartas, Análisis, Información), arte, costo, precio, − y + en cada carta, y orden por tipo, nombre, costo o precio.
- **Arma tu mazo con una sola colección**, para Universes Beyond.
- **Simulador de partida**: mano inicial con mulligan de Londres (hasta 3), 8 turnos, maná por colores, zona de mando con impuesto, deshacer y resumen.
- **Cuentas**: entrar con Google (guarda en el Drive de cada persona, el mismo archivo que la web) o usar sin cuenta (solo en el teléfono).
- **Choques, Faltantes y Dobles**, con la misma lógica que la web.
- **Importar**: pegar listas de ManaBox, Moxfield o Archidekt, o pegar el respaldo de la web para pasar tus datos.
- **Contador de vidas** de 1 a 6 jugadores: nombre, color y comandante de fondo, veneno, daño de comandante, frases al morir, D20 al centro de la mesa, D6, moneda y quién empieza. La pantalla no se apaga mientras juegas.

Los datos usan el mismo formato que la web (`{app, v, cards, decks}`), así que el respaldo y Google Drive son compatibles.

## Android

1. Instala Android Studio.
2. Abre la carpeta `app/` como proyecto.
3. Conecta tu teléfono con depuración USB y presiona Run.

Para compilar desde terminal: `./gradlew :composeApp:assembleDebug`.

### Firma de la versión para compartir

La llave de firma **no** está en el repositorio. Para compilar la versión `release` crea `app/keystore.properties` (ya está en `.gitignore`):

```
storeFile=/ruta/a/mazoteca-release.jks
storePassword=...
keyAlias=mazoteca
keyPassword=...
```

Luego: `./gradlew :composeApp:assembleRelease`. Usa siempre la misma llave: si cambia, Android no deja actualizar la app sin desinstalarla (y desinstalar borra los datos del teléfono).

## iPhone (necesita una Mac)

1. Instala Xcode y Java 17 (Temurin 17 en .pkg, desde adoptium.net). Con Java 25 no compila.
2. Abre `app/iosApp/iosApp.xcodeproj`.
3. En `iosApp/Configuration/Config.xcconfig` pon tu `TEAM_ID` (Xcode → Settings → Accounts). Con una cuenta de Apple gratuita puedes instalarla en tu propio iPhone por 7 días; para TestFlight o App Store necesitas Apple Developer.
4. El proyecto ya compila la parte de Kotlin en Release aunque Xcode esté en Debug (`KOTLIN_FRAMEWORK_BUILD_TYPE`), porque en Debug el escáner va mucho más lento. A cambio, compilar tarda más.
5. Elige tu iPhone o un simulador y presiona Run. La primera vez tarda porque compila la parte de Kotlin.

## Entrar con Google

En el mismo proyecto de Google Cloud que usa la web se crean dos clientes OAuth más (ninguno lleva secreto en el código):

- **Android**: paquete `com.mazoteca.app` y la huella SHA-1 de la llave de firma. No se copia nada al código.
- **iOS**: el Bundle ID que muestra Xcode. El ID de cliente que da Google va en `IOS_CLIENT_ID`, en `data/Account.kt`.

## Pruebas

- `./gradlew :composeApp:testDebugUnitTest`: reglas de colección y decks.
- `./gradlew :composeApp:desktopTest`: abre las pantallas en la computadora y guarda capturas en `composeApp/build/shots`.

## Siguiente

Afinar el escáner con cartas reales y lo que salga de las pruebas.
