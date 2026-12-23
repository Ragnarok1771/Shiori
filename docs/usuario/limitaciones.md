# Limitaciones conocidas

- Las fechas previstas son estimaciones a partir de lo publicado; ningún calendario oficial se
  consulta todavía (la marca «Confirmada» queda para cuando lo haya).
- Si una fuente no da la fecha de sus capítulos y ninguna fuente vinculada en español la da, la obra
  queda en «Sin día fijo» hasta tener publicaciones nuevas.
- AniList no se consulta ni se puede conectar: sus condiciones de uso no permiten usar su servicio (ni los datos de cuentas ni los de obras) en apps de listas o seguimiento como Shiori, y desde agosto de 2026 ya no prevén autorizarlo a petición. Ver `docs/m6-viabilidad-anilist.md`.
- MangaUpdates solo se usa con una identidad suficiente (mismo título y formato, y a ser posible
  autor); si hay varias obras con el mismo título, no se elige ninguna.
- Las extensiones dependen de webs de terceros que pueden cambiar o caer sin aviso.
- Android puede retrasar las revisiones en segundo plano (ahorro de batería).
- Algunas comprobaciones (fluidez del lector vertical en sesiones largas, registro de capítulos leídos
  y avisos en el móvil real) están pendientes de verificar en dispositivo: ver la
  [hoja de ruta interna](../hoja-de-ruta.md).
- El lector avanzado (M2: doble página, ajustes, orientación, brillo, pantalla completa, zoom vertical,
  tarjeta de fin, marcadores y notas) está probado automáticamente, no todavía en el teléfono.
- La biblioteca avanzada (M3: pestañas, filtros, orden, Historial, Resumen, valoraciones, reseñas y quitar obras)
  está probada automáticamente, no todavía en el teléfono.
- Estadísticas y objetivos (M7): están probados automáticamente y en simulación, no todavía en el teléfono. Lo
  anterior a M7 se conserva tal cual, pero no se reconstruye lo que no se guardaba: el tiempo de lectura anterior
  cuenta en el total de cada día sin repartirse entre obras, y los capítulos marcados a mano antes de M7 cuentan como
  leídos de «origen anterior». Solo cuenta como actividad de un día lo leído en el lector de este teléfono (lo de
  otros móviles llega con las copias, como leído «desde una copia»). Las relecturas solo se cuentan cuando son
  seguras (se registran desde M7), y las obras terminadas no se comparan con periodos anteriores a M7 (antes no se
  apuntaban). Las pausas de objetivos hechas en la versión 1.0.223 se siguen contando por días (empezaban al día
  siguiente) y un objetivo finalizado en esa versión cuenta todo el día en que se finalizó; desde la 1.0.226, pausar,
  reanudar y finalizar tienen efecto en el momento.
- Calendario y avisos (M8): probados automáticamente y en simulación, no todavía en el teléfono. Android puede
  retrasar la entrega de lo que espera (horas de silencio, resumen diario y recordatorios): no hay hora exacta. Ningún
  catálogo integrado publica fechas oficiales de regreso; la fecha de regreso la pones tú en la ficha y no avisa. Los
  cambios de programación son estimados, y los avisos de fuentes encontradas y los recordatorios de objetivos están
  desactivados de serie. El historial de avisos no va en las copias de seguridad.
- Avisos (M8.1): un aviso que ya salió en Android se queda allí aunque lo borres del historial (al tocarlo, Shiori
  dice que ya no está). Si una obra tiene varios capítulos sin ver, su aviso de Android los nombra juntos.
- Personalización (M9): probada automáticamente y en simulación, no todavía en el teléfono. Las páginas de las obras
  se ven siempre como son, sobre el fondo negro del lector, sea cual sea el tema. El tamaño del texto se suma al de Android
  (no lo sustituye). Los perfiles solo guardan preferencias visuales.
- MyAnimeList (M6.1): siguen pendientes de comprobar en el teléfono el uso prolongado con «Sincronizar sola» apagada
  y las comprobaciones contra el servicio real descritas en la entrega de M6.1.
