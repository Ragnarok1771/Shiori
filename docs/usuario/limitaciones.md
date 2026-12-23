# Limitaciones conocidas

Lo que Shiori aún no hace, o no puede hacer, y por qué.

## Fuentes y extensiones

- Las extensiones dependen de webs de terceros que pueden cambiar o caer sin aviso.
- Shiori no trae ni recomienda repositorios de extensiones: se añaden a mano (ver
  [extensiones y repositorios](extensiones-y-repositorios.md)).
- Si una fuente no tiene algunas imágenes de un capítulo, Shiori no puede completarlo desde esa fuente: queda
  «con error» con las páginas que faltan, nunca como descargado. No rellena páginas con las de otra fuente ni
  cambia de fuente sola.
- La velocidad de descarga depende de cada fuente y de la red.

## Calendario y avisos

- Las fechas previstas son estimaciones a partir de lo publicado: ningún catálogo integrado publica calendarios
  ni fechas oficiales de regreso. La fecha de regreso la puedes poner tú en la ficha.
- Si una fuente no da la fecha de sus capítulos y ninguna otra vinculada la da, la obra queda en «Sin día fijo»
  hasta tener publicaciones nuevas.
- El estado de publicación depende de lo que digan las fuentes, MyAnimeList y MangaUpdates; si no hay datos o no
  coinciden, sale «Estado por confirmar».
- Android puede retrasar las revisiones en segundo plano y lo que espera (horas de silencio, resumen diario,
  recordatorios) para ahorrar batería: no hay hora exacta.
- Si una obra tiene varios capítulos sin ver, su aviso de Android los nombra juntos.
- El historial de avisos no va en las copias de seguridad.

## MyAnimeList y otros catálogos

- **AniList no se consulta ni se puede conectar**: sus condiciones de uso no permiten usar su servicio en apps de
  listas o seguimiento como Shiori.
- MangaUpdates solo se usa con una identidad suficiente (mismo título y formato, y a ser posible autor); si hay
  varias obras con el mismo título, no se elige ninguna.
- Una obra sin títulos en común con su entrada de MyAnimeList no se encuentra sola: hay que vincularla a mano. Las
  coincidencias dudosas siempre esperan tu confirmación, y una obra que aparece junto a su secuela queda con varias
  candidatas para que elijas tú.
- MyAnimeList no permite buscar por autor: los autores solo confirman una coincidencia que ya salió por título.
- No hay traducción automática de títulos: se usan los nombres de la fuente, de los catálogos y de tus otras
  extensiones.
- Si MyAnimeList rechaza renovar la sesión sin explicar por qué, Shiori conserva la sesión y avisa; si se repite,
  vuelve a conectar la cuenta en Ajustes.
- «Desconectar» olvida qué faltaba por enviar: al volver a conectar la misma cuenta, la primera sincronización lo
  compara todo.
- Quitar varias obras a la vez solo las quita de Shiori. De tu lista de MyAnimeList se quitan de una en una desde
  su ficha, y con conexión.

## Biblioteca, estadísticas y valoraciones

- Las valoraciones y reseñas de Shiori son privadas y locales: no se envían a MyAnimeList ni se sincronizan entre
  teléfonos más que con las copias de seguridad.
- Solo cuenta como actividad lo leído en el lector de este teléfono; lo de otros teléfonos llega con las copias,
  como leído «desde una copia». Lo registrado con versiones antiguas se conserva tal cual, pero no se reconstruye
  lo que entonces no se guardaba (por ejemplo, el tiempo por obra o las relecturas).
- El tiempo leyendo, las rachas y el mapa de actividad se guardan por día: borrar los datos de una obra no los cambia.
- Borrar todos los datos de una obra no se puede deshacer, salvo restaurando una copia anterior.
- Las portadas que faltan se completan poco a poco (como mucho 60 por sesión y con conexión). Sin MyAnimeList, una
  portada puede venir de otra obra con el mismo título e idioma original: si no es la buena, elígela a mano y se queda.

## Lector y descargas

- El zoom vertical amplía lo que ya está dibujado (hasta 3×): una página más ancha que la pantalla puede verse algo
  menos nítida ampliada.
- Un marcador se queda en la fuente donde se creó: los números de página no coinciden con seguridad entre fuentes.
- Android puede pausar una descarga larga en segundo plano; se retoma sola. Al pausar, el capítulo a medias vuelve a
  empezar. En Android 14 o posterior el aviso de progreso se puede apartar aunque siga descargando.
- La lista de capítulos guardada para abrir las fichas al momento está en la caché: si Android la borra, la ficha
  espera a la fuente.

## Personalización

- Las páginas de las obras se ven siempre como son, sobre el fondo negro del lector, sea cual sea el tema.
- El tamaño del texto se suma al de Android (no lo sustituye).
- Los perfiles de apariencia solo guardan preferencias visuales.

## Actualizaciones e instalación

- **Google Play Protect** puede pedir analizar cada versión nueva de Shiori, porque no se publica en Google Play.
  Es una limitación externa: no depende del código de la app y no hay nada que lo esquive.
- Si GitHub no publica la huella SHA-256 de una versión, esa comprobación no se puede hacer: Shiori lo dice y
  comprueba igualmente el paquete, la versión y la firma.
- Si la base de datos ya estaba dañada antes de actualizar, Shiori no la borra, pero Android puede no poder abrirla:
  conviene tener copias de seguridad recientes.
- Los tutoriales describen la versión instalada; sus capturas usan obras ficticias.
