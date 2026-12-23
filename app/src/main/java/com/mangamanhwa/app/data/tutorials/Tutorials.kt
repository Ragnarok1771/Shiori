package com.mangamanhwa.app.data.tutorials

import com.mangamanhwa.app.data.tutorials.TutorialTarget.CALENDAR
import com.mangamanhwa.app.data.tutorials.TutorialTarget.DOWNLOADS
import com.mangamanhwa.app.data.tutorials.TutorialTarget.EXPLORE
import com.mangamanhwa.app.data.tutorials.TutorialTarget.EXTENSIONS
import com.mangamanhwa.app.data.tutorials.TutorialTarget.LIBRARY
import com.mangamanhwa.app.data.tutorials.TutorialTarget.SETTINGS_APPEARANCE
import com.mangamanhwa.app.data.tutorials.TutorialTarget.SETTINGS_AUTO_DOWNLOADS
import com.mangamanhwa.app.data.tutorials.TutorialTarget.SETTINGS_BACKUP
import com.mangamanhwa.app.data.tutorials.TutorialTarget.SETTINGS_CALENDAR
import com.mangamanhwa.app.data.tutorials.TutorialTarget.SETTINGS_EXPLORE
import com.mangamanhwa.app.data.tutorials.TutorialTarget.SETTINGS_LIBRARY
import com.mangamanhwa.app.data.tutorials.TutorialTarget.SETTINGS_MAL
import com.mangamanhwa.app.data.tutorials.TutorialTarget.SETTINGS_READER
import com.mangamanhwa.app.data.tutorials.TutorialTarget.SETTINGS_STORAGE
import com.mangamanhwa.app.data.tutorials.TutorialTarget.SETTINGS_UPDATES
import com.mangamanhwa.app.data.tutorials.TutorialTarget.WELCOME

/**
 * Contenido del centro de tutoriales. Cada tema explica algo que Shiori hace hoy, con los nombres que se
 * ven en pantalla. Al cambiar una función hay que actualizar aquí su tema, y también el índice público
 * docs/usuario/tutoriales.md (regla permanente de mantenimiento en docs/documento-maestro.md): un retoque no
 * cambia la revisión del tema; un rediseño sustancial la sube y dice qué cambió («changes»).
 */
object Tutorials {
    val categories: List<TutorialCategory> by lazy {
        listOf(start(), extensions(), explore(), library(), sources(), reader(), downloads(), mal(), calendar(), backups(), customize(), trouble())
    }

    val topics: List<TutorialTopic> get() = categories.flatMap { it.topics }

    fun category(id: String): TutorialCategory? = categories.firstOrNull { it.id == id }

    fun topic(id: String): TutorialTopic? = topics.firstOrNull { it.id == id }

    fun search(query: String): List<TutorialHit> = TutorialSearch.search(categories, query)

    private fun start() = category("primeros-pasos", "Primeros pasos", "Qué es Shiori y cómo empezar", TutorialIcon.START) {
        topic("que-es", "Qué es Shiori", "Un lector y una biblioteca de manga, manhwa y manhua") {
            p("Shiori es una app para Android con la que buscas obras, las guardas en tu Biblioteca con su estado de lectura y las lees en español, también sin conexión.")
            p("Las obras se leen desde MangaDex (sin cuenta) o desde extensiones compatibles con Mihon que tú añades. Shiori no trae extensiones ni repositorios: decides tú de dónde lees.")
            p("Además lleva tu progreso capítulo a capítulo, avisa de capítulos nuevos, calcula qué día suele salir cada obra, descarga capítulos y, si quieres, sincroniza tu lista con MyAnimeList.")
            image("inicio", "Inicio de Shiori (datos de ejemplo).")
            tip("No hace falta ninguna cuenta para usar Shiori.")
        }
        topic("tipos", "Qué tipos de obras admite", "Manga, manhwa y manhua en español") {
            p("Shiori está pensado para manga (Japón), manhwa (Corea) y manhua (China), con capítulos en español de España y Latinoamérica.")
            p("Cada obra se clasifica por datos fiables (MangaDex, MyAnimeList o las etiquetas de la fuente), nunca solo por el nombre de la extensión o el idioma. Si no hay datos, queda «Sin clasificar».")
            p("Los cómics occidentales y las novelas (ligeras o web) no se muestran en Explorar ni en Inicio: son «Formato incompatible». Las adaptaciones a manga, manhwa o manhua de una novela sí se muestran.")
            tip("Si un formato está mal, puedes corregirlo en la ficha de la obra con «Corregir formato».")
        }
        topic(
            "instalar", "Instalación y actualización", "Descargar el APK y recibir versiones nuevas",
            revision = 2, changes = "Nueva numeración (1.1.0, 1.1.1…) y una sola versión publicada en GitHub.",
        ) {
            steps(
                "Descarga el archivo .apk de la última versión en la página de Shiori en GitHub (Releases): solo está publicada la última.",
                "Ábrelo en el móvil. Android pedirá permiso para instalar aplicaciones desde el navegador o el gestor de archivos: es el permiso normal para instalar fuera de Google Play.",
                "Abre Shiori. Requiere Android 8.0 o posterior.",
            )
            p("Cuando hay una versión nueva, Shiori muestra un aviso con «Actualizar ahora», «Más tarde» u «Omitir esta versión». Se descarga mostrando el porcentaje y se instala encima, sin perder nada: todas las versiones van firmadas con la misma llave.")
            p("Desde la 1.1.0 las versiones se llaman 1.1.0, 1.1.1, 1.2.0… La etiqueta de GitHub lleva además «-build» y un número interno: solo sirve para que Shiori, también las versiones 1.0.x, sepa que hay una más nueva.")
            go(SETTINGS_UPDATES)
        }
        topic("configuracion", "Configuración inicial", "Lo primero que conviene hacer") {
            steps(
                "Añade un repositorio de extensiones y elige qué extensiones en español instalar (botón + de Inicio). MangaDex funciona sin extensiones.",
                "Busca obras en Explorar y guárdalas en la Biblioteca con su estado.",
                "En Ajustes › Copias de seguridad elige una carpeta (por ejemplo Documentos/Shiori) para que las copias automáticas sobrevivan a desinstalar la app.",
                "Opcional: conecta MyAnimeList en Ajustes › MyAnimeList.",
                "Opcional: elige colores en Ajustes › Apariencia.",
            )
            go(EXTENSIONS)
            go(SETTINGS_BACKUP)
        }
        topic("permisos", "Permisos", "Qué pide Shiori y para qué") {
            p("Shiori pide muy pocos permisos:")
            steps(
                "Notificaciones (Android 13 o posterior): para avisarte de capítulos nuevos y de copias de seguridad. Si lo rechazas, Shiori sigue apuntando los capítulos nuevos y el Calendario funciona igual.",
                "Instalar aplicaciones: Android lo pide la primera vez que actualizas Shiori desde el propio aviso.",
                "Acceso a una carpeta: solo la que tú elijas para las copias de seguridad.",
            )
            p("Las extensiones no se instalan como apps ni reciben permisos propios: se guardan dentro de Shiori.")
        }
        topic("navegacion", "Navegación principal", "Las cinco pestañas y los accesos rápidos", revision = 3, changes = "Vuelven las cinco pestañas: Descubrir se ha retirado.") {
            p("La barra inferior tiene cinco pestañas:")
            steps(
                "Inicio: destacados, Continuar leyendo, tus novedades y descubrimientos. Arriba están los botones de Tutoriales (birrete), Personalizar inicio y Extensiones (+).",
                "Biblioteca: tus obras por estado, Historial, Resumen y Descargas.",
                "Explorar: busca y filtra obras en MangaDex y en tus extensiones.",
                "Calendario: qué día sale cada obra que sigues.",
                "Ajustes: todas las preferencias, también estos tutoriales.",
            )
            p("Tocar una obra abre su ficha: capítulos, estado, fuentes, descargas y publicación.")
            go(WELCOME)
        }
        topic("inicio", "Inicio y su personalización", "Secciones de Inicio y cómo ordenarlas", revision = 3, changes = "«Empieza aquí» lleva a Explorar, Extensiones y Tutoriales.") {
            p("Inicio reúne: Destacados (con «Leer ahora» y «Mi lista»), Continuar leyendo, Mi lista, Descubrimiento inteligente, Top 10 de hoy, Nuevos capítulos de tu biblioteca, Últimas actualizaciones y Explorar por género.")
            p("Mientras tu Biblioteca está vacía, arriba aparece «Empieza aquí» con accesos a Explorar, Extensiones y Tutoriales; desaparece en cuanto añades la primera obra. «Continuar leyendo» abre el capítulo por donde ibas.")
            image("inicio-empezar", "Inicio con la Biblioteca vacía: «Empieza aquí».")
            steps(
                "Pulsa el botón de Personalizar inicio (arriba a la derecha).",
                "Sube, baja u oculta cada sección.",
                "Guarda. «Restablecer» vuelve al orden original.",
            )
            tip("Desliza hacia abajo en Inicio para recargarlo.")
        }
    }

    private fun extensions() = category("extensiones", "Extensiones y repositorios", "Añadir, instalar y gestionar fuentes", TutorialIcon.EXTENSIONS) {
        topic("conceptos", "Fuente, extensión y repositorio", "Las tres piezas y en qué se diferencian") {
            p("Una fuente es una web o servicio con obras (MangaDex, o la web que lee una extensión).")
            p("Una extensión es un pequeño programa que sabe leer una fuente concreta. Shiori es compatible con las extensiones de Mihon (extensions-lib 1.6) y solo muestra las que tienen fuentes en español.")
            p("Un repositorio es una lista de extensiones publicada por terceros, con la llave con la que firma sus extensiones.")
            image("extensiones", "Extensiones › Primeros pasos.")
            warn("Shiori no trae, no recomienda ni revisa ningún repositorio. Que una dirección sea válida no significa que el repositorio sea seguro ni que esté autorizado.")
        }
        topic("buscar-repositorio", "Encontrar y evaluar un repositorio", "Cómo elegir uno con criterio") {
            p("Shiori no incluye recomendaciones: no hay ningún repositorio cuya seguridad, compatibilidad y condiciones de distribución se hayan podido comprobar de forma verificable. Por eso no se proponen direcciones concretas.")
            p("Para decidir si añades uno, comprueba:")
            steps(
                "Que lo publique alguien a quien conozcas o un proyecto con historial público (por ejemplo, la comunidad de Mihon).",
                "Que la dirección empiece por https:// y termine normalmente en index.min.json.",
                "Que publique su llave de firma: sin llave, Shiori no instala nada de él.",
                "Qué ofrece: al leerlo, Shiori dice cuántas extensiones tienen fuentes en español y cuántas son solo para adultos.",
                "Que las webs que leen sus extensiones te parezcan de confianza y que respetes las condiciones de cada web.",
            )
            tip("Añadir un repositorio no instala nada. Puedes añadirlo, mirar qué ofrece y quitarlo si no te convence.")
        }
        topic("anadir-repositorio", "Añadir un repositorio por su URL", "Pegar la dirección y comprobarla") {
            steps(
                "Pulsa + en Inicio (o Ajustes › Explorar y fuentes › Extensiones).",
                "En «Añadir un repositorio», pega la dirección. Opcionalmente, ponle un nombre.",
                "Pulsa «Comprobar y añadir».",
            )
            p("Antes de pedir nada, Shiori comprueba que la dirección sea https://, que tenga dominio y que no sea el archivo .apk de una extensión. Después lee el repositorio y dice qué ofrece.")
            image("repositorios", "Repositorios añadidos, con favorito y nombre.")
            go(EXTENSIONS)
        }
        topic("compatibilidad", "Comprobar la compatibilidad", "Qué significa cada estado") {
            p("En «Instaladas», cada extensión muestra su estado: operativa, sin comprobar, error de conexión, tiempo agotado, error de búsqueda o de capítulos, incompatible, suspendida o desactivada por ti.")
            steps(
                "Usa los filtros (Operativas, Suspendidas, Con errores, Deshabilitadas, Incompatibles, Pendientes).",
                "«Comprobar las que se ven» o «Comprobar todas» las revisan en segundo plano, 4 a la vez, con progreso y cancelación.",
                "Toca una extensión para ver el motivo, «Volver a comprobar» o «Copiar informe» (sin datos personales).",
            )
            p("Solo una incompatibilidad confirmada desactiva una extensión sola; nunca se desinstala sola. «Motor de extensiones» prueba con una extensión incluida que todo el motor funciona.")
        }
        topic("instalar", "Instalar una extensión", "Una a una o todas a la vez") {
            steps(
                "En Extensiones, abre «Disponibles en español».",
                "Pulsa «Instalar» en la que quieras, o «Instalar todas» (pide confirmación).",
                "Sus obras aparecen en Explorar al momento.",
            )
            p("Cada extensión se instala solo si está firmada con la llave que publica su repositorio, y se guarda en la carpeta privada de Shiori (sin root ni Shizuku). «Actualizar» o «Actualizar todo» instalan versiones nuevas, que deben venir firmadas con la misma llave.")
        }
        topic("idiomas", "Selección de idiomas", "Español de España y de Latinoamérica") {
            p("En «Idiomas de las fuentes» eliges qué variantes de español quieres (es, es-419). Debe quedar al menos un idioma activado.")
            p("Shiori solo lista extensiones y capítulos en español.")
        }
        topic("activar", "Habilitar y deshabilitar extensiones", "Sin perder biblioteca ni progreso") {
            steps(
                "En «Instaladas», toca el interruptor de una extensión para activarla o desactivarla.",
                "Para varias a la vez: filtra o busca y usa «Activar las que se ven» o «Desactivar las que se ven» (con confirmación).",
            )
            p("Una extensión desactivada no se carga ni se consulta, pero tu biblioteca y tu progreso no cambian.")
        }
        topic("prioridades", "Prioridades de las fuentes", "Principal, secundaria, normal o excluida") {
            p("En Ajustes › Explorar y fuentes › Fuentes de búsqueda eliges la prioridad de cada fuente:")
            steps(
                "Principal: se consulta siempre, también en la búsqueda rápida.",
                "Secundaria: se suma en la búsqueda ampliada.",
                "Normal: solo en la exhaustiva.",
                "Excluida: no se consulta en Explorar (sigue instalada).",
                "Formato incompatible o Mixta: para fuentes de cómics occidentales o novelas, o que mezclan formatos.",
            )
            go(SETTINGS_EXPLORE)
        }
        topic("seguridad", "Seguridad y firmas", "Cómo protege Shiori lo que instalas") {
            steps(
                "Solo se admiten repositorios https://.",
                "Cada extensión debe estar firmada con la llave que publica su repositorio; las actualizaciones, con la misma llave que la versión instalada.",
                "Las extensiones se ejecutan dentro de Shiori, sin permisos propios.",
                "Si una extensión falla, se aísla sin cerrar la app; tras varios cierres seguidos Shiori arranca en modo seguro.",
            )
            image("repositorios-seguridad", "Extensiones › Seguridad y compatibilidad.")
            warn("Una firma correcta garantiza que la extensión viene de ese repositorio, no que el repositorio o la web sean de fiar.")
        }
        topic("favoritos", "Repositorios favoritos", "Qué hace la estrella") {
            p("Marca un repositorio con la estrella para hacerlo favorito. Si dos repositorios ofrecen la misma extensión, se usa la del favorito. «Solo favoritos» filtra la lista.")
            p("También puedes renombrar un repositorio con el lápiz o quitarlo con la papelera: lo ya instalado sigue funcionando.")
        }
        topic("exportar", "Importar y exportar la configuración", "Llevar tus fuentes a otro móvil") {
            steps(
                "En Extensiones, «Exportar lista» guarda tus repositorios (nombre, favorito y llave), las extensiones instaladas y los idiomas.",
                "En el otro móvil, «Importar lista» lo recupera.",
            )
            p("Al importar se vuelve a comprobar cada dirección y su llave: si la llave cambió, ese repositorio no se añade. Las extensiones nunca van dentro del archivo: se descargan de nuevo y se comprueba su firma.")
        }
        topic("eliminar", "Eliminar extensiones", "Desinstalar sin perder tus obras") {
            steps(
                "Toca la extensión en «Instaladas» y pulsa «Desinstalar».",
                "Para todas: «Desinstalar todas» (pide confirmación).",
            )
            p("Tus obras, progreso e historial se conservan: cada obra tiene su propia identidad en Shiori. Si vuelves a instalar la extensión, siguen ahí.")
        }
        topic("falla", "Qué hacer si una extensión falla", "Pasos ordenados") {
            steps(
                "Mira su estado en «Instaladas»: el motivo dice si es la conexión, la web (caída o protegida por Cloudflare) o una incompatibilidad.",
                "Pulsa «Volver a comprobar».",
                "Busca una actualización («Buscar actualizaciones»).",
                "Si la obra existe en otra fuente, cámbiala desde su ficha (ver Fuentes y comparaciones).",
                "Si sigue fallando, «Copiar informe» y envíalo a quien mantiene la extensión.",
            )
            tip("Un tiempo agotado solo suspende la extensión un rato de las búsquedas en muchas fuentes; no la desactiva.")
        }
    }