- Las valoraciones y reseñas de Shiori son privadas y locales: no se envían a MyAnimeList ni a ningún sitio, y
  no se sincronizan entre móviles más que con las copias de seguridad. La puntuación de la comunidad de
  MyAnimeList no se muestra ni se usa.
- Quitar varias obras a la vez («Gestionar lista») solo las quita de Shiori. Para quitar una obra de tu lista de
  MyAnimeList, se hace de una en una desde su ficha, y necesita conexión.
- Borrar todos los datos de una obra no se puede deshacer, salvo restaurando una copia de seguridad anterior.
  Se conservan su identidad y su vínculo con MyAnimeList, para que no se duplique si vuelves a ella.
- El tiempo leyendo, las rachas y el mapa de actividad del Resumen se guardan por día, no por obra: borrar los
  datos de una obra no los cambia.
- El zoom vertical amplía lo que ya está dibujado: no vuelve a cargar las imágenes. Una página más ancha que
  la pantalla se carga con el ancho de la pantalla, así que ampliada puede verse algo menos nítida que el
  original (las tiras, más estrechas, se ven con todo su detalle). Llega hasta 3×.
- Un marcador se queda en la fuente donde se creó: no se traslada a otra, porque los números de página no
  coinciden con seguridad entre fuentes.
- Los tutoriales describen la versión con la que se instalan; las capturas que incluyen usan obras
  ficticias de demostración.
- Las descargas no usan un servicio en primer plano: Android puede pausar una descarga larga en segundo
  plano y la retoma después sola. El aviso de progreso es una notificación normal, que en Android 14 o
  posterior se puede apartar aunque siga descargando (el progreso se sigue viendo en Descargas).
- Al pausar, el capítulo que estaba a medias vuelve a empezar al reanudar (los terminados se conservan).
- Si una fuente no tiene algunas imágenes de un capítulo (por ejemplo, contesta 404), Shiori no puede
  completarlo desde esa fuente: queda «con error» con las páginas que faltan, nunca como descargado. No
  rellena las páginas con las de otra fuente (los números de página no coinciden con seguridad entre
  ediciones) ni cambia de fuente sola. Las automáticas se reintentan solas unas pocas veces, espaciadas.
- La velocidad de descarga depende de cada fuente y de la red; las mejoras se midieron con una fuente
  simulada, no en el teléfono.
- La lista de capítulos guardada para abrir las fichas al momento está en la caché de la app: Android
  puede borrarla si necesita espacio (entonces la ficha espera a la fuente, como antes). Solo se guarda la
  última lista de cada fuente vista desde esta versión; las mejoras de apertura se midieron con una fuente
  simulada, no en el teléfono.
- Si GitHub no publica la huella SHA-256 de una versión, esa comprobación no se puede hacer: Shiori lo dice
  y comprueba igualmente el paquete, la versión y la firma.
- **Google Play Protect** puede pedir analizar cada versión nueva de Shiori. Es una limitación externa: no
  depende del código de la app, no se ha registrado Shiori como desarrollador (decisión del usuario) y no
  hay nada que lo esquive. Detalle en [play-protect.md](../play-protect.md).
- **Colecciones, portadas y autores (M4).** Las portadas que faltan se completan poco a poco (como mucho 60
  por sesión y solo con conexión), así que una biblioteca grande sin portadas tarda varios días en
  completarse. Los autores y artistas salen de lo que dicen las fuentes, MyAnimeList y MangaUpdates: si
  ninguna lo dice, la ficha no los muestra. La búsqueda y el filtro por autor o dibujante se retiraron en
  M4.1.
- **Portadas sin MyAnimeList (M4.1).** Para completar una portada que falta sin MyAnimeList se acepta otra ficha
  con exactamente uno de los títulos de la obra y el mismo idioma original (nunca novelas ni títulos distintos). Si
  dos obras distintas comparten título e idioma, la portada podría ser la de la otra: elígela a mano y se queda.
