# Novedades de M4 — resumen para revisar

Esta versión: **v1.0.181**. Versión anterior: v1.0.150 (M3). Esta versión trae las **colecciones** (manuales e inteligentes), **portadas que no
se pierden**, el **estado real de publicación** en las tarjetas y en el Calendario, la **identificación multilingüe con
MyAnimeList**, la **búsqueda por autor y dibujante**, el **cierre rápido de las fichas** y el lector **sin zoom por doble
toque**.

Lo de abajo está probado automáticamente (ver [m4-matriz-cumplimiento.md](m4-matriz-cumplimiento.md)), pero
**todavía no en el teléfono**. Para comprobarlo, sigue [m4-checklist-telefono.md](m4-checklist-telefono.md).

## 1. Funcionalidades nuevas

| Qué | Dónde está | Para qué sirve |
|---|---|---|
| **Colecciones manuales** | Biblioteca › «Colecciones» › «Nueva colección» › «Manual» | Agrupar obras a mano, con nombre, descripción, icono, color y orden propio. Una obra puede estar en varias sin duplicarse |
| **Añadir a colecciones** | Ficha › «Colecciones · Añadir a una colección»; o en la Biblioteca, mantener pulsada una obra, marcar varias › «Añadir a colección» (icono de lista con un +) | Una o muchas obras a la vez; también crear una colección nueva con ellas |
| **Colecciones inteligentes** | «Nueva colección» › «Inteligente» › «Siguiente: condiciones» | Condiciones (estado de lectura, formato, géneros, estado de publicación, tu valoración, capítulos pendientes, progreso, descargas, autor o artista…), «Cumplir todas» o «Cumplir cualquiera», condiciones en negativo y **vista previa** antes de guardar. Se actualizan solas |
| **Exclusiones** | Dentro de una inteligente › opciones de una obra › «Excluir»; «Obras excluidas» › «Recuperar» | Sacar a mano una obra que cumple las condiciones sin que vuelva sola |
| **Buscar y filtrar colecciones** | Colecciones › «Buscar colecciones», «Todas / Manuales / Inteligentes»; dentro, «Buscar en esta colección» | Los filtros dentro de una colección son temporales: no la cambian |
| **Elegir la portada** | Ficha › tocar la portada › «Usar esta portada» / «Volver a la portada automática» | Cambiar solo la imagen, sin cambiar la fuente de lectura, los capítulos ni el progreso |
| **Etiqueta de estado de publicación** | Tarjetas de la Biblioteca (abajo) | En publicación, Finalizada, Cancelada, En hiatus, **En pausa indefinida** (nuevo), Entre temporadas, Pendiente de publicación o Estado por confirmar. Con poco sitio se abrevia; TalkBack lee el nombre entero |
| **Volver a buscar coincidencias** | Ficha › tocar la fila «MyAnimeList: …» › ventana «Vincular con MyAnimeList» (en obras sin vincular) | Repetir la búsqueda en MyAnimeList con todos los títulos conocidos, con el resultado claro: vinculada, varias posibles, sin coincidencias o error de conexión |
| **Revisar vinculaciones con MyAnimeList** | Biblioteca (solo con la cuenta conectada) | Buscar de una vez todas las obras sin vincular, con progreso, «Cancelar» y un resumen cuyas cifras cuadran. No cambia tu lista de MyAnimeList |
| **Buscar por autor o dibujante** | Explorar › debajo de la búsqueda, «Título / Autor / Dibujante»; o tocar un nombre en la ficha | Ver las obras de una persona: primero las de tu Biblioteca (sin internet) y, si quieres, en MangaDex, MangaUpdates y tus fuentes que lo permitan |
| **Filtro por autor en la Biblioteca y en colecciones** | Biblioteca › «Más filtros» › Autor; condición «Autor o artista» | Filtrar por persona con lo guardado en el teléfono |
| **Tutoriales nuevos** (11) | Ajustes › Tutoriales y ayuda | Colecciones, Colecciones manuales, Colecciones inteligentes, Gestionar colecciones, Estado de publicación en las tarjetas, Portadas, Obras de un autor o artista, Buscar y filtrar por autor o artista, Volver a buscar coincidencias, Revisar vinculaciones con MyAnimeList y Obras que salen del Calendario. Pasan de 131 a 142 temas |

## 2. Funcionalidades modificadas