    private fun explore() = category("explorar", "Explorar y búsqueda", "Encontrar obras y filtrarlas", TutorialIcon.EXPLORE) {
        topic("rapida", "Búsqueda rápida", "La más ligera") {
            p("En Explorar, con «Todas las fuentes» elegido, escribe el título y elige la modalidad «Rápida»: solo consulta los proveedores principales.")
            p("La obra cuyo título (o título alternativo) coincide con lo escrito sale primero.")
            image("explorar", "Explorar con resultados de ejemplo.")
            go(EXPLORE)
        }
        topic("ampliada", "Búsqueda ampliada", "La de serie") {
            p("«Ampliada» consulta los proveedores principales y los secundarios. Es la modalidad por defecto.")
            p("Los resultados aparecen según llegan, con un recuento de fuentes: con resultados, sin resultados, con error, sin respuesta a tiempo y pendientes.")
        }
        topic("exhaustiva", "Búsqueda exhaustiva", "Todas las fuentes activadas") {
            p("La exhaustiva consulta todas las fuentes activadas y compatibles. No se guarda como modalidad: se pide cada vez con «Buscar en todas», porque tarda más y hace más peticiones.")
        }
        topic("limites", "Diferencias entre modalidades", "Límites y cómo leer los resultados") {
            steps(
                "Rápida: menos fuentes, respuesta inmediata.",
                "Ampliada: equilibrio entre rapidez y cobertura.",
                "Exhaustiva: máxima cobertura, más lenta.",
            )
            p("Que una fuente no responda no significa que no tenga la obra. Las fuentes que fallan o tardan se saltan durante la sesión. «¿Qué fuentes?» explica cuántas se consultan y por qué.")
            go(SETTINGS_EXPLORE)
        }
        topic("generos", "Géneros y formatos", "Filtrar por tipo, género y estado") {
            steps(
                "Pulsa «Géneros y filtros».",
                "Elige formato (Manga, Manhwa, Manhua), géneros, estado y orden (Populares, Actualizados, Mejor valorados, Nuevos).",
                "Con una extensión elegida, se ven sus propios géneros y filtros.",
            )
            p("En «Todas las fuentes», MangaDex filtra en su servidor y las obras de las extensiones se filtran en el móvil con lo que dice cada fuente; un aviso explica lo que no se puede filtrar.")
        }
        topic("adultos", "Filtro +18", "Excluir, Todos o Solo +18") {
            p("El contenido +18 está desactivado de serie. Para permitirlo, actívalo en Ajustes › Explorar y fuentes (o «Mostrar +18» en Extensiones) y confirma tu edad.")
            p("Después, el selector +18 de Explorar tiene tres modos: Excluir +18 (rojo), Todos (verde) y Solo +18 (amarillo; solo obras clasificadas como adultas con seguridad). Se recuerda.")
            p("+18 quiere decir contenido sexual, no madurez: géneros como violencia, gore, romance o ecchi no bastan por sí solos.")
            go(SETTINGS_EXPLORE)
        }
        topic("modos", "Modos Equilibrado y Estricto", "Qué pasa con las obras sin clasificar") {
            p("Con «Excluir +18»:")
            steps(
                "Equilibrado (de serie): oculta las obras identificadas como adultas y muestra las que no se sabe.",
                "Estricto: oculta también las que no se sabe.",
            )
            p("El filtro nunca quita obras ni progreso de tu Biblioteca.")
        }
        topic("desconocidos", "Resultados desconocidos", "«Sin comprobar», «Sin clasificar» y errores") {
            steps(
                "«Sin comprobar»: aún no se sabe cuántos capítulos en español tiene; nunca se muestra 0 si no se sabe.",
                "«Sin clasificar»: no hay datos fiables de su formato.",
                "Una fuente con error o sin respuesta no se cuenta como «sin resultados».",
            )
            p("En Ajustes › Explorar y fuentes › Calidad de resultados puedes ocultar obras sin portada, con 0 capítulos confirmados (de serie), sin comprobar o de formato desconocido.")
        }
        topic("presentacion", "Cuadrícula o lista", "Cómo se ven los resultados de Explorar") {
            p("El botón de visualización, a la derecha del buscador, cambia los resultados entre cuadrícula de 2, 3 (de serie) o 4 columnas y lista. La lista muestra una portada pequeña con el título y los datos de cada obra.")
            p("Explorar recuerda su visualización aunque cierres la app, sin cambiar la de la Biblioteca. También se cambia en Ajustes › Biblioteca › Visualización y va en las copias de seguridad.")
            image("explorar-lista", "Explorar en lista (datos de ejemplo).")
            go(EXPLORE)
        }
        topic("agrupacion", "Agrupación de obras", "La misma obra en varias fuentes") {
            p("Cuando hay pruebas (identidad de Shiori, MyAnimeList, título exacto con un autor en común), la misma obra en varias fuentes sale en una sola tarjeta «en N fuentes».")
            p("Nunca se agrupa solo por parecido del título: una obra y su spin-off con el mismo comienzo quedan aparte.")
        }
    }

