# Calendario y avisos

<p align="center"><img src="../img/capturas/calendario.webp" width="300" alt="Calendario con obras de ejemplo"></p>

Se mueve por semanas: la **semana pasada** muestra lo que de verdad se publicó cada día, **hoy** lo
que ha salido y lo que se espera, y las **tres semanas siguientes** lo previsto. Cada fecha es un día del
calendario de tu zona horaria: un capítulo publicado el domingo 13 sale el domingo 13, venga de
MangaDex o de una extensión.

## Qué obras salen

El Calendario sigue las obras de tu biblioteca que estás **Leyendo** (y, si lo activas en Ajustes,
las de **Plan para leer** y las pausadas) cuya obra **sigue publicándose, está en hiatus o entre
temporadas**. En la pestaña **Otros** están las que se siguen pero no tienen día: «En pausa o entre
temporadas», «Sin día fijo» (no hay datos suficientes o publica de forma irregular), «Estado por
confirmar» y «Pendientes de revisar». Las obras que no se siguen (Completado, Abandonado…) no aparecen
en el Calendario; siguen en tu Biblioteca como siempre.

### Obras terminadas o canceladas (complemento C9 de M4)

Cuando el fin de la obra original está **confirmado** (por una corrección tuya, MyAnimeList,
MangaUpdates u otro catálogo con la identidad confirmada, o MangaDex), la obra sale del Calendario
**y de Otros**, aunque la sigas leyendo. El estado es el mismo que el de las etiquetas de la
Biblioteca y las colecciones inteligentes.

- Ya no se consulta periódicamente el estado de la obra original (menos consultas a los catálogos).
- Si falta traducción, o no se sabe, se siguen buscando capítulos traducidos una vez al día y se
  avisa de los nuevos. La descarga automática sigue activa (una comprobación al día).
- No cambia nada más: sigue en la Biblioteca con su estado personal, progreso, valoración, reseña,
  marcadores, notas, colecciones, descargas y vínculo con MyAnimeList. El historial se conserva.
- Si vuelve de un hiatus o un catálogo dice que sigue, vuelve a salir sola.
- Un tiempo largo sin capítulos no la da por terminada. «Terminada» solo según la fuente de lectura
  (muchas extensiones lo marcan al acabar su traducción) no está confirmado.

**Estado por confirmar** reúne, aparte, las obras de las que no se sabe si siguen: sin estado
conocido y sin ritmo de capítulos, catálogos que se contradicen, o «terminada» solo según la fuente.
Se siguen comprobando y no se mezclan con las activas. Una obra sin estado conocido pero con un
ritmo real de capítulos se queda en su día (el Calendario muestra cuándo llegan los capítulos).

### Corrección M4.1

- Una obra solo cuenta como **terminada o cancelada** si lo dice MyAnimeList (vinculada y
  confirmada), MangaUpdates, MangaDex o tú (AniList quedó descartado en M6 y no se consulta). Si solo lo dice la fuente de lectura, queda en
  «Estado por confirmar».
- Un ritmo ya comprobado (días fijos o mensual, con confianza media o alta) se mantiene aunque una
  revisión traiga menos datos (un fallo temporal, una respuesta incompleta). Deja de valer si pasa
  mucho tiempo sin capítulos (más de cuatro periodos y al menos 45 días).
- Si el ritmo cambia a otro distinto, la sección de publicación de la ficha (y su diagnóstico) lo
  indica con «Cambio de programación».

### Corrección M4.2

- Un **ritmo fiable y vivo** (programado por ti, o de confianza alta con el último capítulo dentro de tres
  periodos) conserva su día aunque el estado esté por confirmar (catálogos en desacuerdo o «terminada» solo
  según la fuente). Si deja de salir, la obra vuelve a «Estado por confirmar»: no se inventa ninguna fecha.
