# M4 — Recorridos en emulador (Android CLI + adb)

Fecha: 20-12-2026. **Esto es un emulador, no tu teléfono.** Nada de lo de abajo sustituye a
[m4-checklist-telefono.md](m4-checklist-telefono.md).

## Entorno

| | |
|---|---|
| Dispositivo virtual | `a53g`: pantalla 1080×2400, densidad 420 (como el Galaxy A53), 4 GB de RAM |
| Sistema | Android 16 (`android-36-ext18`, imagen `google_apis` x86_64 con traducción ARM `libndk_translation`) |
| Por qué esa imagen | El APK solo trae código ARM (`arm64-v8a`, `armeabi-v7a`). La imagen AOSP sin traducción lo rechaza (`INSTALL_FAILED_NO_MATCHING_ABIS`) |
| Aceleración | **Ninguna** (sin KVM en el contenedor): CPU emulada por software (TCG). Carga media 20–28 con 4 núcleos |
| Herramientas | Android CLI 1.1.17123800 (`android screen capture`, `android layout`), `adb`, `uiautomator` |
| APK | Compilaciones de depuración (`1.0.0-dev`, sin R8 ni perfil de arranque): M3 = `da8d3fe`, M4 = rama de trabajo |
| Datos | Copia ficticia: 12 obras, 63 capítulos con progreso, sin cuentas, tokens ni correos |
| Ajustes del emulador para poder usarlo | Servicios de Google desactivados; permiso de notificaciones concedido por adb para quitar el diálogo; pantalla siempre encendida |

## Resultados

| # | Recorrido | Resultado | Evidencia |
|---|---|---|---|
| E1 | Instalar M3 (`da8d3fe`) y abrirlo | ✅ Se instala (ABI `arm64-v8a` traducida) y abre en Inicio | `02-m3-inicio.png` |
| E2 | Preparar la base de datos de M3 con datos | ✅ El código de restauración de M3 restauró la copia ficticia en una `manga.db` v25 (12 obras, 63 progresos). Se copió a la carpeta privada de la app con `run-as` | `manga-v25.db` |
| E3 | M3 abre esa base de datos | ✅ Proceso vivo, sin fallos en el registro | registro |
| E4 | **Actualizar a M4 encima, sin desinstalar** (`adb install -r`) | ✅ `Success` en 31 s. Mismo paquete | registro |
| E5 | **Migración v25 → v26 en el dispositivo** | ✅ `user_version` 26. Tablas nuevas: `collections`, `collection_works`, `collection_exclusions`, `work_covers`, `work_people`, `mal_identify`. **Ninguna tabla perdida.** `library` 12→12 y `chapter_progress` 63→63 **idénticas fila a fila**; `works` y `work_refs` 12→12. `PRAGMA integrity_check` = ok | `manga-after-m4.db` |
| E6 | Copia de la base de datos antes de migrar | ✅ `files/db-copias/manga-v25-….db`, versión 25, 12 obras y 63 progresos, integridad ok | `copias-pre/` |
| E7 | Inicio de M4 con los datos migrados | ✅ «Mi lista · 12 obras en tu biblioteca», 4 Leyendo, 2 Pausado, 2 Plan para leer; «Seguir leyendo» con «Cap. 3 · terminado» | `23-m4-inicio-migrado.png` |
| E8 | Biblioteca de M4 | ✅ Pestañas «Biblioteca · Colecciones · Historial · Descargas», «12 resultados», grupo «Leyendo 4», etiqueta compacta de estado («Por confirmar»: la copia ficticia no trae estado de publicación) | `24-m4-biblioteca.png` |
| E9 | Pestaña Colecciones vacía | ✅ Buscador, «Todas / Manuales / Inteligentes», «Orden personalizado», «Nueva colección» y la explicación | `25-m4-colecciones.png` |
| E10 | Crear una colección manual | ✅ Diálogo con nombre, descripción, tipo, 11 iconos y 11 colores. «Favoritas» con corazón rosa: se abre vacía («Manual · 0 obras») y **queda guardada** en `collections` (tipo `MANUAL`, icono `heart`) | `26-nueva-coleccion.png`, `28-coleccion-creada.png` |
| E11 | Abrir una ficha desde la Biblioteca y volver | ✅ La ficha muestra «Estado por confirmar», «Colecciones · Añadir a una colección», «Publicación» e «Información técnica»; sin internet avisa «se ven los guardados». Al volver, la Biblioteca está en la misma posición | `29-ficha.png`, `30-tras-cerrar.png` |
| E12 | Calendario | ❌ No se pudo: el aviso «no responde» no se cerró con el toque y el emulador dejó de aceptar entrada | `32-calendario-2.png` |