    private fun library() = category("biblioteca", "Biblioteca", "Tus obras, estados, historial, valoraciones y reseñas", TutorialIcon.LIBRARY) {
        topic(
            "anadir", "Añadir y quitar obras", "Guardar una obra con su estado",
            revision = 2,
            changes = "Quitar ahora se hace con «Quitar…»: eliges de dónde (Shiori, MyAnimeList o los dos) y ves qué se conserva.",
        ) {
            steps(
                "Abre la ficha de una obra y pulsa «Guardar en la biblioteca».",
                "Elige su estado.",
                "Para quitarla: en la ficha, pulsa el botón de su estado y «Quitar…»; eliges de dónde quitarla y ves qué se conserva. Para varias a la vez, «Gestionar lista» en la Biblioteca (solo de Shiori).",
            )
            p("Quitar una obra de la Biblioteca no borra nada tuyo: progreso, historial, valoración, reseña, marcadores, notas y descargas se quedan, y vuelven si la añades otra vez.")
            p("Al leer un capítulo, la obra entra sola en «Leyendo» (si estaba en Plan para leer, Pausado o Abandonado, se mueve; Completado se respeta).")
            image("biblioteca", "Biblioteca en cuadrícula (obras de ejemplo).")
        }
        topic("pestanas", "Las pestañas de la Biblioteca", "Cinco iconos arriba, en el mismo orden") {
            p("Arriba, la Biblioteca tiene cinco apartados, cada uno con su icono y en este orden, de izquierda a derecha:")
            steps(
                "Libro abierto: Biblioteca, tus obras por estado.",
                "Carpeta: Colecciones.",
                "Reloj: Historial, lo leído por días.",
                "Flecha hacia abajo con una línea: Descargas.",
                "Barras de menor a mayor: Resumen, tus estadísticas.",
            )
            image("biblioteca", "Los cinco iconos de arriba de la Biblioteca; el abierto, en el color de acento (obras de ejemplo).")
            p("Mantén pulsado un icono para ver su nombre; el lector de pantalla también lo dice. El apartado abierto se marca con el color de acento y la línea de debajo. También puedes deslizar a izquierda o derecha para cambiar de apartado.")
            go(LIBRARY)
        }
        topic("colecciones", "Colecciones", "Agrupar tus obras: manuales e inteligentes") {
            p("En Biblioteca › «Colecciones» agrupas tus obras como quieras. Una obra puede estar en varias colecciones a la vez y nunca se duplica en la Biblioteca.")
            steps(
                "«Manual»: tú eliges qué obras están y en qué orden.",
                "«Inteligente»: pones condiciones (estado de lectura, formato, géneros, estado de publicación, tu valoración, capítulos pendientes, progreso, descargas…) y entran solas las obras que las cumplen; salen cuando dejan de cumplirlas.",
            )
            p("Las colecciones usan solo lo guardado en el teléfono: no buscan nada en internet ni cambian tus obras. Entran en las copias de seguridad.")
            go(LIBRARY)
        }
        topic(
            "colecciones-manuales", "Colecciones manuales", "Crear, añadir, quitar y ordenar",
            revision = 2,
            changes = "Nuevo «Añadir obras»: eliges varias obras de tu Biblioteca, con búsqueda, desde la propia colección.",
        ) {
            steps(
                "Biblioteca › «Colecciones» › «Nueva colección» › «Manual»: pon un nombre (y, si quieres, descripción, icono y color).",
                "«Añadir obras» (en la colección vacía o en sus opciones, ⋮): sale tu Biblioteca con una búsqueda por título; marca todas las que quieras y pulsa «Añadir (N)». Las que ya están salen marcadas.",
                "También desde fuera: en la ficha, «Colecciones · Añadir a una colección»; o en la Biblioteca, mantén pulsada una obra, marca varias y pulsa «Añadir a colección» (el icono de lista con un +). También puedes crear desde ahí una colección nueva con esas obras.",
                "Para quitar una obra: dentro de la colección, en sus opciones, «Quitar». Solo sale de esa colección; sigue en tu Biblioteca y en las demás.",
                "Para cambiar el orden: «Orden personalizado» y «Cambiar el orden a mano», con las flechas «Subir» y «Bajar».",
            )
        }
        topic(
            "colecciones-inteligentes", "Colecciones inteligentes", "Reglas, combinaciones y exclusiones",
            revision = 2,
            changes = "Editor nuevo: «Cumplir todas» y «Cumplir cualquiera» arriba, «Añadir condición» debajo y cada condición en una tarjeta que se despliega.",
        ) {
            steps(
                "«Nueva colección» › «Inteligente» › «Siguiente: condiciones».",
                "Arriba eliges «Cumplir todas» (entran las obras que cumplen cada condición) o «Cumplir cualquiera» (las que cumplen al menos una). Debajo, «Añadir condición» abre la lista de lo que se puede mirar; la nueva sale la primera y desplegada. Justo debajo se ve cuántas obras entrarían.",
                "Cada condición es una tarjeta. Contraída dice su resumen (por ejemplo, «Formato · Manga») y «Incluir» o «Excluir»: tócalo para cambiarlo. Toca el resumen para desplegarla y cambiar lo elegido, invertirla («Las obras NO deben cumplirla») o quitarla (papelera). Al contraerla se conserva lo elegido.",
                "«Vista previa», al final, enseña qué obras entrarían antes de guardar. Puedes guardarla aunque ahora no entre ninguna: se llenará sola.",
            )
            image("coleccion-editor", "El editor: la primera condición desplegada y la segunda contraída (obras de ejemplo).")
            p("Ya no se pueden añadir condiciones de autor o artista (se retiró la búsqueda por autor). Una colección que ya tenía una la sigue aplicando igual, sin poder invertirla, para no cambiar su contenido sin avisar; puedes quitarla si quieres.")
            p("Las obras sin un dato no cumplen esa condición ni su contraria: sin nota no es un 0, sin datos de capítulos no es «al día», y si no se sabe el estado de publicación solo entra si eliges «Estado por confirmar». Los capítulos pendientes cuentan solo capítulos de la historia.")
            p("Si sacas a mano una obra que cumple las condiciones («Excluir»), queda en «Obras excluidas» de esa colección y no vuelve sola. «Recuperar» la devuelve.")
        }
        topic("colecciones-gestion", "Gestionar colecciones", "Editar, buscar, filtrar y eliminar") {
            steps(
                "En las opciones de una colección: «Editar nombre, icono y color», «Editar condiciones» (inteligentes) o «Eliminar colección».",
                "Eliminar una colección borra solo la colección: las obras, su progreso y las demás colecciones no cambian.",
                "Arriba puedes «Buscar colecciones» y elegir «Todas», «Manuales» o «Inteligentes». Dentro de una colección, «Buscar en esta colección» y los filtros son temporales: no cambian la colección.",
            )
            p("Si una obra cambia de fuente de lectura o se restaura una copia, sigue en sus colecciones.")
        }
        topic(
            "estado-editorial", "Estado de publicación en las tarjetas", "Si la obra sigue saliendo, separado de tu estado de lectura",
            revision = 2,
            changes = "Al vincular una obra con MyAnimeList, su estado se actualiza al momento en las etiquetas, filtros, colecciones inteligentes y Calendario.",
        ) {
            p("Cada tarjeta de la Biblioteca lleva abajo una etiqueta con el estado de la publicación original: En publicación, Finalizada, Cancelada, En hiatus, En pausa indefinida, Entre temporadas, Pendiente de publicación o Estado por confirmar. Es el mismo dato que el filtro «Estado de publicación», las colecciones inteligentes, el Calendario y la ficha.")
            p("Con poco sitio (4 columnas, pantalla estrecha o letra grande) se abrevia: «En curso», «Acabada», «Parada» (pausa indefinida), «Descanso» (entre temporadas), «Próxima», «¿Estado?». TalkBack lee siempre el nombre entero.")
            p("Sale de MyAnimeList (con la obra vinculada y confirmada), MangaUpdates, MangaDex o la fuente, por ese orden de fiabilidad. Si solo la fuente la da por terminada (puede ser solo que terminó su traducción), queda «Estado por confirmar» hasta que lo diga un catálogo (MyAnimeList, MangaUpdates, MangaDex) o tú. Si los catálogos no coinciden, queda «Por confirmar: catálogos en desacuerdo». En la ficha › Publicación ves de dónde sale y puedes corregirlo a mano.")
            p("En cuanto vinculas la obra con MyAnimeList (sola o a mano), Shiori trae su estado y lo cambia a la vez en la etiqueta, el filtro, las colecciones inteligentes, la ficha y el Calendario, sin esperar a la siguiente revisión. Lo que hayas corregido tú a mano sigue mandando.")
            tip("No tiene nada que ver con tu estado de lectura: una obra puede estar «Pausada» por ti y «En publicación». Tampoco con la traducción: que la fuente diga «en curso» o «completa» suele hablar de su traducción, por eso cuenta menos que un catálogo.")
        }
        topic(
            "portadas", "Portadas", "Recuperar o cambiar la portada sin cambiar de fuente",
            revision = 3,
            changes = "«Volver a buscar portadas» vuelve a pedir la ficha de tu fuente y distingue «solo la actual» de «ninguna».",
        ) {
            p("La portada no depende de la fuente en la que lees. Si tu fuente no da portada, Shiori busca una en este orden: la que elegiste tú, la última buena guardada, la de la fuente activa, la de MyAnimeList (si la obra está vinculada y confirmada), la de otras fuentes vinculadas a la obra y la de otros catálogos. Nunca se usa la de otra obra parecida, una novela o un spin-off.")
            steps(
                "Para elegir otra: en la ficha, toca la portada › elige una de las portadas compatibles › «Usar esta portada». Solo cambia la imagen: la fuente de lectura, los capítulos y tu progreso no cambian.",
                "«Volver a la portada automática» deshace tu elección.",
                "«Volver a buscar portadas» hace una búsqueda nueva y más amplia: vuelve a pedir la ficha de tu fuente (con su portada actual y los títulos alternativos de su descripción) y busca con todos los títulos de la obra, también en otros idiomas y aunque no esté vinculada con MyAnimeList. Úsala si no sale ninguna o falta la que buscas.",
            )
            p("El selector dice qué pasó: que no hay otras portadas compatibles y solo está la actual, que no hay ninguna compatible, que no se pudo recargar la ficha de la fuente, que la búsqueda no terminó, que no hubo conexión, que un catálogo no respondió, que una imagen no se pudo cargar o que la identidad con MyAnimeList está por confirmar. Una portada que eliges tú se queda hasta que la cambies o vuelvas a la automática.")
            p("Una portada buena no se pierde si una actualización llega vacía o sin conexión, y se guarda para verla sin internet. Las obras que ya tenías sin portada se completan poco a poco, sin consultas masivas.")
        }
        topic("estados", "Estados de lectura", "Leyendo, Pausado, Plan para leer, Completado y Abandonado") {
            steps(
                "Leyendo: lo que sigues ahora. Sale en el Calendario y recibe avisos.",
                "Pausado: lo dejaste un tiempo. En el Calendario solo si lo activas.",
                "Plan para leer: pendiente de empezar.",
                "Completado: terminado.",
                "Abandonado: no lo vas a seguir.",
            )
            p("El menú de estados de la Biblioteca dice cuántas obras tienes en cada uno. El estado de lectura es tuyo: no es el de publicación de la obra (En publicación, Finalizada…), que se filtra aparte.")
            p("El orden de las secciones se cambia en Ajustes › Biblioteca.")
            go(SETTINGS_LIBRARY)
        }
        topic(
            "visualizacion", "Cuadrículas, listas y tarjetas", "2, 3 o 4 columnas, o lista, y qué dice cada tarjeta",
            revision = 3,
            changes = "Las tarjetas muestran también tu valoración en Shiori (★ y la nota).",
        ) {
            p("Usa el botón de visualización de la Biblioteca o Ajustes › Biblioteca › Visualización para elegir cuadrícula de 2, 3 (de serie) o 4 columnas, o lista.")
            steps(
                "Arriba de la portada: el formato, «NUEVO» si hay capítulos nuevos hoy y «SIN FUENTE» si aún no tiene dónde leerse.",
                "Abajo de la portada: tu valoración en Shiori (★ 8,5) si la tiene, «N por leer» (los capítulos que te quedan según la numeración de su fuente) y el icono de descarga si tienes capítulos descargados para leer sin conexión.",
                "Debajo: el título, por dónde vas y el botón para continuar.",
            )
            tip("Si no se sabe cuántos capítulos tiene la obra (por ejemplo, porque aún no tiene fuente), no se pone «por leer»: no se sabe, que no es lo mismo que 0.")
            image("biblioteca", "Biblioteca en cuadrícula (obras de ejemplo).")
        }
        topic(
            "filtros", "Búsqueda y filtros", "Por título o alias, estado, formato, género, publicación, pendientes, descargas y valoración",
            revision = 5,
            changes = "Se retiraron la búsqueda y el filtro por autor o artista: la búsqueda vuelve a ser solo por títulos y alias.",
        ) {
            p("La búsqueda encuentra la obra por su título, por sus títulos alternativos (los de MyAnimeList y los de sus fuentes) y por los alias que le hayas puesto. Da igual las tildes y las mayúsculas.")
            steps(
                "Arriba: estado (con cuántas obras hay en cada uno) y formato (Manga, Manhwa, Manhua u Otros, el mismo que se ve en la tarjeta).",
                "«Más filtros»: géneros (las que tienen todos los elegidos), estado de publicación, capítulos pendientes (con pendientes, al día o sin datos), descargas (con o sin capítulos descargados) y tu valoración (valoradas, sin valorar, 9 o más, 8 o más, 7 o más, 5 o más o menos de 5).",
                "Los filtros puestos se ven debajo de «Más filtros», cada uno con su X para quitarlo.",
                "«Quitar filtros» los quita todos; la búsqueda y el orden se quedan como estaban.",
            )
            p("El filtro de valoración usa tu valoración en Shiori, no la de MyAnimeList. Una obra sin valorar no entra en «menos de 5»: sin valorar no es una nota baja.")
            tip("Filtrar no busca nada en internet: usa lo guardado en el teléfono. Y los filtros +18 y de calidad de Explorar nunca esconden obras de tu Biblioteca.")
            image("biblioteca-filtros", "«Más filtros» con un filtro elegido (obras de ejemplo).")
            go(LIBRARY)
        }
        topic(
            "orden", "Ordenamiento", "Cómo ordenar tus obras",
            revision = 3,
            changes = "Nuevo criterio «Tu valoración»: mejor o peor valoradas primero, con las sin valorar al final.",
        ) {
            p("En el botón de orden elige el criterio y, debajo, la dirección (por ejemplo, «Título A–Z» o «Título Z–A»):")
            steps(
                "Actividad reciente: las que tienen capítulos nuevos hoy primero; luego lo último leído o cambiado.",
                "Título, Fecha en que se añadió y Última lectura.",
                "Último capítulo conocido: por la fecha del último capítulo en español.",
                "Capítulos pendientes y Progreso (cuánto llevas leído).",
                "Tu valoración: la de Shiori de cada obra (mejor o peor valoradas primero).",
            )
            p("Lo que no se sabe (una obra que nunca has leído, sin datos de capítulos o sin valorar) va siempre al final, en las dos direcciones. Con empate, se ordenan por título.")
            p("El orden elegido se recuerda y va en las copias de seguridad. El orden de las secciones de estado (por ejemplo, poner Plan para leer antes que Leyendo) se cambia aparte, en Ajustes › Biblioteca › Orden de las secciones.")
            go(SETTINGS_LIBRARY)
        }
        topic(
            "historial", "Historial", "Lo que has leído, por días",
            revision = 2,
            changes = "Ahora se puede buscar y filtrar, y «Leído» sale del registro de capítulos leídos. El Resumen tiene su propio tema.",
        ) {
            p("En Biblioteca › Historial ves lo leído por días (Hoy, Ayer y las fechas anteriores), también sin conexión. Cada fila es una obra de ese día con su último capítulo, por qué página ibas o «Leído», el formato y la hora; «y N capítulos más» si abriste varios.")
            steps(
                "Toca la fila para seguir leyendo ese capítulo, o la portada para abrir la ficha.",
                "Busca por el título, un título alternativo o un alias tuyo.",
                "Filtra: Todo, Terminados o A medias.",
                "La X quita esa fila; «Borrar todo» vacía la lista.",
            )
            p("«Leído» aparece cuando el capítulo consta como leído (según el criterio de Ajustes › Lector, o si lo marcaste a mano). Llegar a la última página no basta si tu criterio pide otra cosa: entonces verás la página.")
            tip("Borrar el historial solo borra esta lista: se conservan el progreso, los capítulos leídos, los marcadores, las notas, las descargas, la Biblioteca y el Resumen.")
            image("historial", "Historial con búsqueda y filtros (obras de ejemplo).")
            go(LIBRARY)
        }
        topic(
            "resumen", "Resumen",
            "Tu biblioteca y tu lectura en números, con accesos a cada grupo",
            revision = 3,
            changes = "Arriba eliges Resumen, Actividad u Objetivos. Nuevos: terminadas, con reseña, con marcadores, de dónde vienen tus capítulos, estado de publicación y tus notas; al volver de un grupo recuperas tus filtros.",
        ) {
            p("Biblioteca › Resumen (icono de barras) cuenta lo guardado en el teléfono, sin conexión ni cuentas. Arriba eliges: Resumen (tu biblioteca), Actividad (lo que lees por periodos) u Objetivos (metas que tú creas).")
            steps(
                "Tu biblioteca: obras, terminadas, al día, capítulos por leer, obras sin dato (no se sabe su último capítulo; no cuentan como 0), lo descargado con lo que ocupa, obras valoradas (con su media) y sin valorar, con reseña y con marcadores.",
                "Tu lectura: capítulos leídos, tiempo leyendo (con la media por día y por semana), días leyendo y rachas.",
                "«De dónde vienen tus capítulos leídos»: en el lector, marcados a mano, traídos de MyAnimeList o de una copia de seguridad, más las relecturas y lo leído sin conexión.",
                "Por estado de lectura, por estado de publicación, por formato, géneros favoritos y tus notas (cuántas obras tienen cada nota).",
            )
            p("Toca un dato para ver esas obras: abre la Biblioteca solo con ellas y arriba sale «← Volver al Resumen» con el nombre del grupo. Al volver (con ese botón, con Atrás o al pasar a Resumen) recuperas los filtros que tenías antes. Lo descargado abre Descargas.")
            tip("Cada obra cuenta una vez aunque la leas en varias fuentes o esté vinculada a MyAnimeList. Lo descargado no incluye la caché temporal de imágenes ni lo que está en cola o con error.")
            image("resumen", "Resumen (obras de ejemplo).")
            go(LIBRARY)
        }
        topic("estadisticas-periodos", "Actividad por periodos", "Hoy, esta semana, este mes, los últimos 30 días o las fechas que elijas") {
            p("En Biblioteca › Resumen › Actividad eliges el periodo con las fichas de arriba: Hoy, Esta semana, Este mes, Este año, Últimos 7 días, Últimos 30 días, Todo el historial o «Personalizado» (abre un calendario, «Elige el periodo»; no deja elegir días futuros).")
            steps(
                "Las cifras (capítulos, tiempo, días con lectura y obras leídas) son solo de ese periodo.",
                "Debajo de cada cifra sale la diferencia con el periodo anterior equivalente, por ejemplo «+5 (+100 %)» o «igual».",
                "Una línea explica con qué se compara: esta semana se compara con los mismos días de la semana pasada (de lunes al mismo día); este mes y este año, igual; los últimos 7 o 30 días y las fechas elegidas, con el mismo número de días justo antes; hoy, con el día de ayer entero.",
            )
            p("El porcentaje solo sale si antes hubo algo: de 0 a 5 se dice «+5», sin un «+∞ %». Si el periodo anterior es de antes de tu primer dato, no se compara («Sin datos guardados de…: no se compara»): no se inventa un cero.")
            tip("Las semanas empiezan en lunes y los días cambian a medianoche, con la hora de tu teléfono (también con el cambio de horario).")
            go(LIBRARY)
        }
        topic("estadisticas-graficos", "Gráficos de actividad", "Barras por día, semana o mes, mapa de actividad y rachas") {
            p("En Actividad, el gráfico enseña el periodo elegido en barras. Cambia entre Capítulos y Tiempo, y entre Día, Semana y Mes.")
            steps(
                "Toca una barra: debajo sale su valor exacto (por ejemplo «lun 14 dic: 3 capítulos · 25 min»).",
                "Con muchas barras (más de 31) el gráfico se desliza de lado.",
                "Más abajo, el mapa de actividad del último año: cuanto más intenso el color, más leíste; toca un día para ver sus capítulos, relecturas y tiempo.",
                "Rachas: la actual (días seguidos hasta hoy o ayer) y la mejor.",
            )
            tip("TalkBack lee cada barra con su fecha y su valor. No hay animaciones decorativas: el gráfico se dibuja de una vez.")
            image("estadisticas-actividad", "Actividad de los últimos 7 días con una barra elegida (obras de ejemplo).")
            go(LIBRARY)
        }
        topic("estadisticas-clasificaciones", "Clasificaciones", "Qué obras, géneros y formatos lees más y valoras mejor") {
            p("Al final de Actividad, para el periodo elegido: obras con más capítulos, obras con más tiempo, actividad más reciente, mejor valoradas, géneros más leídos, géneros mejor valorados y formatos más leídos.")
            steps(
                "Toca una obra para abrir su ficha.",
                "Las mejor valoradas usan tu nota principal (la misma que la Biblioteca). Las obras sin valorar no cuentan, y se dice sobre cuántas obras valoradas se calcula.",
                "Un género necesita al menos 2 obras valoradas para salir entre los mejor valorados (con 1 sola no sería una media); a su lado sale cuántas lleva.",
            )
            p("Solo cuentan las obras que siguen en tu Biblioteca.")
            image("estadisticas-clasificaciones", "Clasificaciones (obras de ejemplo).")
            go(LIBRARY)
        }
        topic("estadisticas-obra", "Estadísticas de una obra", "«Tus estadísticas» en la ficha") {
            p("En la ficha, toca «Tus estadísticas» para desplegarla. Se calcula al abrirla, así que no retrasa la ficha.")
            steps(
                "Capítulos leídos (todos los que constan) y sin leer en la fuente que estás viendo.",
                "Leídos en el lector y relecturas (solo si se sabe con certeza que lo volviste a leer).",
                "Primera lectura y última vez que la abriste.",
                "Tiempo leyendo, días con lectura y lo de los últimos 30 días.",
            )
            p("El tiempo por obra se apunta desde esta versión. Lo leído antes cuenta en el total del día pero no se reparte entre obras, porque no se guardó de qué obra era: no se inventa.")
            image("estadisticas-obra", "«Tus estadísticas» desplegada (datos de ejemplo).")
            go(LIBRARY)
        }
        topic(
            "objetivos", "Objetivos de lectura", "Metas opcionales de capítulos, minutos, días u obras",
            revision = 2,
            changes = "Recordatorios opcionales (desactivados de serie) en Ajustes › Calendario y avisos.",
        ) {
            p("En Biblioteca › Resumen › Objetivos creas metas tuyas. No hay ninguna puesta de serie y no pasa nada si no la cumples. Los recordatorios están desactivados de serie: si los quieres, actívalos en Ajustes › Calendario y avisos › Tipos de aviso › Recordatorios de objetivos (mira «Recordatorios de objetivos» en Calendario y notificaciones).")
            steps(
                "Toca «Nuevo objetivo». Elige qué contar: capítulos, minutos leyendo, días con lectura u obras terminadas.",
                "Elige cuánto y cada cuánto: cada día, cada semana, cada mes, cada año o unas fechas concretas. Ponle nombre si quieres (si no, se le pone uno).",
                "Cada objetivo dice cuánto llevas, cuánto falta, las fechas y los días que quedan, y los resultados de los periodos anteriores.",
                "Editar cambia la meta y recalcula su historial. Pausar deja de contar en ese mismo momento y Reanudar vuelve a contar desde que lo pulsas: lo que leas mientras está en pausa sigue en tu actividad, pero no en el objetivo (los periodos pausados enteros no salen en el historial). Finalizar lo cierra en ese momento con lo hecho hasta entonces y lo pasa al historial; no se puede reanudar.",
                "Eliminar pide confirmación y borra el objetivo y su historial; tus lecturas, tiempos y estadísticas no cambian.",
            )
            p("Un objetivo de días necesita un periodo de más de un día (no se puede pedir «3 días» en un solo día). Un objetivo de fechas concretas termina solo tras su último día.")
            image("estadisticas-objetivos", "Dos objetivos en curso (datos de ejemplo).")
            go(LIBRARY)
        }
        topic("estadisticas-interpretar", "Cómo leer tus estadísticas", "Qué cuenta como lectura y qué no") {
            p("Las estadísticas solo cuentan lo que pasó en este teléfono, con estas reglas:")
            steps(
                "Un capítulo leído en el lector cuenta el día que lo leíste, una sola vez aunque lo abras varias veces o lo leas en otra fuente.",
                "Marcarlo a mano cuenta como leído, pero no como actividad de ese día; también «Marcar como leído» en el lector si llegaste al final de un salto. Si después lo lees en el lector, ese día sí cuenta.",
                "Lo que trae MyAnimeList (por ejemplo, importar 200 capítulos) cuenta como leído pero nunca como actividad de un día: no llena tu gráfico ni tus rachas.",
                "Volver a leer un capítulo ya leído en el lector es una relectura: va aparte.",
                "El tiempo se cuenta solo mientras el lector se ve: pasar página, deslizar o tocar es leer; si lo dejas quieto, cuenta como mucho 3 minutos desde el último toque y luego se detiene. Al bloquear la pantalla o salir deja de contar. Una sesión que pasa de medianoche se reparte entre los dos días.",
            )
            p("Los datos de antes de esta versión se conservan tal cual: había un tiempo por día y los capítulos leídos con su hora. Lo que no se guardaba (de qué obra era el tiempo, qué capítulos marcaste a mano, qué obras terminaste) no se reconstruye ni se estima; por eso las obras terminadas no se comparan con periodos de antes de esta versión.")
            tip("Nada de esto sale del teléfono: no se envía a MyAnimeList ni a ningún servidor.")
            go(LIBRARY)
        }
        topic("estadisticas-copias", "Estadísticas y copias de seguridad", "Qué se guarda en la copia y qué pasa al restaurar") {
            p("La copia de seguridad incluye tus capítulos leídos con su hora y si fue sin conexión, el tiempo por día y por obra, el origen de cada capítulo (a mano, MyAnimeList, relectura) y tus objetivos.")
            steps(
                "Restaurar dos veces la misma copia no duplica nada: cada capítulo, día y objetivo se junta con lo que ya tienes, quedándose con el valor mayor.",
                "Una copia de una versión anterior se puede restaurar: lo que traiga cuenta como leído «desde una copia», no como actividad del día en que la restauras.",
                "Quitar una obra de la Biblioteca borra sus datos de lectura; el tiempo total de cada día se conserva.",
            )
            go(LIBRARY)
        }
        topic("valoracion-rapida", "Valoración rápida", "Una nota de 1 a 10 desde la ficha") {
            p("En la ficha de la obra, toca «Sin valorar en Shiori · Valorar» (o tu nota, si ya la tiene). En la pestaña «Rápida»:")
            steps(
                "Mueve el deslizador o usa − y +: va de 1 a 10 en medios puntos (7, 7,5, 8…).",
                "Pulsa «Guardar». La nota sale al momento en la ficha, en la tarjeta de la Biblioteca y en el Resumen.",
                "Para cambiarla, elige otra y guarda. «Quitar» la borra (pide confirmación) y la obra vuelve a «Sin valorar».",
            )
            p("No hace falta terminar la obra para valorarla, ni tener cuenta ni conexión. «Sin valorar» no es un 0: no cuenta en la media ni como nota baja.")
            image("ficha-valoracion-rapida", "Valoración rápida (obra de ejemplo).")
        }
        topic("valoracion-avanzada", "Valoración avanzada", "Siete criterios con su peso y el desglose") {
            p("En la misma hoja, pestaña «Avanzada», puntúa cada criterio de 1 a 10 en medios puntos. La nota es la media con el peso de cada uno:")
            steps(
                "Historia 25 %, Personajes 20 %, Desarrollo narrativo 15 %, Arte 15 %, Construcción del mundo 10 %, Ritmo 10 % e Impacto emocional 5 % (los pesos originales; se pueden cambiar).",
                "Debajo, el desglose: cada criterio, su puntuación, su peso y lo que aporta, y la nota final, con hasta dos decimales (por ejemplo, 8,58).",
                "Un criterio sin puntuar no cuenta como 0: mientras falte alguno, la valoración es un borrador («Borrador: falta Arte») y no da nota. Se puede guardar y completar otro día.",
                "«Quitar» junto a un criterio lo deja sin puntuar; «Quitar» abajo borra la avanzada entera (pide confirmación).",
            )
            p("Si una obra tiene rápida y avanzada, arriba eliges cuál es la principal: esa es la que usan la Biblioteca, el orden, los filtros y el Resumen. Nunca se suman ni se promedian. Si la principal no tiene nota (por ejemplo, la avanzada es un borrador), se usa la otra, y la hoja lo explica.")
            image("ficha-valoracion", "Valoración avanzada con sus criterios (obra de ejemplo).")
        }
        topic("valoracion-pesos", "Pesos de la valoración avanzada", "Cambiarlos, restablecerlos y recalcular") {
            p("Los pesos se cambian en Ajustes › Biblioteca › Pesos de la valoración avanzada, o con «Pesos…» en la hoja de valoración.")
            steps(
                "Cambia cada peso con − y + o con su deslizador. Un criterio con peso 0 no cuenta.",
                "Deben sumar exactamente 100 %: si no, se indica cuánto falta o sobra y «Guardar» no se activa.",
                "Desde la hoja de una obra, se ve cómo quedaría su nota con los pesos nuevos.",
                "«Restablecer los originales» vuelve a 25/20/15/15/10/10/5.",
            )
            p("Cada valoración avanzada guarda los pesos con los que la hiciste: cambiar los pesos generales no cambia las ya guardadas. Solo se usan en las nuevas. Para recalcular una obra con los pesos actuales, abre su hoja y pulsa «Usar los pesos actuales en esta obra».")
            image("valoracion-pesos", "Pesos que suman 100 y su efecto en la nota (ejemplo).")
            go(SETTINGS_LIBRARY)
        }
        topic("valoracion-mal", "Shiori y MyAnimeList: diferencias", "Tu nota en Shiori no es la de MyAnimeList") {
            steps(
                "Tu valoración en Shiori: la que pones en la ficha. Solo está en el teléfono y en tus copias de seguridad; no se envía a ningún sitio.",
                "Tu valoración en MyAnimeList: si tienes cuenta conectada y la obra vinculada, la ficha la muestra aparte («Tu nota en MyAnimeList: 7/10»). Shiori nunca la cambia ni la copia a la de Shiori.",
                "La puntuación de la comunidad de MyAnimeList no se usa como tu valoración.",
            )
            p("Si cambias la fuente de la obra o la vinculas a otra ficha, tu valoración se queda: es de la obra, no de la fuente. Tampoco se pierde al quitar la obra de la Biblioteca o de tu lista de MyAnimeList.")
        }
        topic("resenas", "Reseñas", "Escribir, cambiar y borrar tu reseña") {
            steps(
                "En la ficha, pulsa «Sin reseña · Escribir una reseña» (debajo de tu valoración).",
                "Escribe el texto; el título es opcional. Marca «Contiene spoilers» si cuenta algo de la trama.",
                "Pulsa «Guardar». En la ficha verás el título, el texto y las fechas: «Escrita el…» y, si la cambias después, «editada el…».",
                "Para cambiarla, pulsa la reseña, edita y guarda. «Borrar» la quita (pide confirmación) y no toca nada más de la obra.",
            )
            p("Es privada: solo está en el móvil y en tus copias de seguridad, sin cuenta ni conexión, y no se envía a MyAnimeList ni a ningún sitio. Hay una por obra, de la obra y no de la fuente, y no hace falta haberla terminado.")
            image("ficha-resena", "Escribir una reseña (obra y texto de ejemplo).")
        }
        topic("resenas-spoilers", "Spoilers en reseñas", "Ocultar lo que cuenta la trama") {
            p("Si marcas «Contiene spoilers», la ficha muestra «Tu reseña (con spoilers)» y oculta el título y el texto, porque el título también puede contar algo. Aparecen al pulsar «Mostrar» y se vuelven a ocultar al salir de la ficha.")
            p("Puedes marcarlo o desmarcarlo cuando quieras desde el editor de la reseña.")
            image("resena-spoiler", "Reseña con spoilers oculta (ejemplo).")
        }
        topic("quitar-obra", "Quitar de Shiori, de MyAnimeList o de los dos", "Qué se quita y qué se conserva") {
            steps(
                "En la ficha, pulsa el botón de su estado y «Quitar…».",
                "Elige: «Solo de Shiori», «Solo de MyAnimeList» o «De los dos». Las opciones de MyAnimeList solo salen con la cuenta conectada y la obra en tu lista.",
                "Antes de confirmar, la ventana dice qué se quita y qué se conserva. Pulsa «Quitar».",
            )
            p("Solo de Shiori: sale de tu Biblioteca y se conserva todo lo tuyo. En MyAnimeList no cambia nada, y «Importar mi lista» no la vuelve a traer: la añades tú cuando quieras.")
            p("Solo de MyAnimeList: se borra su entrada de tu lista de allí (estado, capítulos leídos y tu nota de MyAnimeList). En Shiori no cambia nada, y la sincronización no la vuelve a añadir a tu lista.")
            p("MyAnimeList necesita conexión. Si falla, Shiori no lo da por hecho: dice qué se hizo y qué no («Hecho solo en parte»), con «Reintentar MyAnimeList» y «Volver a añadir a Shiori».")
            image("quitar-obra", "Quitar una obra: lo que se conserva (obra de ejemplo).")
            image("quitar-parcial", "MyAnimeList falló: qué se hizo y cómo reintentarlo (ejemplo).")
        }
        topic(
            "borrar-datos", "Borrar todos tus datos de una obra", "Solo si lo pides, con doble confirmación",
            revision = 2, changes = "También borra sus avisos del historial y quita su aviso de Android.",
        ) {
            p("Quitar una obra no borra tus datos. Para borrarlos de verdad, al quitarla de Shiori marca «Borrar también todos mis datos de esta obra». Sale la lista de lo que se borrará: progreso, historial, capítulos leídos de tus estadísticas, valoración, reseña, marcadores, notas, descargas, su descarga automática y sus avisos del historial (también los que esperaban salir).")
            p("Pulsa «Continuar» y confirma otra vez con «Borrar todo». Solo afecta a esa obra. Se conservan su identidad y su vínculo con MyAnimeList (sin enviar nada) por si vuelves a ella. Si la vuelves a añadir, empieza limpia: no reaparece nada de lo borrado, tampoco los capítulos que MyAnimeList ya tenía como leídos; lo que leas allí después sí se trae.")
            warn("No se puede deshacer, salvo restaurando una copia de seguridad anterior.")
            image("quitar-borrar", "Borrar todos los datos de una obra: la lista antes de confirmar (ejemplo).")
        }
        topic("progreso", "Progreso", "Capítulos leídos y por dónde vas") {
            p("Shiori guarda el capítulo, la página y la posición dentro de la página. En la ficha, cada capítulo muestra si está leído o por qué página vas.")
            steps(
                "Mantén pulsado un capítulo para marcarlo como leído o no leído, o «Marcar anteriores como leídos».",
                "El botón «Continuar» abre el siguiente capítulo o por donde ibas.",
                "«Ir al capítulo actual» te lleva a él en la lista sin abrir el lector.",
            )
            tip("Releer un capítulo nunca lo desmarca.")
        }
        topic("actualizar", "Actualización de capítulos", "Buscar capítulos nuevos") {
            p("Shiori revisa tus obras cada pocas horas en segundo plano. Para hacerlo ya, desliza hacia abajo en la Biblioteca o en el Calendario: verás «N de M obras», con botón Cancelar.")
            p("Las obras con capítulos nuevos llevan la etiqueta «NUEVO · N» hasta la medianoche.")
            go(LIBRARY)
        }
    }