- **Estado de publicación (M4).** Depende de lo que digan las fuentes y MangaUpdates; si no hay datos o no
  coinciden, sale «Estado por confirmar» y la obra no sale del Calendario por ese motivo.
- **Identificación con MyAnimeList (M4).** Una obra sin títulos en común con su entrada de MyAnimeList
  (ningún título original, romanizado, inglés ni español parecido) no se encuentra sola: hay que vincularla
  a mano. Las coincidencias dudosas siempre esperan tu confirmación.
- **M4 sin comprobar en el teléfono.** Todo lo nuevo de M4 tiene pruebas automáticas y un recorrido en un
  emulador, pero no se ha comprobado aún en el teléfono (guía en
  [m4-checklist-telefono.md](../m4-checklist-telefono.md)).
- **Corrección M4.1 sin comprobar en el teléfono.** Lo nuevo de M4.1 tiene pruebas automáticas (con datos
  ficticios, sin consultar MyAnimeList de verdad) y recorridos en un emulador sin aceleración, cuyos tiempos
  no son representativos. El gesto de volver atrás predictivo (la ficha siguiendo al dedo mientras se
  arrastra) no se puede comprobar en las pruebas automáticas: solo el cierre al soltar.
- **Corrección M4.2 sin comprobar en el teléfono.** Lo nuevo de M4.2 tiene pruebas automáticas con datos
  ficticios y descripciones en formatos reales, pero no se ha consultado MyAnimeList de verdad desde las pruebas
  (no llevan credenciales). Los tiempos de las fichas (160/140 ms) se midieron en las pruebas automáticas; los
  tirones solo se pueden juzgar en el teléfono.
- **Identificación (M4.2).** Una obra que la descripción lista junto a su secuela u otra temporada queda con
  varias coincidencias para que elijas tú (no se adivina cuál es). El idioma de cada nombre alternativo no se
  guarda. Dos fichas que son la misma obra no se fusionan: se puede pasar la vinculación de una a otra y quitar
  la sobrante. Si todas las coincidencias se descartaron porque las rechazaste tú, el mensaje dice «se
  descartaron» sin precisar que fuiste tú: el diagnóstico lo detalla. Un autor solo confirma una coincidencia
  dudosa si el nombre completo es igual (un apellido compartido no basta), así que una romanización distinta
  del nombre deja la obra para que la confirmes tú.
- **M5.1 sin comprobar en el teléfono.** Las cinco pestañas, los iconos de la Biblioteca, el panel de MyAnimeList
  y la apertura de las fichas tienen pruebas automáticas con obras inventadas y fuentes simuladas, y mediciones en la
  JVM (no en un emulador ni en un móvil). Comparan la v1.0.214 con M5.1 en las mismas condiciones, pero no dicen
  cuánto tarda en tu móvil: eso lo dirá «Medición de apertura» (Información técnica de la ficha) en tu teléfono.
- **Primera fila de capítulos por debajo de la pantalla.** Si la cabecera de la ficha (portada, datos, sinopsis,
  botones) ocupa toda la pantalla, la primera fila de capítulos no se dibuja hasta desplazar: la medición lo dice
  («por debajo de la pantalla») en vez de dar un tiempo. Es lo que más probablemente explica los «capítulos en
  pantalla» tardíos de la v1.0.214.
- **Portada en la medición.** De dónde salió la portada (memoria, disco o red) solo se puede medir en un móvil: en las
  pruebas automáticas no se cargan imágenes.
- **Columnas fijas en Explorar (M5).** Se elige 2, 3 o 4 columnas, como en la Biblioteca: en una tableta o en
  horizontal las portadas salen más grandes que antes (Explorar ajustaba las columnas solo).
- **Nombres sacados de la sinopsis (M4.4/M5).** Un fragmento de la sinopsis que parece un nombre alternativo solo
  cuenta si coincide entero con otro catálogo; aun así, puede quedar como título por confirmar.
