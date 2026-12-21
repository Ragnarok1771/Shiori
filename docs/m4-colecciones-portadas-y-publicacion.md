# M4 — Colecciones, portadas, estado de publicación y personas

Documento técnico de M4 (v1.0.150 → v1.0.181). El resumen para el usuario está en
[m4-novedades.md](m4-novedades.md); la relación requisito → prueba en
[m4-matriz-cumplimiento.md](m4-matriz-cumplimiento.md); las comprobaciones en el teléfono en
[m4-checklist-telefono.md](m4-checklist-telefono.md).

## Qué entra en M4

1. **Colecciones manuales e inteligentes** con reglas, vista previa, exclusiones, orden propio y copias.
2. **Portadas**: recuperar las que faltan o no sirven sin cambiar la fuente de lectura; elección manual.
3. **Estado real de publicación** en tarjetas, filtros, colecciones y Calendario.
4. **Capítulos pendientes** contados solo con capítulos narrativos (estimados si hay huecos).
5. **Complementos C1–C9**: identificación multilingüe con MyAnimeList (caso «Nigromante»), «Revisar
   vinculaciones», «Volver a buscar coincidencias», portadas perdidas entre Explorar y la Biblioteca (Lector XD),
   zoom solo con dos dedos, cierre rápido de fichas, búsqueda y filtros por autor o dibujante, Calendario según el
   estado de publicación.
6. **Auditoría previa al cierre**: revisión de código con plugins, recorridos en emulador, rendimiento M3/M4 y
   correcciones (ver [m4-novedades.md §3](m4-novedades.md)).

## Base de datos v26

`MIGRATION_25_26` (`data/local/Database.kt`) **crea seis tablas** (las de abajo) y **añade dos columnas** a
`mal_meta`: `picture` (TEXT, la portada de MyAnimeList) y `pictureChecked` (INTEGER, 0 por defecto). No borra ni
cambia datos existentes. *(Corregido en M4.1: antes decía que solo creaba tablas.)*

Antes de migrar, `PreMigrationCopy` guarda una copia de la base de datos en `filesDir/db-copias` (una vez por
versión). Desde M4.1 (§11) se hace al abrir la base de datos, fuera del hilo principal, vuelca antes el registro
(WAL), comprueba la integridad de la copia y distingue «no hacía falta», «hecha» y «fallida» (esta última se
avisa en Ajustes › Copias). Con M3 y M2 (22 a 25) no hubo copia previa (ver `DATABASE_VERSION`).

| Tabla | Para qué |
|---|---|
| `collections` | Nombre, descripción, tipo (MANUAL/SMART), icono, color, posición, reglas en JSON |
| `collection_works` | Obras de una colección manual y su orden (clave: colección + obra `w:<uuid>`) |
| `collection_exclusions` | Obras sacadas a mano de una inteligente |
| `work_covers` | Portada elegida a mano o recuperada para una obra, con su origen y comprobación |
| `work_people` | Autores y artistas de cada obra (de MangaUpdates, MyAnimeList, MangaDex o la fuente) |
| `mal_identify` | Estado de la identificación con MyAnimeList de cada obra (cuándo se miró, resultado) |

Las tablas nuevas cuelgan del identificador propio de la obra (`w:<uuid>`), así que sobreviven a un cambio de
fuente. Quitar una obra conservando sus datos mantiene su lugar en las colecciones; solo al borrar sus datos
(`WorkRemoval`) salen sus filas de `collection_works` y `collection_exclusions`. Borrar una colección no toca
ninguna obra.

## Dónde está cada parte

| Parte | Código |
|---|---|
| Colecciones: modelo, reglas, guardado, copias | `data/collections/Collections.kt`, `ui/collections/CollectionRules.kt` |
| Colecciones: pantalla y estado | `ui/collections/CollectionsScreen.kt`, `ui/collections/CollectionsModel.kt` |
| Portadas | `data/covers/Covers.kt`, `data/covers/CoverImageCheck.kt`, `ui/detail/CoverChooser.kt` |
| Personas | `data/people/People.kt`, `data/people/PersonSearch.kt`, `ui/people/*` |
| Identificación MyAnimeList | `data/mal/Identify.kt`, `data/mal/MalIdentifier.kt`, `ui/library/MalReview.kt`, `ui/detail/MalLink.kt` |
| Estado de publicación y Calendario | `data/calendar/Tracking.kt`, `ui/calendar/CalendarScreen.kt` |
| Zoom con dos dedos | `ui/reader/PagedZoom.kt`, `ui/reader/ReaderScreen.kt` |
| Cierre de fichas | `ui/components/NavGuard.kt`, `MainActivity.kt` |

## Decisiones

- **Colecciones inteligentes calculadas en memoria** sobre la lista de la Biblioteca que ya se carga, no con una
  consulta por colección: 15 colecciones sobre 2000 obras en 25 ms (ver [m4-rendimiento.md](m4-rendimiento.md)).
- **Filtros dentro de una colección son temporales**: no cambian su contenido ni su orden guardado.
- **Una portada buena nunca se cambia por una peor**: vacía, de relleno o rota se descarta; la elegida a mano no se
  sustituye sola. Las que faltan se buscan en segundo plano, como mucho 60 por sesión y solo con conexión.
- **Identificación con MyAnimeList con todos los títulos**, normalizados sin tildes ni signos; las coincidencias
  dudosas quedan «por confirmar». Un error de red no se registra como «sin coincidencias»; los reintentos
  automáticos esperan 1 hora tras un error y 7 días tras «sin coincidencias». Nada se envía a la lista de
  MyAnimeList del usuario.
- **Personas**: primero lo guardado en el teléfono (sin red); la búsqueda fuera es a petición, cancelable.
- **Calendario**: finalizadas y canceladas salen; en hiatus y en pausa van a «Otros»; durante una actualización se
  conserva el último calendario válido.
- **Tareas de cada sesión al abrir la Biblioteca** (autores, géneros, portadas) empiezan después de mostrar la
  primera lista, para no competir con ella.

## Pruebas

Pruebas de M4 en `app/src/test/java/com/mangamanhwa/app/`: `CollectionsM4Test`, `CoversM4Test`,
`CoversFlowM4Test`, `LibraryPubM4Test`, `CalendarM4Test`, `MalIdentifyM4Test`, `AuthorSearchM4Test`, entre otras
(lista completa en la matriz). Suite completa en la auditoría previa al cierre: 929 pruebas, 2 omitidas.

## Pendiente

Todo M4 está pendiente de comprobar en el teléfono. Las comprobaciones de larga duración (Calendario con
publicaciones reales, portadas que se completan con los días, sesiones largas de lectura) siguen abiertas.