    private fun sources() = category("fuentes", "Fuentes y comparaciones", "De dónde lees cada obra", TutorialIcon.SOURCES) {
        topic("sin-fuente", "Obras sin fuente", "Qué significa y cómo solucionarlo") {
            p("Una obra «Sin fuente» está en tu Biblioteca (por ejemplo, importada de MyAnimeList) pero aún no tiene de dónde leerse. No pierde nada.")
            steps(
                "Pulsa «Buscar dónde leer» en la tarjeta o abre su ficha.",
                "En la ficha, «Buscar en mis extensiones» o «Buscar en otras fuentes» prueba todos sus títulos conocidos.",
                "Elige la fuente que quieras.",
            )
        }
        topic("buscar", "Buscar proveedores", "Encontrar la obra en otras fuentes") {
            p("Desde la ficha, el botón de flechas o «Comparar con otras fuentes» busca la obra en tus demás fuentes. Cada candidata se comprueba sola (de 3 en 3): «Comprobando…», sus capítulos, último capítulo y huecos, o «Error»/«Sin respuesta» con reintento.")
            image("ficha", "Ficha de una obra de ejemplo.")
        }
        topic("comparar", "Comparar capítulos", "Ver qué fuente tiene más") {
            p("La comparación muestra, por fuente, los capítulos de la historia, el último, los huecos y los extras. «Fuentes de esta obra» compara las ya vinculadas sin repetir la búsqueda.")
        }
        topic("recomendada", "Recomendada y Mejor comprobada", "Cómo se elige la mejor fuente") {
            p("La mejor candidata se marca «Recomendada» (o «Mejor comprobada» si faltan por comprobar), con el motivo. El orden de criterios es: tiene tu siguiente capítulo, misma edición, más capítulos, último capítulo, menos huecos, menos fallos y rapidez.")
            p("Nunca se cambia de fuente sola: siempre decides tú.")
        }
        topic("novelas", "Novelas y adaptaciones", "Por qué una novela nunca se recomienda") {
            p("Una novela (texto) y su adaptación a manhwa son obras distintas para leer. Las novelas y formatos incompatibles nunca se recomiendan: se ven atenuadas con el motivo.")
            p("Los capítulos de novela marcados en su título tampoco cuentan como capítulos.")
        }
        topic("confirmar", "Confirmar o rechazar referencias", "«Sí es esta obra» / «No es»") {
            p("Si una fuente vinculada no es la obra (o lo es aunque no lo parezca), dilo con «Sí es esta obra» o «No es». Una fuente vinculada por error se puede separar sin borrar nada.")
            p("Tus correcciones se guardan y van en las copias de seguridad.")
        }
        topic("cambiar", "Cambiar de proveedor", "Pasar la obra a otra fuente") {
            steps(
                "En la ficha, busca o compara fuentes.",
                "Elige la fuente nueva.",
                "La obra pasa a ella con su estado, capítulos leídos y vínculo con MyAnimeList.",
            )
        }
        topic(
            "identidad", "Conservar progreso e identidad", "Qué se mantiene al cambiar de fuente",
            revision = 3,
            changes = "«Medición de apertura» cuenta desde que tocas la obra y separa la subida de la ficha de lo que viene después.",
        ) {
            p("Cada obra tiene un identificador de Shiori que no cambia al cambiar de fuente, quitar una extensión, desconectar MyAnimeList o cambiar su título.")
            p("Al cambiar de fuente, el progreso, el historial y las descargas de la anterior se conservan, y en la nueva se marcan los capítulos que coinciden con seguridad. Nada se une solo.")
            p("La ficha › Información técnica muestra el identificador, el número de MyAnimeList y las referencias de cada proveedor, con botón para copiarlos.")
            p("«Medición de apertura», en la misma sección, muestra cómo se abrieron las últimas 10 fichas en este móvil, contando desde que tocaste la obra: cuándo se creó la ficha, el primer fotograma, el final de la subida, cuándo se vieron los datos y la lista de capítulos (y de dónde llegó), cuánto esperó la lista a que terminara la subida, cuánto tardaron las operaciones y los fotogramas lentos durante la subida y después. No guarda títulos ni sale del móvil; sirve para copiarlo si una ficha va a tirones.")
            p("Dos medidas de fotogramas: «con tirón» es uno que tarda más del doble de lo normal (más de 33 ms a 60 Hz) y «muy lento», más de 50 ms. El total de fotogramas no es una pérdida: con la pantalla quieta, Android no dibuja.")
            p("Si la lista de capítulos llega mientras la ficha sube, se pone justo al terminar la subida (en vez de a mitad, que la cortaba). Mientras, se ve el título, la portada guardada y el hueco de la lista.")
        }
        topic("clasificar", "Clasificar capítulos y avisos", "Qué cuenta como capítulo") {
            p("Cada entrada se clasifica: historia, intermedios, partes, extras, especiales, avisos, comunicados, reseñas, publicidad, repetidos o sin clasificar. Los avisos y reseñas no cuentan como capítulos, ni como nuevos, ni como leídos.")
            p("Si una entrada está mal clasificada, mantenla pulsada en la ficha y usa «Corregir clasificación…».")
        }
        topic("diagnostico", "Diagnóstico de capítulos", "Comparar lo que da cada fuente") {
            p("En la ficha › Información técnica, el diagnóstico de capítulos compara lo que devuelve cada fuente con lo que muestra Shiori: fuente activa, otras fuentes con la obra, candidatas, sin resultados, con error y sin respuesta. Solo lee; el texto se puede copiar.")
        }
    }

    private fun reader() = category("lector", "Lector", "Leer cómodo y sin perder el sitio", TutorialIcon.READER) {
        topic("modos", "Lectura horizontal y vertical", "Páginas o scroll continuo") {
            steps(
                "Páginas de derecha a izquierda (manga).",
                "Páginas de izquierda a derecha.",
                "Scroll vertical continuo (manhwa y manhua).",
                "Automático: según el formato comprobado de la obra; si no se sabe, por la forma de sus páginas y, si no, por su idioma original.",
            )
            p("Cámbialo en el lector con el botón de Modo de lectura. Con «Automático» elegido, ese menú dice por qué ha elegido lo que ha elegido (por ejemplo, «la obra es un manga»).")
            p("El modo se guarda para la obra que lees; el de serie se elige en Ajustes › Lector.")
            image("lector", "Lector vertical (páginas de ejemplo).")
            go(SETTINGS_READER)
        }
        topic(
            "gestos", "Gestos", "Tocar, deslizar y ampliar",
            revision = 2,
            changes = "El doble toque ya no amplía: el zoom es solo con dos dedos, en todos los modos.",
        ) {
            steps(
                "Toca el centro para mostrar u ocultar los controles.",
                "Por páginas: toca el lado hacia el que avanzas (izquierda en manga, derecha de izquierda a derecha) o desliza. El otro lado retrocede.",
                "Por páginas: amplía pellizcando con dos dedos. Con zoom, deslizar mueve la vista; para pasar de página, desliza desde el borde de la imagen.",
                "Vertical: desliza para avanzar. Amplía con dos dedos (hasta 3 veces).",
            )
            p("Un toque o un deslizamiento en el borde nunca cambia de capítulo: al final llegas a la tarjeta de fin y desde ella eliges.")
            p("Dos toques rápidos con un dedo no amplían la página en ningún modo: cuentan como dos toques normales.")
        }
        topic(
            "zoom", "Zoom", "Ampliar una página o una tira larga",
            revision = 3,
            changes = "El zoom es solo con dos dedos: el doble toque ya no amplía en ningún modo.",
        ) {
            p("En todos los modos (vertical, derecha a izquierda, izquierda a derecha y doble página): pellizca con dos dedos sobre lo que quieras ver más grande (en vertical, hasta 3 veces). El doble toque con un dedo no amplía.")
            steps(
                "Ampliada, mueve la vista con un dedo.",
                "Vertical: al llegar arriba o abajo de lo ampliado sigues avanzando por el capítulo.",
                "Por páginas (y doble página): mientras quede imagen por ver, deslizar solo mueve la vista; nunca cambia de página por accidente.",
                "Por páginas: para pasar de página sin quitar el zoom, lleva la vista al borde de la imagen y desliza otra vez con decisión hacia el lado de la lectura. En la última página llegas a la tarjeta de fin, nunca a otro capítulo.",
                "Para volver a la vista normal, aleja con dos dedos o pulsa «Quitar zoom» abajo a la derecha. Sale aunque los controles estén ocultos y no cambia ni la página ni el progreso.",
            )
            p("Al pasar de página el zoom de la página que dejas se quita. Al cambiar de capítulo o de modo se vuelve a la vista normal.")
            p("En vertical, con zoom el capítulo solo cuenta como visto hasta el final cuando ves el borde inferior de su última página en la vista ampliada.")
            tip("El zoom amplía la imagen tal como ya se ve, sin volver a descargarla. Una página más ancha que la pantalla puede verse algo menos nítida al ampliarla.")
            image("lector-zoom", "Lectura vertical ampliada, con «Quitar zoom» (páginas de ejemplo).")
        }
        topic("doble-pagina", "Doble página", "Dos páginas a la vez en los modos de páginas") {
            steps(
                "Una página: como siempre.",
                "Dos páginas en horizontal: dos a la vez solo con el móvil girado.",
                "Dos páginas siempre.",
            )
            p("La portada va sola, una página ancha (una doble ya unida) va sola y, si sobra una al final, también. De derecha a izquierda, la primera página del par va a la derecha.")
            p("Se elige en Ajustes del lector (menú del Modo de lectura). Solo se aplica a los modos de páginas, no al vertical.")
            image("lector-doble", "Dos páginas a la vez, de derecha a izquierda (páginas de ejemplo).")
        }
        topic("ajustes", "Ajustes del lector", "Ajuste, orientación, brillo y pantalla completa") {
            p("En el lector, menú del Modo de lectura › Ajustes del lector…:")
            steps(
                "Ajuste de la página (modos de páginas): a la pantalla, al ancho, al alto o tamaño original. Nunca se deforma.",
                "Orientación: automática (la del móvil), vertical u horizontal. Solo mientras el lector está abierto.",
                "Brillo: el del sistema o uno propio con su barra. Solo en el lector; el brillo del móvil no cambia.",
                "Pantalla completa: las barras del sistema se ven con el menú del lector o están siempre ocultas (desliza desde el borde para verlas).",
            )
            p("Arriba eliges dónde se guarda cada cambio: «Solo esta obra», «Todas las obras» o «Solo ahora» (mientras el lector siga abierto). Cada ajuste dice de dónde sale su valor y se puede quitar para volver al siguiente nivel. Brillo y pantalla completa no se guardan por obra.")
            p("Los valores para todas las obras también están en Ajustes › Lector. Van en las copias de seguridad.")
            image("lector-ajustes", "Ajustes del lector (datos de ejemplo).")
            go(SETTINGS_READER)
        }
        topic("controles", "Controles", "La barra superior y la inferior") {
            p("Arriba: Atrás, título y capítulo, Capítulos, marcador de la página, Pantalla completa (esconde las barras) y el menú del Modo de lectura, con «Marcadores y notas…», «Ajustes del lector…» y «Calidad de esta página».")
            p("Abajo: Capítulo anterior, número de página, Capítulo siguiente y la barra para saltar a una página.")
        }
        topic("final", "Final del capítulo", "La tarjeta de fin") {
            p("Tras la última página aparece la tarjeta «Fin del capítulo»: en vertical, debajo de la última imagen; por páginas, como una página más, sin taparla (un toque hacia atrás vuelve a la última).")
            steps(
                "Si el capítulo ya consta como leído, lo dice; si no, ofrece «Marcar como leído».",
                "Dice cómo está el siguiente capítulo: descargado, precargado, precargándose o si se cargará al abrirlo, y ofrece «Siguiente capítulo».",
                "Si no hay más, dice si estás al día o si la obra está finalizada (solo si la fuente lo dice).",
                "También ofrece «Capítulo anterior» y «Volver a la ficha».",
            )
            image("lector-fin", "Tarjeta de fin en la lectura vertical (datos de ejemplo).")
        }
        topic("marcadores", "Marcadores", "Guardar una página para volver a ella") {
            steps(
                "En el lector, toca el icono del marcador de la barra superior: guarda la página que ves (en vertical, también la altura dentro de la página).",
                "Tócalo otra vez en esa página para quitarlo.",
                "Menú del Modo de lectura › Marcadores y notas… muestra la lista: toca uno para abrirlo en su página.",
            )
            p("En la ficha de la obra, «Marcadores y notas» aparece cuando hay alguno. Cada marcador puede llevar una nota, se edita y se borra uno a uno.")
            p("Un marcador se queda en la fuente donde lo creaste: si lees la obra en otra fuente, se abre en la suya. Crear o abrir un marcador no marca nada como leído ni cambia el progreso.")
            image("lector-marcadores", "Marcadores y notas con un marcador de ejemplo.")
        }
        topic("notas", "Notas de capítulo", "Apuntes privados") {
            p("En Marcadores y notas…, «Nota del capítulo» escribe o cambia la nota del capítulo abierto; dejarla vacía la borra. En la ficha se ven todas las notas de la obra.")
            p("Son texto privado, de hasta 4000 caracteres, solo en tu móvil y en tus copias de seguridad. No se envían a MyAnimeList ni a ninguna fuente.")
        }
        topic("ordenar", "Ordenar y localizar capítulos", "En la ficha") {
            p("En la ficha, el botón de orden cambia entre «del 1 al último» y «del último al 1» (se recuerda por obra; admite decimales, especiales y volúmenes). «Ir al capítulo actual» te lleva a él.")
        }
        topic("selector", "Selector de capítulos", "Saltar de capítulo sin salir del lector") {
            p("En el lector, el botón Capítulos abre la lista con el actual resaltado, búsqueda por número o nombre, y marcas de leídos y descargados. Sin conexión, solo se ven los descargados.")
        }
        topic("finalizacion", "Modos de finalización", "Cuándo un capítulo cuenta como leído") {
            p("En Ajustes › Lector › Marcar capítulos como leídos:")
            steps(
                "Automático: al llegar al final leyendo, o al pulsar «Siguiente» después de ver la última página. Sin tiempo mínimo. Si saltas al final de golpe, el lector ofrece marcarlo.",
                "Preguntar si salto al final: igual, pero si llegas de un salto te pregunta.",
                "Manual: nunca se marca solo; el lector ofrece marcarlo.",
            )
            p("Si alguna página no cargó, nunca se da por leído solo: se avisa y decides tú. El registro se guarda en el móvil antes de cambiar de capítulo y no depende de MyAnimeList.")
            go(SETTINGS_READER)
        }
        topic("posicion", "Restauración de la posición", "Volver exactamente donde estabas") {
            p("Shiori guarda capítulo, página y altura dentro de la página. Si sales a mitad de un capítulo (o Android cierra la app en segundo plano), vuelves al mismo sitio.")
            p("Al terminar un capítulo, queda guardado en su final: «Continuar» abre el siguiente.")
        }
        topic("precarga", "Precarga", "El siguiente capítulo, listo antes de llegar") {
            p("En Ajustes › Lector › Precargar capítulos siguientes eliges Desactivada, el siguiente (recomendado) o los 2 siguientes. «Precargar solo con Wi-Fi» está activado de serie: con datos móviles solo se carga lo que lees.")
            p("Empieza en cuanto ves la primera imagen del capítulo: primero prepara las primeras páginas del siguiente y, desde la mitad del capítulo, el resto. Siempre después de la página que estás viendo, de una en una y sin repetir nada. Si una imagen falla, la salta; tras varias seguidas se detiene y lo explica el diagnóstico de la página.")
            p("La precarga es temporal (caché), no una descarga.")
        }
        topic("cache", "Caché", "Espacio temporal de imágenes") {
            p("La caché temporal de imágenes guarda lo leído y precargado para no volver a pedirlo. Su tamaño (de 150 MB a 1 GB) se elige en Ajustes › Lector › Caché temporal de imágenes y se aplica al volver a abrir la app.")
            p("Es aparte de las descargas, que nunca se borran solas. En Ajustes › Almacenamiento puedes borrarla.")
            go(SETTINGS_READER)
        }
        topic("errores", "Recuperación de errores", "Una página que no carga") {
            steps(
                "Pulsa «Reintentar página»: se vuelve a pedir sin caché.",
                "Si sigue fallando, Shiori vuelve a pedir a la fuente la lista de páginas y usa la dirección nueva.",
                "«Diagnóstico» explica el motivo.",
            )
            p("Nunca se reintenta solo en bucle.")
        }
        topic("alternativa", "Buscar alternativa", "Leer ese capítulo en otra fuente") {
            p("Si un capítulo o una página no carga, «Buscar alternativa» busca el mismo número y parte en las otras fuentes vinculadas a la obra y lo abre desde ahí, sin cambiar la fuente activa.")
            p("Lo que leas así cuenta para la misma obra: el capítulo de tu fuente activa también queda leído.")
        }
        topic("ampliar", "Ampliar búsqueda", "Cuando no hay alternativa en tus fuentes") {
            p("Si no la encuentra, dice cuántas fuentes y candidatas revisó y ofrece «Ampliar búsqueda»: busca en otras fuentes por el título, con límites. Lo encontrado así no se vincula solo.")
        }
    }