- **403 al renovar la sesión de MyAnimeList (M6.1).** La documentación pública de MyAnimeList no dice si un 403 del
  servidor de autorización significa que retiraste el permiso o una denegación pasajera, y no se ha podido comprobar
  con respuestas reales (no se usa ninguna cuenta real para provocarlo). Shiori conserva la sesión y avisa; si el
  aviso se repite, vuelve a conectar la cuenta en Ajustes.
- **«Desconectar» olvida qué faltaba por enviar (M6.1, como antes).** Al volver a conectar la misma cuenta, la primera
  sincronización lo compara todo y envía lo necesario; una vinculación a mano que esperaba «Sincronizar ahora» sigue
  esperando.
- **Corrección M6.1 sin comprobar en el teléfono.** Las esperas de «Sincronizar sola», la última decisión, el
  aislamiento de cuentas y la prueba de interfaz del recorrido manual usan MyAnimeList simulado y obras inventadas.
- **Prueba del 404 de MyAnimeList (M5).** El aviso de error al confirmar una propuesta cuya ficha ya no existe se
  comprueba por el camino de una propuesta caducada: el entorno de pruebas no deja simular ese 404 de principio a fin.
- **Corrección M4.4 sin comprobar en el teléfono.** Las vinculaciones, la sincronización inmediata y las propuestas
  tienen pruebas con obras inventadas y MyAnimeList simulado. La apertura de fichas se midió en la JVM con una fuente
  simulada: compara la v1.0.199 con M4.4 en las mismas condiciones, pero no dice cuánto tarda en tu móvil (para eso,
  «Medición de apertura»). Si la lista llega mientras la ficha sube, espera a que termine la subida (como mucho
  400 ms). Una lista de nombres separados solo por comas que termina en punto sigue sin leerse como lista (se
  confunde con una frase); con «;», « / », «|», «·» o «•» sí. Al revés, dos frases muy cortas con «;» justo
  después de «Otros nombres: …» pueden tomarse como dos nombres más (solo cuentan si coinciden enteros con otro
  catálogo). Desde M5, un título en coreano, japonés o chino necesita al menos 4 caracteres para contar solo.
  Si al actualizar no se puede leer la ficha de un número antiguo de MyAnimeList (sin conexión), sus restos se
  retiran en una apertura posterior.
- **Corrección M4.3 sin comprobar en el teléfono.** La identificación nueva tiene pruebas de principio a fin con
  datos ficticios y MyAnimeList simulado (no se consulta de verdad desde las pruebas). Las mediciones de apertura
  de fichas se hicieron en la JVM con una fuente simulada: comparan versiones, pero no dicen cuánto tarda en tu
  móvil; para eso está «Medición de apertura» en Información técnica.
- **Sin traducción automática de títulos (M4.3).** Se evaluó traducir en el móvil los títulos que solo están en
  español: las bibliotecas gratuitas necesitan descargar modelos de terceros (Shiori no instala componentes por su
  cuenta) y una traducción literal rara vez coincide con el título oficial. Se usan en su lugar los nombres de la
  fuente, de los catálogos y de tus otras extensiones (estos, solo como pista).
- **MyAnimeList no busca por autor (M4.3).** Su API no lo permite, así que los autores solo sirven para confirmar
  una coincidencia que ya salió por título; una obra que solo apoyan los autores queda «por confirmar». La
  búsqueda por autor sigue retirada de Explorar.
- **Pistas de otras extensiones (M4.3).** Solo en la búsqueda que pides tú, como mucho 3 extensiones y sin cambiar
  la fuente de lectura; lo que se encuentre así nunca se vincula solo.
- **Copia previa a la actualización de la base de datos (M4.1).** Se hace al abrir la base de datos, fuera
  del hilo principal, y se comprueba antes de darla por buena. Si falla (poco espacio, archivo dañado),
  Ajustes › Copias de seguridad lo avisa y la actualización sigue dentro de una transacción. Si la base de
  datos ya estaba dañada antes de actualizar, Shiori no la borra al hacer la copia, pero Android puede no
  poder abrirla después: conviene tener copias normales recientes.