- Las terminadas o canceladas **confirmadas** nunca tienen día, aunque tuvieran ritmo; las de hiatus siguen en su
  apartado, sin fecha.
- **Sin día fijo** dice el motivo de cada obra (intervalos irregulares, pocas publicaciones, aún no ha
  empezado…). El diagnóstico de la ficha añade qué falta para tener día y cuándo se vuelve a comprobar.
- Al vincular una obra con MyAnimeList, su estado cambia al momento en etiquetas, filtros, colecciones
  inteligentes, ficha y Calendario.

### Corrección M4.3

- «Sin día fijo» (irregular) solo se dice cuando el historial lo es de verdad. Con 2 o 3 publicaciones la obra
  queda «Sin datos suficientes», a la espera de más.
- Los capítulos sin número (avisos, extras) subidos en un día suelto no cuentan para el ritmo si la obra tiene al
  menos 3 capítulos numerados. Si ninguno tiene número, cuentan todos.

Mientras se revisa, el Calendario no se vacía: se mantiene lo último calculado.

Al cambiar una obra de estado (por ejemplo, de Plan para leer a Leyendo) se revisa enseguida y aparece
en su día, sin avisar de lo publicado mientras no la seguías.

## De dónde sale cada día

| Marca | Significado |
|---|---|
| **Publicado** | Un día pasado en que salió de verdad un capítulo (no es una previsión) |
| **Confirmada** | Reservada para un calendario oficial (hoy no se consulta ninguno) |
| **Manual** | Lo programaste tú (ficha → Publicación) |
| **Habitual** | Muchas publicaciones ese día |
| **Estimada** | Calculada con menos datos |
| **Provisional** | Pocas publicaciones (3) o el día que calculaba la versión anterior de Shiori, hasta tener datos nuevos |
| **Disponible** | Hoy ha salido un capítulo |
| **Pendiente** | Hoy es su día y aún no ha salido |

Las fechas son las de **disponibilidad en español** que da la fuente (o, si la fuente no las da, las de
otra fuente vinculada y compatible en español). Nunca se usa la hora a la que Shiori revisó como fecha
de publicación, ni las fechas de la obra original o de otros idiomas. Una sola publicación no es un
patrón: sin datos suficientes la obra queda en «Sin día fijo». La ficha → **Publicación** dice de dónde
sale cada fecha y con qué confianza, y el diagnóstico lo detalla. Para una obra sin día fijo,
**«Revisar programación»** (ficha → Publicación) busca más fechas en sus fuentes vinculadas y en las
fechas guardadas, por tandas y sin bloquear la app. Las fechas estimadas se pueden ocultar en Ajustes →
Calendario y avisos → «Mostrar fechas estimadas».

<p align="center"><img src="../img/capturas/ficha-publicacion.webp" width="300" alt="Ficha › Publicación"></p>

## Estado de publicación

El estado (en publicación, terminada, hiatus…) sale de, por orden: lo que pongas a mano, MyAnimeList,
MangaUpdates (si está activado en Ajustes → Calendario y avisos) y la propia fuente. Si los catálogos
se contradicen (uno dice terminada y otro en publicación) y nada lo aclara, la obra queda «Pendiente
de confirmar» (en Otros › «Estado por confirmar») y se sigue comprobando; lo puedes corregir a mano.

## Avisos

- Un aviso por obra y capítulo, venga de donde venga la detección.
- Abrir la ficha no quita un aviso pendiente.
- Si abres en el lector **ese mismo capítulo** antes del aviso, el aviso sobra y no sale (queda
  apuntado el motivo). Leer otro capítulo u otra obra no suprime nada.
- El registro, la etiqueta NUEVO, la descarga automática y tu progreso son independientes del aviso.

## Tras actualizar Shiori

Las obras conservan el día que tenían calculado (como **Provisional**) mientras Shiori importa, una sola
vez y por orden, las fechas de los capítulos ya publicados. Esa importación no avisa ni descarga nada.