    private fun downloads() = category("descargas", "Descargas", "Leer sin conexión", TutorialIcon.DOWNLOADS) {
        topic("individual", "Descargar capítulos individuales", "Uno a uno desde la ficha") {
            p("En la ficha, pulsa el icono de descarga de un capítulo. Tócalo de nuevo mientras está en cola para cancelarlo. Si falla, al tocarlo verás el motivo y «Reintentar ahora».")
        }
        topic("varios", "Descargar varios capítulos", "Los siguientes, los no leídos o todos") {
            steps(
                "Abre la ficha de la obra.",
                "Pulsa «Descargar varios».",
                "Elige: los 5 siguientes, los 10 siguientes, los no leídos o todos.",
            )
            p("Se ponen en cola y avanzan en Descargas. Cada capítulo se guarda comprimido (un archivo .cbz) dentro de Shiori.")
        }
        topic("automatica", "Descarga automática por obra", "Que se descarguen solos") {
            steps(
                "En la ficha, pulsa el botón de descarga automática (descarga en círculo), junto a Orden.",
                "Activada se ve rellena y en el color principal.",
                "Desde entonces, lo publicado se pone en cola solo en cada revisión.",
            )
            p("Si la obra termina y sale del Calendario, su descarga automática sigue: se comprueba una vez al día.")
            image("descargas", "Descargas con una obra automática.")
            go(SETTINGS_AUTO_DOWNLOADS)
        }
        topic("modalidades", "Obra completa y Capítulos pendientes", "Qué se descarga") {
            steps(
                "Obra completa: todos los capítulos de la historia, también los que ya leíste.",
                "Capítulos pendientes: solo los que aún no has terminado. Los leídos no se descargan.",
            )
            p("La modalidad general se elige en Ajustes › Descargas automáticas. Al activar la descarga automática de una obra puedes elegir otra solo para esa obra: la general y las demás obras no cambian.")
            p("Nunca se descargan avisos, anuncios, reseñas, capítulos de novela ni repetidos, ni lo que borraste a mano (salvo que al activarla pidas recuperarlo).")
        }
        topic("vista-previa", "Leer la vista previa al activar", "Qué significa cada número") {
            p("Antes de activar la descarga automática, Shiori dice cuántos capítulos pondrá en cola y de dónde sale el número. Cada capítulo cuenta una sola vez, en el primer apartado que le toca:")
            steps(
                "Capítulos de la historia en la fuente: el total, sin avisos ni repetidos.",
                "Ya descargados y Ya en la cola: no se piden otra vez.",
                "Ya leídos: solo con «Capítulos pendientes»; con «Obra completa» se descargan.",
                "Borrados por ti: los que borraste y no se vuelven a bajar solos.",
                "Se pondrán en cola: lo que queda. Es exactamente lo que se pondrá en cola al pulsar Activar.",
            )
            p("Si cambias la modalidad o la casilla de recuperar lo borrado, los números se recalculan al momento.")
        }
        topic("red", "Wi-Fi y datos móviles", "Cuándo se descarga") {
            p("Con «Solo Wi-Fi» (Ajustes › Descargas automáticas), una descarga automática nunca usa datos móviles: espera al Wi-Fi y, si se pierde a mitad, se pausa sin dejar nada a medias. Las descargas manuales sí usan datos, porque las pides tú.")
            p("Con menos de 300 MB libres se pausa todo y se reanuda al liberar espacio.")
        }
        topic("cola", "Cola de descargas", "Estados y acciones") {
            p("En Descargas (Biblioteca › Descargas o Ajustes › Descargas) se ve la cola: pendiente, descargando, en pausa, pausada por conexión o espacio, completada y error, con la marca «Automática». «Reintentar fallidas» vuelve a intentar los errores; tocar uno que falló muestra su motivo.")
            p("Arriba, una tarjeta resume la descarga en curso igual que el aviso de Android: capítulos completados del total pedido, porcentaje, el capítulo que se está bajando y los botones Pausar o Reanudar y Cancelar.")
            go(DOWNLOADS)
        }
        topic("avisos", "Avisos de progreso", "Ver cómo avanza sin abrir Shiori") {
            p("Mientras descarga, Shiori muestra un único aviso silencioso que se va actualizando: la obra (o cuántas obras), «37 de 200 capítulos · 18,5 %», una barra y el capítulo en curso. El porcentaje es de capítulos terminados, no de megas.")
            p("Al terminar se quita y llega un resumen. Si algo falló, el aviso dice la obra, el capítulo y el motivo (con varios fallos, una lista breve). Tocar el aviso abre Descargas; el de error, en el capítulo que falló.")
            steps(
                "Abre Descargas y toca «Avisos de las descargas».",
                "Mostrar el progreso, Avisar al terminar y Avisar de errores vienen activados.",
                "Sonido al terminar viene desactivado.",
            )
            p("Son aparte de los avisos de capítulos nuevos: desactivar uno no desactiva el otro. Si Android no permite los avisos de Shiori, las descargas siguen igual y el progreso se ve en Descargas.")
            go(DOWNLOADS)
        }
        topic("errores", "Descargas con error", "Por qué no se completó un capítulo") {
            p("Un capítulo solo cuenta como descargado si llegaron todas sus imágenes. Si falta alguna, queda «con error» y no se guarda incompleto: los demás capítulos y tu progreso no se tocan, y la cola sigue con el resto.")
            p("Toca el capítulo en Descargas (o el icono rojo en la ficha) para ver el motivo: imágenes no disponibles en la fuente (y qué páginas), conexión, tiempo de espera, error del servidor, restricción de la fuente, archivo que no es una imagen o almacenamiento. Si la fuente dio un código (como HTTP 404), también se muestra.")
            steps(
                "Abre Descargas (o toca el aviso de error: lleva al capítulo y lo señala).",
                "Toca el capítulo con error para ver el detalle.",
                "Pulsa «Reintentar ahora», o «Reintentar fallidas» para todos.",
            )
            p("Lo que ya se bajó se guarda aparte (como mucho 150 MB y una semana) y se aprovecha al reintentar. Si el motivo es que la fuente no tiene esas imágenes, probar otra fuente para ese capítulo es decisión tuya: Shiori no cambia de fuente sola.")
            go(DOWNLOADS)
        }
        topic("reintentos", "Reintentos automáticos", "Cuándo se vuelve a intentar sola") {
            p("Si un capítulo de una obra con descarga automática no se completa, Shiori lo vuelve a intentar sola, con esperas cada vez más largas y un número limitado de veces: por ejemplo, si faltan imágenes, al cabo de 1, 3, 6, 12 y 24 horas (5 veces como mucho). Antes de cada intento vuelve a pedir la lista de páginas.")
            p("Descargas dice cuándo será el siguiente («Se volverá a intentar sola hoy a las 18:40 (reintento 2 de 5)») o que ya no se reintentará sola. Si un reintento vuelve a fallar no llega otro aviso igual; sí avisa cuando se agotan.")
            p("No se reintenta lo que pediste tú a mano (lo reintentas tú cuando quieras), ni lo que cancelaste, ni las obras a las que quitaste la descarga automática.")
        }
        topic("pausar", "Pausar, reanudar y cancelar", "Desde el aviso o desde Descargas") {
            p("Pausar deja en pausa toda la cola, también lo que se añada después, hasta que toques Reanudar, aunque cierres Shiori o reinicies el móvil. El capítulo que estaba a medias vuelve a empezar al reanudar; los terminados no se tocan. Pausar no desactiva la descarga automática de ninguna obra.")
            p("Cancelar quita de la cola lo pendiente de esa descarga (y lo que falló) y conserva todo lo ya descargado. Como al quitar un capítulo a mano, la descarga automática no vuelve a bajar lo cancelado hasta que lo pidas. Para dejar de descargar una obra en el futuro, desactiva su descarga automática en la ficha.")
        }
        topic("simultaneas", "Descargas simultáneas", "Cuántas cosas se piden a la vez") {
            p("Se baja un capítulo cada vez, en orden, con hasta 3 imágenes a la vez; con el lector abierto, una sola, para que lo que lees vaya primero. Las que pides tú van antes que las automáticas, sin dejarlas paradas.")
            p("Mientras se baja un capítulo se pide ya la lista de páginas del siguiente, y las imágenes que ya estaban en la caché (porque las leíste o precargaste) no se vuelven a pedir. No se fuerzan los límites de las fuentes.")
        }
        topic("offline", "Lectura sin conexión", "Leer lo descargado") {
            p("Lo descargado se guarda comprimido dentro de Shiori (no sale en la galería) y se lee sin internet. Al tocar una obra en Descargas se abre su ficha con «Solo descargados». El progreso es el mismo con o sin conexión.")
        }
        topic("borrar", "Eliminar archivos sin perder progreso", "Liberar espacio") {
            p("Borra un capítulo, una obra o todo desde Descargas o la ficha (con confirmación). Nunca se quita el progreso, los capítulos leídos, el historial, la obra de la Biblioteca ni MyAnimeList: solo los archivos descargados.")
            p("Un capítulo que borras de una obra con descarga automática queda apuntado como «borrado por ti» y no se vuelve a descargar solo. Borrar un capítulo nunca desactiva la descarga automática de la obra.")
        }
        topic("borrar-obra", "Borrar todas las descargas de una obra", "Y qué pasa con su descarga automática") {
            steps(
                "En Descargas, toca la papelera de la obra; o en la ficha, el menú de descargas › «Borrar las descargas de esta obra».",
                "La confirmación dice cuántos capítulos se borran, cuántos se quitan de la cola y cuánto espacio se libera.",
                "Si la obra tiene descarga automática, verás «Desactivar también la descarga automática», marcada de serie.",
            )
            p("Marcada: se desactiva la descarga automática de esa obra y se quita de la cola lo que había pedido. No se descarga nada más hasta que la vuelvas a activar.")
            p("Desmarcada: sigue activada. Lo borrado no vuelve a bajarse solo, pero sí los capítulos que se publiquen después.")
        }
        topic("recuperar", "Recuperar capítulos borrados", "Al volver a activar la descarga automática") {
            steps(
                "En la ficha, pulsa el botón de descarga automática.",
                "Si borraste capítulos de esa obra, verás «Permitir volver a descargar capítulos eliminados», marcada de serie.",
                "Marcada: lo borrado vuelve a ponerse en cola según la modalidad. Desmarcada: sigue sin bajarse.",
            )
            p("Solo afecta a esa obra y solo cuando lo eliges al activarla. Abrir la ficha, reiniciar el móvil, la revisión periódica, actualizar Shiori o restaurar una copia nunca recuperan lo borrado por su cuenta.")
            p("Con «Capítulos pendientes», un capítulo borrado que ya leíste tampoco vuelve: se cuenta en «Ya leídos».")
        }
        topic("borrar-todo", "Borrar todas las descargas de Shiori", "Liberar todo el espacio") {
            p("En Descargas, toca «Borrar todas las descargas» (encima de la cola). La confirmación dice cuántos capítulos y obras se borran, cuánto se libera y cuántas obras con descarga automática tenían algo descargado o en cola.")
            p("«Desactivar también la descarga automática de N obras» viene marcada: se desactiva solo en esas obras; las demás obras con descarga automática no cambian. Desmarcada, siguen activadas y lo borrado no vuelve solo.")
            p("No se borran el progreso, los capítulos leídos, la Biblioteca, el historial, tus preferencias ni la caché temporal de imágenes (esa se vacía aparte en Ajustes › Almacenamiento).")
        }
        topic("precarga", "Descarga frente a precarga", "Permanente o temporal") {
            p("Una descarga es permanente hasta que la borres y sirve para leer sin conexión. La precarga del lector es temporal (caché): adelanta el siguiente capítulo mientras lees y Android puede borrarla.")
        }
    }