**Fallos de Shiori en todo el recorrido: 0** (búfer de fallos de Android sin ninguna entrada de
`com.mangamanhwa.app`). Los fallos que sí hay son de componentes del sistema: `system_server` reiniciado dos veces
por su vigilante interno (bloqueado más de 65 s), interfaz del sistema, teléfono, teclado y servicios de Google.

## Avisos «no responde» (ANR) y su causa

Se guardaron y leyeron los informes de `/data/anr` (con `adb root`, posible en esta imagen de emulador):

| Cuándo | Motivo que da Android | Qué hacía el hilo principal de Shiori |
|---|---|---|
| 1.º arranque de M4 (migración) | «failed to complete startup» | Copiando la base de datos antes de migrarla (`PreMigrationCopy.copyIfNeeded`, `MangaApp.kt:73`) |
| 2.º, 3.º y 4.º arranque | «failed to complete startup» | Cargando clases de OkHttp (`CookieJar.<clinit>`) al crear el contenedor de la app: lentitud general |
| Al volver atrás desde la ficha | «Input dispatching timed out» (5 s para la tecla Atrás) | Maquetando la pantalla en Compose, en estado «Runnable»: sin esperar a disco, base de datos, red ni bloqueos |

M3 dio los mismos avisos en este emulador antes de instalar M4. M4 **no añade trabajo al arranque**: las diferencias
de `MangaApp.kt` son dos asignaciones de funciones y la versión de la copia previa.

Sobre la copia previa: M3 comparaba con una versión fija (21), así que con la base de datos en la v25 **no
hacía la copia**. M4 compara con la versión real, así que al actualizar desde M3 la copia sí se hace, una sola vez,
y bloquea el hilo principal mientras copia el archivo. Es una protección pedida («copia protegida antes de
migrar»). En el teléfono tarda lo que se tarde en copiar ese archivo: queda como punto de la lista de comprobación
(«la primera apertura tras actualizar puede tardar un poco más»), sin cifras porque no se ha medido allí.

## Lo que este emulador no puede comprobar

- **Tiempos** (cierre de fichas en 120–180 ms, arranque, fluidez del lector): con CPU emulada y compilación de
  depuración, cualquier cifra es varias veces peor que en el teléfono y no compara nada. Los tiempos de §10 se
  comprueban con pruebas en la JVM (duraciones de las animaciones) y en el teléfono.
- **Gestos de dos dedos** (zoom del lector): `adb input` solo envía un dedo.
- **Parpadeo del Calendario con capturas sucesivas**: no se llegó a abrir (E12).
- **Copias de seguridad desde la pantalla, persistencia de ajustes, sin conexión y orientación**: no se
  intentaron tras perder la entrada del emulador. Las restauraciones (copias antiguas y nuevas, identificadores
  distintos) están cubiertas por `BackupM4Test` y `CollectionsM4Test` en la JVM.

## Hallazgo corregido gracias al recorrido

La colección vacía decía «pulsa «Colección»» y el tutorial «elige «Añadir … a una colección»», pero en la barra de
selección de la Biblioteca el botón es un icono (lista con un +) cuyo nombre accesible es **«Añadir a colección»**.
Corregidos el texto de la pantalla, el tutorial «Colecciones manuales» y las novedades.

## Archivos (en el paquete de entrega, carpeta `evidencias-emulador/`)

Capturas `NN-*.png` (las numeradas sin nombre son pantallas negras o de sistema durante los bloqueos, se guardan
igual), informes ANR de Shiori, búfer de fallos, bases de datos ficticias antes/después y la copia previa.