| Qué | Dónde | Qué cambia |
|---|---|---|
| Portadas | Biblioteca, ficha, Explorar | Ya no se pierden entre Explorar, la ficha y la Biblioteca (caso de la extensión Lector XD). Una portada buena no se cambia por una vacía, de relleno o rota; las obras sin portada se completan poco a poco, sin consultas masivas |
| Identificación con MyAnimeList | Automática y en la ficha | Usa todos los títulos (original, romanizado, inglés, español…), sin importar tildes ni signos, para encontrar obras como «Nigromante» / *All Master Necromancer*. Las dudosas no se vinculan solas |
| Calendario | Calendario | Según el estado real de publicación: las obras finalizadas o canceladas salen del Calendario aunque sigas leyéndolas; en hiatus y en pausa van a «Otros». Durante las actualizaciones (lentas, a medias, fallidas o canceladas) se queda el último calendario válido, con la misma semana y posición |
| Cierre de las fichas | Al volver atrás desde una ficha, con el botón o con el gesto | Un fundido de unos 150 ms en lugar de encogerse durante medio segundo. Respeta «Escala de duración de animación» del sistema |
| Doble toque en el lector | Todos los modos | Ya no amplía. Se amplía solo con dos dedos; arrastrar con un dedo y «Quitar zoom» siguen |
| Recuentos de capítulos pendientes | Tarjetas y colecciones | Solo capítulos narrativos; si la numeración tiene huecos se indica como estimado («≈N por leer») |
| Copias de seguridad | Ajustes › Copias de seguridad | Incluyen colecciones, reglas, exclusiones y portadas elegidas. Las copias anteriores se siguen leyendo |
| Tutoriales actualizados | Centro de tutoriales | Búsqueda y filtros, Gestos, Zoom, Vincular obras, Resolver discrepancias, Estado personal y de publicación y Obras sin día fijo (aparecen como «Actualizado»)|

## 3. Correcciones de esta auditoría previa al cierre

- Un vínculo con MyAnimeList que ya funcionaba podía borrarse al volver a identificar la obra.
- Un número de MyAnimeList eliminado dejaba la obra con error para siempre en vez de seguir buscando por títulos.
- Tras rechazar una coincidencia, la siguiente se proponía sin título.
- Una portada elegida a mano podía sustituirse si a la vez terminaba una búsqueda automática.
- Una colección inteligente por autor dejaba de cumplirse al dejar de haber homónimos.
- Mover una obra dentro de una colección mandaba al final las ocultas por un filtro.
- El Calendario podía vaciarse si una actualización se cortaba por tiempo.
- Menos trabajo al abrir la Biblioteca con muchas obras (medido: de ~225 ms a ~10 ms con 2000 obras sin autores, en la JVM).
- Al abrir la Biblioteca, las tareas de cada sesión (completar autores y géneros, buscar portadas que faltan) empiezan
  después de mostrarla, no a la vez: con 2000 obras la apertura vuelve a tiempos de M3 (ver
  [m4-rendimiento.md](m4-rendimiento.md); medido en la JVM, no en el teléfono).
- La copia de la base de datos antes de migrar no se hacía en M3 (comparaba con una versión fija antigua). En M4
  se hace una vez al pasar de la v25 a la v26 (comprobado en el emulador); por eso la primera apertura tras
  actualizar puede tardar algo más.
- El texto de «Volver a buscar coincidencias» en el tutorial decía «sección MyAnimeList»; ahora dice dónde está de
  verdad: al tocar la fila «MyAnimeList: …», en la ventana «Vincular con MyAnimeList».

## 4. Base de datos

Pasa sola de la v25 a la v26. Solo **añade** tablas (colecciones, obras de cada colección, exclusiones, portadas,
personas e identificación): no borra ni cambia nada. Antes de migrar se guarda una copia protegida de la base de
datos.

## 5. Lo que no cambia

Fuente de lectura, capítulos, progreso, historial, descargas, suscripciones, marcadores, notas, valoraciones,
reseñas, ajustes y tu lista de MyAnimeList.

## 6. Limitaciones que se mantienen

- **Nada comprobado aún en el teléfono.** Las pruebas son automáticas (JVM y Robolectric) y un recorrido en un
  emulador sin aceleración; la guía [m4-checklist-telefono.md](m4-checklist-telefono.md) recoge lo que falta.
- **Buscar por autor fuera de tu Biblioteca** depende de MangaDex, MangaUpdates y de las fuentes que lo permitan:
  no se comprobó con catálogos reales desde aquí (por ejemplo, «Takehiko Inoue»).
- **Identificación con MyAnimeList**: las coincidencias dudosas no se vinculan solas; tienes que confirmarlas. No
  se cambia nada en tu lista de MyAnimeList.
- **Portadas**: las que faltan se completan poco a poco (como mucho 60 por sesión y solo con conexión).
- **Estado de publicación**: depende de lo que digan las fuentes y MangaUpdates; si no coinciden o no hay datos
  sale «Estado por confirmar».
- **Rendimiento**: medido en el ordenador con datos inventados ([m4-rendimiento.md](m4-rendimiento.md)); no se
  promete ningún tiempo concreto en el teléfono.