    private fun mal() = category("myanimelist", "MyAnimeList y metadatos", "Sincronizar tu lista y completar datos", TutorialIcon.MAL) {
        topic("publico", "Consultas públicas sin cuenta", "Datos de MyAnimeList sin conectar nada") {
            p("Cuando una obra tiene número de MyAnimeList, Shiori consulta sus datos públicos (tipo, títulos, autores, géneros, capítulos y estado) con o sin cuenta. Se guardan 30 días y se ven en la ficha con su fecha.")
            p("Su tipo decide el formato y sus géneros, el +18.")
        }
        topic(
            "conectar", "Conectar y desconectar la cuenta", "Opcional",
            revision = 3,
            changes = "Un rechazo pasajero de MyAnimeList ya no cierra la sesión, y un envío a medias nunca pasa a otra cuenta.",
        ) {
            steps(
                "Ajustes › MyAnimeList › «Conectar con MyAnimeList».",
                "Se abre el navegador: inicia sesión en MyAnimeList y acepta. Shiori nunca ve tu contraseña.",
                "Para desconectar: «Desconectar» (se conservan los vínculos y el progreso importado).",
            )
            p("La sesión se guarda cifrada en el móvil y nunca entra en las copias de seguridad.")
            p("La sesión caduca cada cierto tiempo y Shiori la renueva sola, sin pedirte nada. Si no hay internet o MyAnimeList falla, pide esperar o deniega la renovación sin decir que la sesión ya no vale, la sesión se conserva y se vuelve a intentar más tarde (si lo deniega varias veces seguidas, vuelve a conectar la cuenta en Ajustes).")
            p("Solo si MyAnimeList rechaza la renovación (la sesión es demasiado antigua o retiraste el permiso a Shiori desde tu cuenta), se desconecta y te pide «Vuelve a conectar la cuenta en Ajustes». No se pierde nada: tu Biblioteca, tu progreso, las vinculaciones y los cambios pendientes de enviar siguen en el móvil y se envían al volver a conectar la misma cuenta. Una sincronización que se corta así lo dice; no se da por hecha.")
            p("Si conectas otra cuenta, lo pendiente de la anterior no se envía a la nueva: se queda guardado para cuando vuelvas a conectar aquella. Si cambias de cuenta o desconectas mientras se envía algo, ese envío se para: nunca se repite con la cuenta nueva ni se da por enviado, y una respuesta tardía de la sesión anterior no toca la nueva.")
            p("Al pulsar «Desconectar», Shiori olvida qué faltaba por enviar; al volver a conectar la misma cuenta, la primera sincronización compara toda tu Biblioteca con tu lista y envía lo que haga falta.")
            go(SETTINGS_MAL)
        }
        topic(
            "importar", "Importar la Biblioteca", "Traer tu lista entera",
            revision = 2,
            changes = "Las obras que quitaste de Shiori a propósito ya no se vuelven a traer.",
        ) {
            p("«Importar mi lista» trae toda tu lista (estado, nota de MyAnimeList y capítulos leídos) y busca dónde leer cada obra en MangaDex y tus extensiones, comprobando que sea la misma obra. Las que no se encuentran quedan como «Sin fuente», sin perder nada.")
            p("Las obras que quitaste de Shiori a propósito no se vuelven a traer aunque sigan en tu lista de MyAnimeList; el resultado dice cuántas. Si quieres recuperar una, añádela tú desde su ficha.")
        }
        topic(
            "vincular", "Vincular obras", "Unir una obra con su ficha de MyAnimeList",
            revision = 6,
            changes = "Al vincular a mano, Shiori te enseña la obra elegida y pide que lo confirmes; las pendientes se pueden revisar todas desde el panel «MAL».",
        ) {
            p("Shiori busca la obra en MyAnimeList con todos sus títulos conocidos: el de la tarjeta, el original, los de español, inglés, japonés, coreano y chino, los romanizados y los alternativos de las fuentes confirmadas. Por ejemplo, una obra guardada como «El Invocador Sin Rival» se encuentra también por «Peerless Bone Summoner».")
            p("Para dar una coincidencia por buena mira además números de otros catálogos, autores, formato, año y país. Nada se vincula por parecido: no se confunde con la novela, una secuela, un spin-off u otra obra del mismo nombre. Si hay dudas, queda «por confirmar» para que elijas tú. Un vínculo que hiciste a mano nunca se cambia solo.")
            p("Muchas fuentes ponen los otros nombres de la obra en su descripción («Títulos alternativos:», «Also known as», «Nombres:», una lista con guiones o separada por barras, una línea en coreano o japonés…). Shiori los lee en cualquiera de esos formatos y en cualquier idioma, sin tomar la sinopsis, los géneros ni los autores, y aunque no hayas abierto la ficha (la revisión la pide).")
            p("Si con esos nombres no basta, busca la obra en MangaDex y MangaUpdates (públicos, sin cuenta) para llegar a su título original y, con él, a MyAnimeList. Solo se usa lo que esos catálogos dan como la misma obra (mismos autores o un enlace directo); lo dudoso se queda como posibles coincidencias para que elijas tú.")
            p("Las listas de nombres pueden ser largas (decenas de nombres en varios idiomas separados por comas o barras): se leen enteras, sin confundirlas con la sinopsis. Si la ficha de la fuente no se había podido leer bien (sin descripción ni nombres), se vuelve a pedir antes de buscar.")
            p("Si MyAnimeList devuelve muchas obras con el mismo nombre, se mira también la página siguiente de resultados (como mucho 2 en la búsqueda automática y 4 cuando la pides tú).")
            p("Si una obra solo tiene títulos en español y ningún catálogo da su nombre original, pedir tú «Volver a buscar coincidencias» prueba además tus otras extensiones instaladas (como mucho 3): si alguna tiene la obra con el mismo título, sus nombres sirven de pista, pero lo que se encuentre así queda siempre «por confirmar». Una obra cuyos autores (nombre completo) coinciden y ningún título queda también por confirmar, nunca se vincula sola.")
            p("Si no se encuentra, en la ficha puedes vincular a mano por Título, por Número o por Enlace (o desde el panel «MAL», ver «Buscar coincidencias a mano»). Al tocar un resultado se abre «¿Vincular con esta obra?» con la obra elegida y «Abrir en MyAnimeList»: solo «Vincular» la vincula. Buscar a mano o «Volver a buscar coincidencias» pregunta de nuevo, aunque hace poco no se encontrara.")
            p("Shiori apunta de dónde viene cada título de la obra (tu Biblioteca, cada fuente o una ficha de MyAnimeList). Los que trajo una vinculación que luego cambias o rechazas se retiran, salvo que otra fuente también los tenga o sean tuyos, y nunca sirven para confirmar esa misma vinculación.")
            p("Un único título igual no basta si falta todo lo demás: hace falta algo más que lo apoye (otro título, los autores, el formato, el país o el año). Si los autores, el formato o el país no cuadran, la coincidencia queda por confirmar aunque el título sea idéntico. Dos autores distintos con las mismas letras o con un apellido en común no cuentan como los mismos.")
        }
        topic(
            "volver-a-buscar", "Volver a buscar coincidencias", "Repetir la búsqueda de una obra",
            revision = 3,
            changes = "«Volver a buscar coincidencias» ya no vincula sola: una coincidencia segura queda propuesta hasta que la confirmes.",
        ) {
            steps(
                "En la ficha de la obra, toca la fila «MyAnimeList: …» y, en la ventana «Vincular con MyAnimeList», pulsa «Volver a buscar coincidencias» (aparece en las obras que aún no están vinculadas).",
                "Mientras busca dice «Buscando coincidencias…». Al terminar: «Coincidencia muy probable» o «Varias coincidencias posibles» (elige la correcta de la lista y confírmala), «Sin coincidencias», «Error de conexión» o «Límite temporal del servicio».",
            )
            p("Al abrir «Vincular con MyAnimeList», el buscador ya trae el título internacional u original de la obra (no la traducción de tu Biblioteca) y, debajo, una fila con sus otros nombres conocidos (internacional, original, alias, alternativos y el de la Biblioteca): toca uno para buscarlo. Lo que escribas va primero a MyAnimeList.")
            p("Es una búsqueda a mano: nunca vincula sola, aunque la coincidencia sea segura. La obra queda «por confirmar» y solo se vincula cuando eliges un resultado y pulsas «Vincular»; hasta entonces no se envía nada a tu lista de MyAnimeList. Mientras la ventana está abierta, la identificación automática de fondo tampoco decide por ti. Para que Shiori vincule sola lo seguro, usa «Vincular automáticamente» en el panel «MAL».")
            p("Pedirlo tú pregunta de verdad a MyAnimeList, aunque hace poco no se encontrara. Un error de conexión no es «sin coincidencias». Sin pedirlo, Shiori vuelve a mirar una obra al añadirla, al abrir su ficha, al vincular otra fuente o al sincronizar con tu cuenta: tras un error, pasada una hora; sin coincidencias, pasados 7 días (antes si la obra tiene títulos nuevos), por si aparece más adelante en MyAnimeList. Nunca se descarta para siempre.")
        }
        topic("propuestas", "Confirmar una propuesta", "«¿Es «…» en MyAnimeList?» en la ficha") {
            p("Cuando Shiori encuentra una obra parecida pero no está seguro, la ficha muestra «¿Es «…» (nº …) en MyAnimeList?» con cuatro botones:")
            steps(
                "«Sí, vincular»: queda vinculada y, si tienes la sincronización automática, se añade a tu lista de MyAnimeList con tu estado de Shiori.",
                "«No es esta»: se descarta y no se te vuelve a proponer.",
                "«Elegir otra»: abre la búsqueda para elegir la correcta.",
                "«Revisar después»: la oculta en la ficha por ahora; sigue en el panel de MyAnimeList (botón «MAL» de la Biblioteca) y la fila de la ficha dice «por confirmar · Revisar».",
            )
            p("La propuesta no desaparece sola: sigue ahí al esperar, al cambiar de pestaña o de app, al bloquear el móvil y al cerrar y abrir Shiori, hasta que respondas. Si mientras la mirabas la propuesta cambió, Shiori no vincula la nueva sin que la veas: te avisa para que la revises.")
            image("mal-propuesta", "Propuesta pendiente en la ficha (obra de ejemplo).")
        }
        topic("gestionar", "Gestionar una vinculación", "Comprobar, cambiar o retirar la de una obra") {
            steps(
                "En la ficha de una obra vinculada, toca la fila «MyAnimeList: …». Se abre «Vinculación con MyAnimeList» con la portada, los títulos, el tipo, los autores, los capítulos y por qué se vinculó.",
                "«Abrir en MyAnimeList» abre su página para comprobarla.",
                "«Cambiar por otra» abre la búsqueda para elegir la correcta.",
                "«Esta no es mi obra» (pide confirmación) retira la vinculación y no te la vuelve a proponer.",
            )
            p("Al retirar una vinculación se quitan los títulos, autores y datos que venían solo de esa entrada. Tu lectura, la Biblioteca, tus títulos y la portada elegida a mano no cambian, y tu lista de MyAnimeList tampoco: si la entrada sigue en tu lista, Shiori te lo dice y puedes quitarla aparte con «Quitarla de mi lista de MyAnimeList…» (con su propia confirmación). «Buscar la correcta» abre la búsqueda.")
            image("mal-gestionar", "Ventana «Vinculación con MyAnimeList» (obra de ejemplo).")
        }
        topic(
            "revisar-vinculaciones", "Revisar vinculaciones con MyAnimeList", "El botón «MAL» de la Biblioteca: tres operaciones",
            revision = 8,
            changes = "«Comprobar vinculaciones» explica la diferencia entre la limpieza interna de restos antiguos (la hace sola) y los cambios de vinculación (siempre los decides tú).",
        ) {
            p("Con tu cuenta de MyAnimeList conectada, el botón «MAL» está arriba a la derecha, en la barra del título «Biblioteca» (sin cuenta no sale). Un número encima indica cuántas obras esperan a que elijas la coincidencia.")
            p("Al tocarlo se abre el panel «MyAnimeList» con una línea de cifras de toda la Biblioteca (obras · vinculadas · pendientes) y tres operaciones. Cada una tiene su número al momento, «▸ Más detalles» (cerrado: tócalo para leer qué hace) y su botón debajo:")
            steps(
                "«Vincular automáticamente (N)» › [Vincular automáticamente]: busca y vincula las obras pendientes que pueda identificar con seguridad. Prueba todos sus títulos con autores, formato y país; las dudosas quedan por elegir en «Ver resultados». Todas, sin mirar los filtros, de una en una, con su progreso y «Detener».",
                "«Buscar coincidencias (N)» › [Revisar pendientes]: revisa y vincula a mano las obras pendientes, desde una sola lista (ver «Buscar coincidencias a mano»).",
                "«Comprobar vinculaciones (N)» › [Comprobar vinculaciones]: detecta posibles errores en las obras que ya están vinculadas. Nunca cambia ni quita la vinculación vigente, no quita obras ni envía nada a tu lista; solo limpia por dentro restos de vinculaciones anteriores.",
            )
            p("Son independientes: cada una tiene su propio avance y su resultado, y tocar dos veces seguidas no arranca dos a la vez. Al terminar, cada una dice qué grupo revisó, cuántas obras procesó y cuántas necesitan que intervengas.")
            p("La vinculación automática no toca los vínculos hechos a mano ni las coincidencias que rechazaste, ni tu fuente, tu progreso, tus descargas o tus colecciones.")
            p("Lo que pasa con tu lista de MyAnimeList depende de la sincronización automática (Ajustes › MyAnimeList): activada, las obras que se vinculen se sincronizan con tu lista según tus preferencias («Añadir obras nuevas», las obras que quitaste de tu lista, los conflictos y las vinculaciones que rechazaste se respetan); desactivada, las vinculaciones nuevas se quedan en Shiori hasta que sincronices a mano. Lo explica «Más detalles» de «Vincular automáticamente».")
            p("Una obra cuenta como vinculada con el mismo criterio en todas partes (el panel, la revisión, el diagnóstico y la ficha). Si tu cuenta ya relacionaba una obra con un número de MyAnimeList que ninguna otra obra usa, la revisión lo repara sin buscar y lo dice.")
            p("El resumen («Ver resultados») da cifras que cuadran: obras en la Biblioteca, las que ya estaban vinculadas y, de las revisadas, cuántas se vincularon, cuántas quedan por elegir, sin coincidencias, incompletas, con información insuficiente, en conflicto con otra obra o con errores de consulta. Si cambias de cuenta, te desconectas o se va internet, se detiene y conserva lo hecho.")
            p("Si MyAnimeList pide esperar (demasiadas consultas), la revisión lo dice, espera un minuto y sigue, sin dar esa obra por revisada. Al terminar, vuelve a mirar (hasta dos veces más) solo las que quedaron incompletas.")
            p("Si detienes la búsqueda o se corta, «Reanudar (faltan N)» sigue por donde iba sin repetir lo hecho; «Empezar de nuevo» la repite entera.")
            p("El resumen se muestra una sola vez, en apartados que se abren y cierran al tocarlos: Por confirmar (elige tú), Vinculadas ahora, Reparadas, Sin coincidencias, Información insuficiente, Incompletas, En conflicto y Errores.")
            image("mal-revision", "Resumen de la revisión con el apartado «Por confirmar» abierto (obras de ejemplo).")
            image("mal-panel", "Panel de MyAnimeList con sus tres operaciones (cifras de ejemplo).")
            p("Al final del panel, «▸ Sincronización y diagnóstico» despliega lo demás: por confirmar, cambios pendientes de sincronizar (y los que fallaron al enviarse), la última sincronización, cuántas vinculadas están en tu lista de MyAnimeList (según la última sincronización; si tiene más de un día, lo dice), cuántas vinculaciones hay para revisar y «Diagnóstico para copiar».")
            p("«Comprobar vinculaciones» repasa las obras que ya están vinculadas buscando señales de que alguna sea otra obra: formato o país distintos, autores que no coinciden, ningún título en común, que sea una secuela o el mismo número en dos obras. Primero con lo guardado en el móvil; solo consulta MyAnimeList, de una en una, las que no tienen su ficha guardada. Se puede detener. Nunca cambia la vinculación vigente: las señaladas aparecen en «Para revisar» (las que elegiste tú lo indican) para que las abras y decidas con «Gestionar una vinculación».")
            p("Hay dos cosas distintas. La limpieza interna sí la hace sola, porque no cambia qué obra es: retira números de MyAnimeList antiguos que quedaron junto al vigente (de versiones anteriores) y los títulos o datos que se demuestra que venían solo de ellos o de vinculaciones que rechazaste. Si no se puede saber de dónde viene un dato, se conserva y se deja para otra vez. Lo que nunca hace sola: cambiar o sustituir la vinculación vigente, desvincular una obra, juntar dos obras, borrar tus datos (alias, notas, lectura, valoraciones, portada elegida a mano) ni tocar tu lista de MyAnimeList; eso lo decides tú desde la ficha.")
            p("Si cambias la vinculación de una obra mientras la comprobación trabaja, la comprobación lo nota justo antes de retirar nada, no toca la nueva y deja esa obra para la próxima vez. Repetirla no cambia nada más.")
            image("mal-comprobacion", "Resultado de «Comprobar vinculaciones» (obras de ejemplo).")
            p("«Diagnóstico para copiar» da un texto con lo que se buscó y por qué no se vinculó cada obra, sin tu usuario, correo ni claves; en la ficha, «Vincular con MyAnimeList» › «Ver diagnóstico de la búsqueda» da el de esa obra. Dice la versión del motor de identificación, si la búsqueda fue automática o pedida por ti, el idioma de cada título («español (seguro)», «otro idioma (probable)», «idioma desconocido»…), cuántos caracteres y nombres tenía la ficha leída, cuántas páginas de resultados se miraron y por qué se descartó cada obra (sin ningún título igual, novela u otro formato, rechazada por ti…). Tras una búsqueda a mano, añade su propio apartado.")
            p("El diagnóstico de una obra termina con su historial técnico (solo en este móvil, los últimos 12 pasos): identificaciones automáticas con las candidatas evaluadas y la regla que decidió, búsquedas, vinculaciones, correcciones y rechazos, con su fecha. No guarda tu cuenta ni nada privado.")
            go(LIBRARY)
        }
        topic(
            "buscar-a-mano", "Buscar coincidencias a mano", "Revisar y vincular las obras pendientes desde una lista",
            revision = 2,
            changes = "Buscar a mano nunca vincula sin tu confirmación, y la sincronización respeta tu ajuste de sincronización automática.",
        ) {
            p("En el panel de MyAnimeList (botón «MAL» de la Biblioteca), «Buscar coincidencias» › «Revisar pendientes» abre la lista de todas las obras de tu Biblioteca que siguen sin vincular. Cada fila tiene la portada, el título y por qué sigue pendiente:")
            steps(
                "Coincidencia probable: hay candidatas y falta que elijas (salen primero).",
                "Sin coincidencias: la búsqueda terminó y MyAnimeList no tiene ninguna obra que encaje.",
                "Información insuficiente: no hay títulos con los que buscar con garantías (por ejemplo, solo en español).",
                "Búsqueda incompleta: no pudo terminar (sin conexión o MyAnimeList pidió esperar).",
                "Conflicto de vinculación: su número ya es de otra obra.",
                "Pendiente de revisión: todavía no se ha buscado.",
            )
            image("mal-pendientes", "Obras pendientes, cada una con su motivo (obras de ejemplo).")
            p("Toca una obra: se abre su ficha con «Vincular con MyAnimeList» ya abierto. Busca por sus títulos conocidos (internacional, original, en español o alternativos: tócalos), escribe otro texto, o elige «Número» o «Enlace» para pegar el número o el enlace de su página de MyAnimeList.")
            p("Al tocar un resultado, nada se vincula todavía: se abre «¿Vincular con esta obra?» con su portada, títulos, capítulos y número, y «Abrir en MyAnimeList» para comprobarla. Solo «Vincular» la vincula; «Cancelar» no cambia nada ni envía nada. Entonces sale de la lista y las cifras del panel se actualizan.")
            p("Ni buscar ni «Volver a buscar coincidencias» vinculan solos: mientras revisas una obra, la identificación automática de fondo no la vincula por ti. Al confirmar, lo que pasa con tu lista depende de la sincronización automática (Ajustes › MyAnimeList): activada, se sincroniza con tus preferencias; desactivada, la vinculación se queda en Shiori hasta que sincronices a mano.")
            p("La lista usa lo que guardó la última búsqueda de cada obra: mirarla no consulta MyAnimeList. Una obra que no esté en MyAnimeList puede quedarse sin vincular para siempre: no se te vuelve a avisar ni se busca una y otra vez.")
            go(LIBRARY)
        }
        topic("conflictos", "Número de MyAnimeList ya usado por otra obra", "Conflictos, también con obras que quitaste") {
            p("Si la ficha de MyAnimeList que corresponde a una obra ya está vinculada a otra (en tu Biblioteca o una que quitaste antes), Shiori no la cambia sola: la obra queda en «Conflicto de vinculación» y la ventana «Vincular con MyAnimeList» dice cuál es la otra.")
            steps(
                "«Ver la ficha de «…»»: abre la otra obra para comparar. Si la quitaste, desde ahí puedes recuperarla añadiéndola de nuevo.",
                "Dejarlo como está: no cambia nada.",
                "«Pasar la vinculación a esta obra»: pide confirmación y mueve el número a esta obra; la otra queda sin vincular. En ese momento no se envía nada a MyAnimeList ni se quita nada de tu lista; después, esta obra se sincroniza como cualquier otra vinculada (si el estado difiere, se queda el de MyAnimeList).",
            )
            p("Nada se desvincula sin que lo pidas.")
        }
        topic(
            "sincronizar", "Sincronización", "Qué se envía y cuándo",
            revision = 4,
            changes = "Con «Sincronizar sola» apagada, lo que vinculas a mano espera a «Sincronizar ahora»; y una sincronización que falla entera ya no se da por hecha.",
        ) {
            p("Vincular y sincronizar son cosas distintas: vincular une la obra de Shiori con su ficha de MyAnimeList; sincronizar envía tu estado y tus capítulos leídos a tu lista y trae los cambios de allí.")
            p("Con la sincronización automática activada, una obra que se acaba de vincular (sola, desde la revisión o al confirmar una propuesta) se sincroniza en unos segundos, con tus opciones: si no está en tu lista y tienes «Añadir obras nuevas», se añade con tu estado de Shiori; si no, no se añade. Si ya está en tu lista, se respeta lo de allí según tus opciones. Si quitaste la obra de tu lista desde Shiori, no se vuelve a añadir. Sin conexión, queda pendiente y se envía una sola vez al volver. Una propuesta sin confirmar nunca se sincroniza.")
            p("Con «Sincronizar sola» apagada, una obra que vinculas a mano se queda vinculada solo en Shiori: no se añade a tu lista hasta que pulses «Sincronizar ahora» (o vuelvas a encender «Sincronizar sola»). Ni la vuelta de la conexión, ni abrir la app, ni leer un capítulo o cambiar su estado la envían. Ajustes › MyAnimeList › «Pendiente» dice cuántas esperan así, aparte de los cambios pendientes de enviar.")
            p("Al pulsar «Sincronizar ahora» ya la has autorizado: si en ese momento no hay conexión, queda pendiente y se envía una sola vez cuando vuelva, como lo demás.")
            p("Lo que cambias en Shiori (estado y capítulos leídos) de las obras que ya están en tu lista se envía a los pocos segundos. Cada pocas horas se sincroniza en los dos sentidos: gana el lado que cambió y los capítulos leídos solo avanzan.")
            p("Si una sincronización solo sale en parte, lo dice: cuántas obras se sincronizaron y cuántas quedan pendientes, con el motivo. Si no se pudo enviar ninguna, dice «No se pudo sincronizar» y no cuenta como la última sincronización; lo que faltaba sigue pendiente. Una obra que MyAnimeList ya no tiene no hace fallar la sincronización. Si pulsas «Sincronizar ahora» mientras otra sincronización está en marcha, se hace al acabar esa.")
            p("En Ajustes › MyAnimeList eliges qué se envía (capítulos y estados), si se trae tu nota de MyAnimeList para verla en la ficha, si se añaden obras nuevas a tu lista y si se traen cambios. Tu valoración y tu reseña de Shiori nunca se envían. «Revisar vínculos» muestra, sin cambiar nada, el estado de tus vínculos.")
            p("Si quitas una obra de tu lista de MyAnimeList desde Shiori, la sincronización no la vuelve a añadir, aunque siga en tu Biblioteca. Vuelve si la añades tú en MyAnimeList o la vinculas otra vez desde la ficha.")
            p("Manda lo último que decides: si una obra vinculada a mano aún no se había enviado y luego la quitas de tu lista (aunque sea sin conexión), dices «Esta no es mi obra», cambias su número, quitas la obra de Shiori o borras sus datos personales, ese añadido se anula y no se envía nunca. Vincularla otra vez a propósito sí cuenta. Si lo decides justo mientras se envía esa obra, el envío en curso no deshace tu decisión al terminar.")
        }
        topic(
            "offline", "Lectura sin conexión", "Lo pendiente se envía después",
            revision = 2,
            changes = "Lo vinculado a mano con «Sincronizar sola» apagada no se envía al volver la conexión.",
        ) {
            p("Si lees sin conexión, el progreso se guarda en el móvil primero. Con «enviar lo pendiente al volver la conexión», se envía cuando vuelva internet, aunque la app esté cerrada.")
            p("Lo que vinculaste a mano con «Sincronizar sola» apagada no cuenta como pendiente de enviar: sigue esperando a que pulses «Sincronizar ahora».")
        }
        topic("mangaupdates", "MangaUpdates y procedencia de los datos", "Datos complementarios") {
            p("MangaUpdates es un catálogo público, sin cuenta. Si lo activas en Ajustes › Calendario y avisos, Shiori consulta el estado de publicación y los capítulos de la obra original, citando la fuente.")
            p("Prioridad de los datos: lo que pongas a mano, MyAnimeList, MangaUpdates y la propia fuente. MangaDex y los proveedores añaden información.")
            go(SETTINGS_CALENDAR)
        }
        topic(
            "discrepancias", "Resolver discrepancias", "Cuando los catálogos no coinciden",
            revision = 2,
            changes = "Las obras en disputa van a «Estado por confirmar» en el Calendario.",
        ) {
            p("Si un catálogo dice «terminada» y otro «en publicación», gana el más fiable y reciente (con la identidad confirmada). Si nada lo aclara, la obra queda «Por confirmar: catálogos en desacuerdo»: en el Calendario va a Otros › «Estado por confirmar», se sigue comprobando y no se saca del Calendario. Puedes corregirlo a mano en la ficha › Publicación.")
        }
        topic("limitaciones", "Limitaciones conocidas", "Lo que aún no hace") {
            steps(
                "MyAnimeList no es una fuente de lectura: solo sigue y describe obras.",
                "AniList no se consulta ni se puede conectar: sus condiciones no permiten usar su servicio en apps de listas o seguimiento como Shiori.",
                "MangaUpdates solo se usa con una identidad suficiente; si hay varias obras con el mismo título, no se elige ninguna.",
            )
        }
    }

    private fun calendar() = category("calendario", "Calendario y notificaciones", "Cuándo sale cada obra", TutorialIcon.CALENDAR) {
        topic(
            "estados", "Estado personal y de publicación", "Dos cosas distintas",
            revision = 2,
            changes = "Las obras terminadas o canceladas ya no salen en el Calendario, aunque las sigas leyendo.",
        ) {
            p("Tu estado personal (Leyendo, Pausado…) decide qué obras sigue el Calendario: las de Leyendo y, si lo activas, las pausadas y las de Plan para leer.")
            p("El estado de publicación (en publicación, hiatus, entre temporadas, terminada, cancelada) dice si la obra sigue saliendo. Es el mismo que ves en las etiquetas de la Biblioteca y en las colecciones inteligentes.")
            p("Solo salen en el Calendario las que siguen publicándose, están en hiatus o entre temporadas. Una obra terminada o cancelada no sale, aunque la estés leyendo: mira «Obras que salen del Calendario».")
            image("calendario", "Calendario con obras de ejemplo.")
            go(CALENDAR)
        }
        topic("original", "Publicación original y traducción", "Qué fechas usa Shiori") {
            p("Shiori usa las fechas de disponibilidad en español que da la fuente (o otra fuente vinculada en español). Nunca la hora a la que Shiori revisó, ni las fechas de la obra original o de otros idiomas.")
            p("Una fecha sin hora (solo el día) se muestra en ese mismo día, en tu zona horaria.")
        }
        topic("marcas", "Fechas confirmadas, habituales, estimadas y provisionales", "Qué significa cada marca") {
            steps(
                "Publicado: ya salió ese día.",
                "Disponible: hoy ha salido un capítulo.",
                "Pendiente: hoy es su día y aún no ha salido.",
                "Manual: lo programaste tú.",
                "Habitual: muchas publicaciones ese día.",
                "Estimada: calculada con menos datos.",
                "Provisional: pocas publicaciones o el día que calculaba una versión anterior.",
            )
            p("Con las flechas cambias de semana; «Hoy» vuelve a la actual. Lo que ya salió se ve como publicado y lo que viene, como previsión.")
        }
        topic(
            "fuera", "Obras que salen del Calendario", "Terminadas, canceladas y estado por confirmar",
            revision = 2,
            changes = "Una obra con un ritmo fiable conserva su día aunque su estado esté por confirmar.",
        ) {
            p("Cuando MyAnimeList, MangaUpdates, MangaDex o una corrección tuya confirman que la obra original terminó o se canceló, la obra sale del Calendario y de la pestaña Otros, sea cual sea tu estado personal.")
            steps(
                "Ya no se consulta periódicamente el estado de la obra original.",
                "Si aún faltan capítulos por traducir (o no se sabe), se siguen buscando capítulos traducidos una vez al día y se avisa de los nuevos.",
                "Su descarga automática sigue activa y se sigue comprobando una vez al día.",
                "Sigue en tu Biblioteca con el mismo estado, progreso, valoración, reseña, marcadores, notas, colecciones, descargas y vínculo con MyAnimeList.",
                "El historial de publicaciones se conserva. Si vuelve de un hiatus o se confirma que sigue, vuelve a salir sola.",
            )
            p("Un tiempo largo sin capítulos no da una obra por terminada. Y si solo lo dice la fuente de lectura (muchas extensiones marcan «terminada» cuando acaba su traducción), no se da por confirmado.")
            p("«Estado por confirmar», en Otros, reúne las obras de las que no se sabe si siguen: sin estado conocido y sin un ritmo de capítulos, catálogos que se contradicen o «terminada» solo según la fuente. Se siguen comprobando y no se mezclan con las que siguen publicándose. En la ficha › Publicación ves qué dice cada catálogo y puedes corregirlo a mano.")
            p("Excepción: si la obra tiene un ritmo fiable que sigue vivo (programado por ti, o de confianza alta con su último capítulo dentro de su periodo), se queda en su día aunque el estado esté por confirmar; la ficha lo indica con «estado por confirmar». Si deja de salir, vuelve a «Estado por confirmar»: nunca se inventa una fecha.")
            go(CALENDAR)
        }
        topic(
            "sin-dia", "Obras sin día fijo", "Cuando no hay patrón",
            revision = 5,
            changes = "La pestaña Otros separa cada situación en su grupo: hiatus o pausa, entre temporadas, próxima temporada anunciada, irregular, sin datos suficientes, sin día fijo y estado por confirmar.",
        ) {
            p("La pestaña Otros reúne las obras que se siguen pero no tienen un día que mostrar, cada situación en su grupo:")
            steps(
                "Próxima temporada anunciada: pusiste en la ficha la fecha de regreso. Ese día sale también en el Calendario con la marca «Regreso anunciado».",
                "Hiatus o pausa indefinida: se comprueban una vez al día; nunca se inventa la fecha de vuelta.",
                "Entre temporadas: igual, y avisa cuando empiece la temporada nueva.",
                "Publicación irregular: publica a intervalos sin patrón.",
                "Sin datos suficientes: aún hay pocas publicaciones con fecha.",
                "Sin día fijo: tiene ritmo, pero sin un día concreto (p. ej. mensual, o la fecha estimada está oculta en Ajustes).",
                "Estado por confirmar y Pendientes de revisar.",
            )
            p("Una sola publicación no es un patrón. Cada obra lleva el motivo (por ejemplo «Publica a intervalos irregulares» o «Solo hay 1 publicación»). Si además no se sabe si sigue publicándose, va a «Estado por confirmar».")
            p("«Sin día fijo» (irregular) solo se dice cuando el historial lo es de verdad. Con 2 o 3 publicaciones la obra queda «Sin datos suficientes», a la espera de más. Los capítulos sin número (avisos, extras) subidos en un día suelto no cuentan para el ritmo si la obra tiene al menos 3 capítulos numerados.")
            p("En la ficha › Publicación, el diagnóstico dice también qué falta para tener día (más publicaciones con fecha, un ritmo estable, que vuelva de un hiatus…) y cuándo se vuelve a comprobar.")
            p("En la ficha › Publicación, «Revisar programación» (o «Ampliar búsqueda de fechas») consulta otras fuentes vinculadas y muestra qué fuentes se revisaron, cuáles faltan y qué fechas se encontraron.")
            image("ficha-publicacion", "Ficha › Publicación.")
        }
        topic("manual", "Programación manual", "Fijar tú el día") {
            steps(
                "Abre la ficha › Publicación.",
                "Pulsa «Programar a mano» y elige frecuencia y día.",
                "La obra sale ese día con la marca «Manual». Las detecciones automáticas no la cambian.",
            )
        }
        topic("frecuencia", "Frecuencias de revisión", "Cada cuánto se comprueba") {
            p("Las obras se revisan cada pocas horas. El día previsto, en Ajustes › Calendario y avisos › Frecuencia el día previsto, eliges revisar cada hora, cada pocas horas (de serie) o igual que los demás días.")
            p("Actualizar la Biblioteca a mano revisa todas las obras.")
            go(SETTINGS_CALENDAR)
        }
        topic(
            "preferencias", "Preferencias", "Qué se sigue y cómo",
            revision = 2,
            changes = "Nuevos apartados de avisos: tipos, cómo llegan, horas de silencio, recordatorios, obras sin fuente e historial.",
        ) {
            steps(
                "Incluir obras en pausa e Incluir Plan para leer.",
                "Mirar en otras fuentes vinculadas: para fechas cuando la activa no las da.",
                "Mostrar fechas estimadas.",
                "Consultar MangaUpdates.",
                "Tipos de aviso, Cómo llegan, Horas de silencio, Recordatorios, Obras sin fuente e Historial (mira los temas de avisos de esta sección).",
            )
            p("Un día previsto nunca avisa por sí solo: solo avisa un capítulo que de verdad ha salido. Al actualizar Shiori se conservan tus preferencias (si tenías apagado «Avisar de capítulos nuevos», sigue apagado).")
            go(SETTINGS_CALENDAR)
        }
        topic(
            "nuevo", "Etiqueta Nuevo", "Hasta la medianoche",
            revision = 3,
            changes = "Cada capítulo cuenta por separado: leer el 101 no quita el aviso del 102.",
        ) {
            p("Cuando se detectan capítulos nuevos, la obra lleva «NUEVO · N» hasta la medianoche de tu zona horaria, aunque la abras o la leas.")
            p("Se avisa una vez por obra y capítulo, venga de donde venga la detección (la revisión, la ficha, otra fuente vinculada o al volver la conexión). Abrir la ficha no quita el aviso; leer el capítulo sí (en el lector o marcándolo como leído), y si lo lees antes de que salga el aviso, ya no sale.")
            p("Cada capítulo va por separado: si hay aviso del 101 y del 102 y lees el 101, el del 102 sigue pendiente y el aviso de Android pasa a decir solo el 102. Las partes de un capítulo partido (140.1 y 140.2) son un solo capítulo; un 140.5 suelto es otro. Da igual la fuente o la traducción con la que lo leas.")
        }
        topic(
            "avisos-centro", "Historial de avisos", "La campana del Calendario",
            revision = 3, changes = "Borrar un aviso es definitivo: sus capítulos no vuelven a salir en otro aviso ni en «Leer», y se quita también de Android.",
        ) {
            p("La campana de arriba en el Calendario abre el historial de avisos, con un número si hay avisos sin leer. Ahí queda todo lo que Shiori detectó, aunque Android no lo mostrara (permiso retirado, horas de silencio, obra silenciada…): cada aviso dice por qué.")
            steps(
                "Cada aviso lleva la portada, el tipo, la fecha y la hora, los capítulos, la fuente y si es un dato confirmado, observado o estimado. Los de capítulos dicen cuáles te quedan por leer («Pendientes: 102»).",
                "Las fichas de arriba filtran: Sin leer (con cuántos hay), Todos o un tipo. Los filtros y los números cuentan todo el historial, por largo que sea; al bajar se cargan más.",
                "Tocar un aviso abre la ficha. En los de capítulos, «Leer» abre el primer capítulo pendiente que esté en tu fuente (sin cambiarla); si no está, abre la ficha y lo explica. Los recordatorios abren Biblioteca › Resumen › Objetivos con el objetivo señalado.",
                "Un aviso de capítulos pasa a leído cuando lees todos sus capítulos, no al abrirlo. Los demás avisos se marcan como leídos al abrirlos.",
                "El botón de opciones (⋮) de cada aviso lo marca como leído o sin leer, o lo borra.",
                "Arriba a la derecha: el botón de marcar todos como leídos y «Borrar», que quita los avisos del filtro elegido (también los que aún no se ven al bajar; dice cuántos y pide confirmación).",
            )
            p("Borrar un aviso es definitivo: se quita del historial y también de la barra de Android (si avisaba de varias obras juntas, el aviso agrupado se rehace con las demás). Sus capítulos no vuelven a salir dentro del siguiente aviso de la obra ni en «Leer». Si aún esperaba para salir (horas de silencio, resumen diario), ya no sale.")
            p("Borrar no es leer: no marca ningún capítulo como leído, no cambia tu progreso, tus estadísticas ni MyAnimeList. Los capítulos que ya habías leído de ese aviso siguen leídos. Si la obra ya no está en tu Biblioteca, el aviso lo explica y te deja buscarla en Explorar.")
            image("avisos", "Historial de avisos con obras de ejemplo.")
            image("avisos-pendientes", "Un aviso con capítulos pendientes y el botón «Leer» (ejemplo).")
            go(CALENDAR)
        }
        topic("avisos-tipos", "Tipos de aviso", "Qué avisa y con qué evidencia") {
            steps(
                "Capítulos nuevos (activado de serie): en tu fuente, o en otra vinculada (lo dice). Varios a la vez se agrupan: «Hay 5 capítulos nuevos disponibles».",
                "Capítulos traducidos pendientes (activado): de una obra cuyo original ya terminó, capítulos intermedios que faltaban y la traducción completa.",
                "Regresos de hiatus, Nuevas temporadas y Finalizaciones y cancelaciones (activados): solo cuando lo confirma un catálogo con la identidad comprobada (MyAnimeList, MangaUpdates o MangaDex).",
                "Cambios de programación (desactivado): el ritmo estimado cambia de días con confianza alta. Es una estimación y lo dice.",
                "Nuevas fuentes encontradas (desactivado) y Recordatorios de objetivos (desactivado).",
            )
            p("Un tiempo largo sin capítulos nunca se convierte solo en hiatus ni en cancelación. Capítulos antiguos subidos de golpe no son un regreso. Si los catálogos se contradicen, no avisa. La primera vez que Shiori ve el estado de una obra (al actualizar, restaurar o añadirla) solo lo apunta.")
            go(SETTINGS_CALENDAR)
        }
        topic("avisos-llegada", "Cómo llegan y horas de silencio", "Individuales, agrupados o un resumen al día") {
            steps(
                "Individuales: un aviso por obra (de serie).",
                "Agrupados: un solo aviso con todas las novedades de cada revisión.",
                "Resumen diario: todo junto a la hora que elijas.",
                "Horas de silencio (desactivadas de serie): por ejemplo de 23:00 a 08:00. Lo que llega de noche espera y sale después, junto.",
            )
            p("Antes de salir, un aviso en espera quita los capítulos que ya leíste; si los leíste todos, no sale. Las horas son las de tu teléfono y siguen los cambios de horario de verano e invierno. Android puede retrasar unos minutos lo programado para ahorrar batería: la hora no es exacta.")
            go(SETTINGS_CALENDAR)
        }
        topic("avisos-obra", "Avisos de una obra y fecha de regreso", "Excepciones en la ficha") {
            steps(
                "Abre la ficha › Publicación y pulsa «Avisos de esta obra».",
                "Elige «Como el resto», «Todos los avisos de esta obra» o «Solo capítulos».",
                "Para silenciarla: 7 días, 30 días o «Hasta que lo reactive». Silenciada, los avisos siguen en el historial; solo no salen en Android.",
                "«Fecha de regreso anunciada» guarda el día que sabes que vuelve (por ejemplo, un anuncio de la editorial). Se marca como puesta por ti, no como dato de catálogo.",
            )
            p("Las excepciones se ven y se quitan también en Ajustes › Calendario y avisos › Excepciones por obra, y viajan en las copias de seguridad.")
            image("ficha-publicacion", "Ficha › Publicación.")
        }
        topic("sin-fuente", "Obras sin fuente", "Buscar dónde leerlas, sin cambiar nada") {
            p("Si lo activas (Ajustes › Calendario y avisos › Obras sin fuente), en cada revisión Shiori busca, de una en una y como mucho una vez por semana cada obra, una fuente para las obras vinculadas con MyAnimeList que no tienen dónde leerse. Usa solo tus extensiones activas (y MangaDex si lo tienes); no es obligatorio ningún proveedor.")
            p("Si encuentra una comprobada (mismo título, autores y país), la propone en la ficha y, si activas «Nuevas fuentes encontradas», avisa. Nunca cambia la fuente sola ni vincula una coincidencia dudosa.")
            go(SETTINGS_CALENDAR)
        }
        topic(
            "avisos-prueba", "Probar notificaciones", "Ver cómo llegan sin esperar un capítulo",
            revision = 2, changes = "Aviso de una obra con dos capítulos y prueba programada que se puede borrar antes de que llegue.",
        ) {
            p("En Ajustes › Calendario y avisos › Probar notificaciones puedes mandar avisos de prueba: uno individual, uno agrupado, uno de una obra con dos capítulos, un recordatorio de objetivo o uno dentro de un minuto.")
            steps(
                "Usan la última obra que leíste (si no has leído nada, una de tu Biblioteca) y llevan «[Prueba]» delante.",
                "Toca el aviso para abrir la ficha, o «Leer» para abrir el último capítulo que abriste de esa obra. El recordatorio abre Biblioteca › Resumen › Objetivos.",
                "«Aviso de prueba con dos capítulos» usa dos capítulos que ya abriste de una obra. Abre uno en el lector: el aviso dice cuál queda y «Leer» lleva a él. Abre el otro: el aviso se da por leído y se quita de Android. Son capítulos que ya habías abierto, así que tu progreso no cambia por la prueba.",
                "«Aviso de prueba dentro de 1 minuto» queda ya en el historial, «en espera», como uno retenido por las horas de silencio. Cierra Shiori del todo para ver cómo llega con la app cerrada, o bórralo del historial antes de que pase el minuto para ver que ya no llega (Android puede retrasarlo un poco).",
                "También quedan en el historial de avisos (campana del Calendario), marcados como prueba.",
                "«Borrar avisos de prueba» los quita del historial y de Android, y cancela la prueba programada que aún no ha llegado. Los avisos de verdad no se tocan.",
            )
            p("No cambian tu progreso, tus estadísticas, tus descargas ni la programación de las obras, no consultan internet, no envían nada a MyAnimeList y no piden permisos. Respetan tus ajustes: si un aviso real no saldría (permiso de Android, tipo desactivado, obra silenciada, categoría apagada en Android, horas de silencio o resumen diario), no se muestra y se explica por qué.")
            go(SETTINGS_CALENDAR)
        }
        topic(
            "recordatorios", "Recordatorios de objetivos", "Opcionales y sin presión",
            revision = 2, changes = "Al tocarlo se abre Objetivos con el objetivo señalado.",
        ) {
            p("Están desactivados de serie. Si activas «Recordatorios de objetivos» en Tipos de aviso, eliges cada día o cada semana (los lunes) y la hora. Solo recuerdan objetivos activos que aún no has cumplido en su periodo, con un texto neutro: «Llevas 2 capítulos de 5; queda hoy».")
            p("Nunca para objetivos en pausa, finalizados, cumplidos o borrados, y no salen en las horas de silencio. Al tocar uno se abre Biblioteca › Resumen › Objetivos con ese objetivo señalado; si lo borraste, se explica.")
            go(SETTINGS_CALENDAR)
        }
        topic("diagnostico", "Diagnóstico de publicaciones", "Por qué una obra sale (o no) en un día") {
            p("En la ficha › Publicación › «Diagnóstico de publicaciones» se ve de dónde sale cada fecha, con qué precisión (día, hora con zona o sin zona confirmada), con qué confianza, las fuentes consultadas y las pendientes. El texto se puede copiar.")
        }
    }

    private fun backups() = category("copias", "Copias de seguridad", "Guardar y recuperar tus datos", TutorialIcon.BACKUP) {
        topic("manual", "Copia manual", "Crear una copia ahora") {
            steps(
                "Ajustes › Copias de seguridad.",
                "Pulsa «Hacer una copia ahora».",
                "Aparece en la lista con su tipo, fecha, tamaño, versión y formato.",
            )
            p("Las copias manuales nunca se borran solas.")
            go(SETTINGS_BACKUP)
        }
        topic("automaticas", "Copias automáticas", "Cada día, semana o mes") {
            p("Shiori hace copias automáticas cada día (de serie), cada semana, cada mes, o nunca. Elige una carpeta (por ejemplo Documentos/Shiori) para que sobrevivan a desinstalar la app.")
        }
        topic("retencion", "Retención", "Cuántas se conservan") {
            p("Se conservan las 3, 7 (de serie), 14 o 30 automáticas más recientes. Antes de borrar una antigua se comprueba la nueva. Los archivos que no son de Shiori nunca se tocan.")
        }
        topic("protegidas", "Copias protegidas", "Las previas a una actualización") {
            p("Antes de actualizar la base de datos, Shiori guarda una copia protegida. No se borra sola y no se restaura encima de tus datos: se usa con «Recuperar datos».")
        }
        topic(
            "restaurar", "Restaurar", "Volver a una copia",
            revision = 2,
            changes = "Las copias traen también tus reseñas; se explica qué se conserva al restaurar.",
        ) {
            steps(
                "Ajustes › Copias de seguridad.",
                "Elige la copia y pulsa «Restaurar».",
                "Al terminar verás, por tipo, cuántos registros había, cuántos eran nuevos, cuántos se actualizaron y cuántos ya estaban al día.",
            )
            p("Restaurar no borra nada del móvil: añade lo que falta y actualiza lo que en la copia es más reciente. Tus valoraciones y reseñas vuelven con sus fechas; si cambiaste una en el móvil después de hacer la copia, se queda la del móvil. Las copias de versiones anteriores (sin reseñas ni valoraciones) se restauran igual y no quitan las que tengas.")
            p("Si restauras una copia hecha antes de quitar una obra, la obra vuelve a la Biblioteca con lo que tenía en la copia.")
            p("Si una copia asocia una misma fuente a obras distintas, no se unen: se mantienen separadas y se informa. Las obras con descarga automática esperan tu confirmación en Descargas antes de descargar nada.")
        }
        topic("recuperar", "Recuperar datos", "Juntar lo que falta sin borrar") {
            steps(
                "Ajustes › Copias de seguridad.",
                "En una copia protegida (previa a una actualización), pulsa «Recuperar datos».",
                "Shiori la abre aparte y añade lo que falte en tus datos actuales: obras, progreso, historial.",
            )
            p("Lo que ya tienes no se borra ni se sustituye. Sirve, por ejemplo, si tras una actualización echas algo en falta.")
        }
        topic("dispositivo", "Cambiar de dispositivo", "Llevar todo a otro móvil") {
            steps(
                "En el móvil antiguo, Ajustes › Copias de seguridad › «Guardar copia en un archivo» (por ejemplo, en la nube o para pasarlo por cable).",
                "Instala Shiori en el nuevo y usa «Restaurar desde un archivo»: une la copia con lo que ya tengas.",
                "Vuelve a conectar MyAnimeList si lo usabas: la sesión no viaja en las copias.",
            )
            p("Las extensiones se vuelven a descargar de sus repositorios y se comprueba su firma.")
        }
        topic(
            "contenido", "Qué incluye y qué no", "Lo que va en una copia",
            revision = 2,
            changes = "Las copias incluyen tus reseñas y qué obras quitaste de Shiori o de MyAnimeList.",
        ) {
            p("Incluye: biblioteca, progreso, historial, estadísticas, vínculos de MyAnimeList (sin la sesión, y con qué obras quitaste de Shiori o de tu lista de allí), ajustes (también los del lector, generales y de cada obra), tus correcciones, repositorios, extensiones elegidas e idiomas, descargas automáticas y su modalidad, marcadores y notas, tus valoraciones (con los pesos de cada una y los generales), tus reseñas (con spoilers y fechas) y el progreso de estos tutoriales.")
            p("No incluye: la sesión de MyAnimeList ni ninguna contraseña, los archivos de las extensiones ni los capítulos descargados.")
        }
    }

    private fun customize() = category("personalizacion", "Personalización", "Colores, vista y consumo", TutorialIcon.CUSTOMIZE) {
        topic(
            "tema", "Tema claro y oscuro", "Temas listos",
            revision = 2,
            changes = "Más temas, seguir el modo claro u oscuro del móvil y aviso de contraste.",
        ) {
            p("En Ajustes › Apariencia › Temas y colores elige un tema: Shiori clásico (oscuro con detalles rosas, el de serie), Claro, Oscuro, AMOLED, Sakura, Océano, Bosque, Lavanda, Ámbar, Escala de grises o Atardecer.")
            p("«Seguir el modo claro u oscuro del teléfono» usa tu tema cuando el móvil está en modo oscuro y el tema claro que elijas cuando está en modo claro. Está apagado de serie.")
            p("Todo Shiori, también estos tutoriales, usa el tema que elijas. Arriba ves una vista previa con una obra de ejemplo (no es ninguna tuya).")
            go(SETTINGS_APPEARANCE)
        }
        topic(
            "colores", "Colores disponibles", "La rueda de color",
            revision = 2,
            changes = "Colores de superficies, textos, iconos y seleccionados; corrección automática del contraste y colores para daltonismo.",
        ) {
            p("Con la rueda de color cambias el color principal, el secundario, el fondo, las superficies, los textos, los iconos, lo seleccionado, la etiqueta «NUEVO» y el color de cada estado de lectura. Los que dicen «Automático» salen del tema.")
            p("Si una combinación se lee mal, aparece un aviso con «Corregir automáticamente». Después puedes volver a tus colores con «Volver a los colores de antes de corregir».")
            p("«Colores de los estados aptos para daltonismo» pone en los estados de lectura colores que se distinguen también sin ver bien el rojo y el verde. «Restablecer todos los colores» vuelve a los de Shiori.")
        }
        topic("personalizar", "Personalizar Shiori", "Tarjetas, Inicio, fichas, animaciones y perfiles") {
            p("En Ajustes › Apariencia cambias solo el aspecto: nada de esto toca tu biblioteca, tu progreso, tus descargas ni tus avisos. Después de actualizar, Shiori se ve igual que antes hasta que cambies algo.")
            steps(
                "Tarjetas y portadas: qué datos enseña cada tarjeta (título, estados, valoración, pendientes, descargas, nuevos, progreso, fuente, formato, MyAnimeList), esquinas, separación, título y dónde van las etiquetas. Biblioteca, Inicio y Explorar tienen cada una las suyas.",
                "Inicio: qué secciones se ven, cuántas obras, tamaño de portada y fila o cuadrícula. «Inicio mínimo» deja solo Continuar leyendo y Tu lista.",
                "Calendario: compacto o detallado, información secundaria y colores de cada categoría (solo cambian cómo se ve).",
                "Fichas: el orden de las secciones, cuáles empiezan plegadas y cuáles se ocultan. En la ficha, «Ver secciones ocultas» las enseña.",
                "Navegación y animaciones: normales, reducidas o sin animaciones decorativas; cómo se abre la ficha; y el tamaño del texto dentro de Shiori, que se suma al de Android.",
            )
            image("apariencia", "Ajustes › Apariencia con su vista previa (datos de ejemplo).")
            p("En Perfiles de apariencia guardas el aspecto actual con un nombre para volver a él, lo duplicas, lo cambias o lo compartes como archivo. Un perfil solo lleva preferencias visuales: nunca cuentas, obras, historial ni valoraciones.")
            p("«Importar un perfil» comprueba el archivo entero antes de enseñarte qué trae: si está vacío, dañado, incompleto, es demasiado grande, es de otra app o de una versión más nueva de Shiori, lo dice y no cambia nada. Los perfiles exportados con versiones anteriores siguen valiendo. Hasta que pulsas «Aplicar» no se toca nada.")
            p("Cada sección tiene su «Restablecer», y «Restablecer toda la apariencia» (con confirmación) vuelve a la de serie sin borrar tus perfiles. La apariencia va en las copias de seguridad.")
            go(SETTINGS_APPEARANCE)
        }
        topic("cuadriculas", "Cuadrículas", "Biblioteca, Explorar y Descargas", revision = 3, changes = "Explorar tiene su propia visualización (Descubrir se ha retirado).") {
            p("La Biblioteca, Explorar y Descargas tienen cada una su visualización: cuadrícula de 2, 3 o 4 columnas, o lista.")
            steps(
                "Biblioteca y Explorar: el botón de visualización de cada pantalla, o Ajustes › Biblioteca › Visualización (3 columnas de serie en las dos).",
                "Descargas: su propio botón de visualización (lista de serie), independiente de la Biblioteca.",
            )
            p("Cambiar una no cambia las demás; todas se recuerdan y van en las copias de seguridad.")
        }
        topic("lector", "Preferencias del lector", "Modo, leídos y datos") {
            p("En Ajustes › Lector: modo de lectura de serie, cuándo marcar capítulos como leídos, precarga y ahorro de datos (imágenes más ligeras). «Doble página, ajuste, orientación, brillo y pantalla completa» abre los ajustes del lector para todas las obras.")
            go(SETTINGS_READER)
        }
        topic("almacenamiento", "Almacenamiento", "Caché y descargas") {
            p("En Ajustes › Almacenamiento ves cuánto ocupa la caché de imágenes y puedes borrarla, y cuánto ocupan las descargas (tócalo para verlas o borrarlas). Lo de las descargas son solo los capítulos ya guardados: no cuenta la caché ni lo que se está bajando.")
            p("El tamaño máximo de la caché (de 150 MB a 1 GB) se elige en Ajustes › Lector › Caché temporal de imágenes. Borrar la caché no quita descargas ni progreso.")
            go(SETTINGS_STORAGE)
        }
        topic("red", "Red", "Wi-Fi, datos y ahorro") {
            steps(
                "Precargar solo con Wi-Fi (Ajustes › Lector).",
                "Descargas automáticas solo con Wi-Fi (Ajustes › Descargas automáticas).",
                "Ahorro de datos en el lector.",
            )
        }
    }

    private fun trouble() = category("problemas", "Solución de problemas", "Qué hacer cuando algo falla", TutorialIcon.TROUBLE) {
        topic("incompatibles", "Extensiones incompatibles", "Por qué una extensión no funciona") {
            p("Una extensión puede no encajar con la versión de Shiori o con la API de Mihon que implementa. Shiori lo detecta, la marca «Incompatible» y la desactiva sin desinstalarla ni cerrarse.")
            p("Busca una actualización de la extensión o usa otra fuente para esa obra.")
            go(EXTENSIONS)
        }
        topic("no-aparecen", "Obras que no aparecen", "Revisa estos puntos") {
            steps(
                "La obra puede no tener capítulos en español.",
                "Puede estar oculta por un filtro: +18, calidad de resultados o formato.",
                "Prueba la búsqueda ampliada o «Buscar en todas».",
                "Prueba con otro título (en inglés, japonés o coreano).",
                "Una fuente con error o sin respuesta no dice nada de si tiene la obra.",
            )
        }
        topic("capitulos", "Capítulos que no cargan", "En orden") {
            steps(
                "«Reintentar página».",
                "«Buscar alternativa» (y «Ampliar búsqueda»).",
                "Mira el estado de la extensión.",
                "Cambia de fuente desde la ficha si la actual no responde.",
            )
        }
        topic("diagnosticos", "Diagnósticos", "Dónde ver qué pasa") {
            steps(
                "Lector › Modo de lectura › «Calidad de esta página»: el progreso, la precarga y por qué un capítulo se marcó o no como leído.",
                "Ficha › Información técnica: diagnóstico de capítulos.",
                "Ficha › Publicación: diagnóstico de publicaciones.",
                "Extensiones: «Copiar informe» de cada extensión.",
            )
            p("Todos se pueden copiar y no incluyen datos de tu cuenta.")
        }
        topic("modo-seguro", "Modo seguro", "Si Shiori se cierra varias veces") {
            p("Si Shiori se cierra varias veces seguidas, arranca en modo seguro: sin ejecutar extensiones, con tu biblioteca, progreso, descargas y ajustes intactos.")
            steps(
                "Abre Extensiones.",
                "Reactiva las extensiones una a una para encontrar la que falla.",
                "«Salir del modo seguro» cuando esté resuelto.",
            )
        }
        topic("actualizaciones", "Actualizaciones", "Si no llega o no se instala") {
            steps(
                "Ajustes › Actualizaciones › «Buscar actualizaciones ahora».",
                "Si omitiste una versión, aquí puedes volver a buscarla.",
                "Si Android no instala, permite instalar aplicaciones desde Shiori cuando lo pida.",
            )
            go(SETTINGS_UPDATES)
        }
        topic("informar", "Cómo informar de un error", "Qué enviar") {
            steps(
                "Si Shiori se cerró, al abrirlo verás el motivo con un botón para copiarlo.",
                "Copia también el diagnóstico que corresponda (lector, capítulos, publicación o extensión).",
                "Abre una incidencia en la página del proyecto en GitHub (sección Issues) con lo copiado y qué estabas haciendo.",
            )
            warn("No incluyas contraseñas, tokens ni datos de tu cuenta. Los diagnósticos de Shiori ya los excluyen.")
        }
    }
}
