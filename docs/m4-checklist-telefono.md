# M4: guía de comprobación en el teléfono

Esta guía es para comprobar M4 en el Galaxy A53. Va aparte del informe técnico.

**Qué está ya probado y qué falta.** Lo de aquí tiene pruebas automáticas que pasan (ver
[m4-matriz-cumplimiento.md](m4-matriz-cumplimiento.md)), y una parte se recorrió en un emulador
([m4-recorridos-emulador.md](m4-recorridos-emulador.md)). Nada de M4 está comprobado todavía en un teléfono: eso es
lo que pide esta guía, con tus obras, tu red y tu cuenta.

**Cómo usarla.**

- **A. Prioritarias** (unos 25 min). Lo mínimo para decidir si la actualización vale.
- **B. Completas.** Todo lo nuevo de M4, por pantallas.
- **C. Regresión.** Lo que ya funcionaba y podría haberse visto afectado.
- **D. Uso prolongado.** Lo que necesita días, capítulos nuevos reales o sesiones largas.

En cada punto, marca **Correcto**, **Error** o **Pendiente** y apunta lo que veas en *Observaciones*. Cada punto
dice **qué enviar** si falla. Si algo falla en el lector: menú → *Diagnóstico* → *Copiar*, y pégalo en las
observaciones. Una captura de pantalla casi siempre ayuda.

Las capturas de esta guía son de la app real, pero con obras de ejemplo: los títulos y portadas no serán los tuyos.

## Antes de empezar

1. **Haz una copia de seguridad manual**: Ajustes › Copias de seguridad › «Hacer una copia ahora». Se guarda
   aparte y no se borra sola.
2. **Instala la versión nueva encima** de la v1.0.150. No desinstales, y nunca instales una versión anterior
   encima. La base de datos pasa sola de la v25 a la v26: solo **añade** tablas (colecciones, portadas, personas e
   identificación con MyAnimeList). No borra ni cambia nada.
3. **La primera apertura tras actualizar puede tardar algo más**: antes de migrar se guarda una copia de la base de
   datos (una sola vez).
4. **Para quitar o excluir, usa una obra o una colección de prueba.** No hace falta borrar nada importante.
5. **MyAnimeList.** Ningún punto cambia tu lista de MyAnimeList. «Revisar vinculaciones» y «Volver a buscar
   coincidencias» solo vinculan obras de Shiori; los puntos que podrían enviar algo están marcados como
   **opcionales: solo con tu autorización**.

---

## A. Comprobaciones prioritarias

### A1. Actualizar sin perder nada — *Modificada (base de datos v26)*

- **Dónde:** Instalar el APK encima de la v1.0.150 y abrir Shiori › Biblioteca.
- **Pasos:**
  1. Antes de actualizar, fíjate en 3 obras: estado, capítulo por el que vas, valoración y si tienen descargas.
  2. Instala la versión nueva encima y ábrela (puede tardar unos segundos más la primera vez).
  3. Mira esas obras en la Biblioteca, en su ficha y en Biblioteca › Descargas.
- **Resultado esperado:** abre sin avisos de error. Las mismas obras, estados, progreso, valoraciones, reseñas y
  descargas. Tus ajustes siguen igual.
- **Es un fallo si:** falta una obra o un capítulo leído; una descarga no se abre; cambió un ajuste; sale un aviso
  de la base de datos; o Shiori se cierra al abrir.
- **Qué enviar:** captura del aviso (si lo hay), cuántas obras tenías y cuántas ves, y qué falta.
- **Tiempo:** 3 min.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### A2. Colecciones: crear una manual y añadir obras — *Nueva*

![Colecciones](img/capturas/colecciones.webp)

- **Dónde:** Biblioteca › pestaña de arriba «Colecciones» › «Nueva colección».
- **Pasos:**
  1. Elige «Manual», ponle un nombre («Prueba»), un icono y un color, y guarda.
  2. Ve a la pestaña «Biblioteca», mantén pulsada una obra (o pulsa «Gestionar lista»), marca otras dos y pulsa «Añadir a colección» (el icono
     de lista con un +, arriba). Elige «Prueba».
  3. Vuelve a «Colecciones» y abre «Prueba».
  4. Cierra Shiori del todo (deslízala fuera de recientes) y vuelve a abrirla.
- **Resultado esperado:** «Prueba» tiene las 3 obras, con su nombre, icono y color, también tras reabrir. Las obras
  siguen en la Biblioteca igual que antes (no se duplican ni se mueven).
- **Es un fallo si:** falta alguna obra, aparece dos veces, la colección desaparece al reabrir, o cambia algo de la
  obra (estado, progreso).
- **Qué enviar:** captura de la colección y de la Biblioteca.
- **Tiempo:** 4 min.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### A3. Colección inteligente con vista previa — *Nueva*

![Colección inteligente](img/capturas/coleccion-inteligente.webp)

- **Dónde:** Colecciones › «Nueva colección» › «Inteligente» › «Siguiente: condiciones».
- **Pasos:**
  1. Añade la condición «Estado de lectura» = Leyendo y la condición «Capítulos pendientes» con mínimo 1.
  2. Deja «Cumplir todas». Mira el número de la vista previa antes de guardar.
  3. Guarda y abre la colección.
  4. Lee un capítulo de una de esas obras hasta ponerte al día y vuelve a la colección.
- **Resultado esperado:** la colección tiene tantas obras como decía la vista previa, y son las que estás leyendo
  con capítulos pendientes. Al ponerte al día, esa obra sale sola de la colección.
- **Es un fallo si:** el número de la vista previa no coincide con la colección; aparece una obra que no cumple
  las condiciones; o la obra al día no sale.
- **Qué enviar:** captura de las condiciones, de la vista previa y de la colección; el título de la obra que sobra o
  falta.
- **Tiempo:** 5 min.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### A4. Portadas que no se pierden — *Corregida*

![Elegir portada](img/capturas/ficha-portadas.webp)

- **Dónde:** Explorar › una obra de una extensión (por ejemplo Lector XD) › ficha › añadir a la Biblioteca.
- **Pasos:**
  1. Fíjate en la portada en Explorar y en la ficha.
  2. Añádela a la Biblioteca y búscala en la pestaña Biblioteca.
  3. Cierra y vuelve a abrir Shiori.
- **Resultado esperado:** la misma portada en Explorar, en la ficha y en la Biblioteca, también tras reabrir.
- **Es un fallo si:** en la Biblioteca sale el icono de libro gris, una portada de otra obra, o una imagen rota.
- **Qué enviar:** el nombre de la extensión y de la obra, y capturas de las tres pantallas.
- **Tiempo:** 3 min.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### A5. Zoom solo con dos dedos en el lector — *Modificada*

- **Dónde:** Lector, en cada modo: vertical (manhwa), páginas de derecha a izquierda, de izquierda a derecha, y
  doble página.
- **Pasos:**
  1. Toca dos veces seguidas sobre una página.
  2. Amplía con dos dedos, arrastra con un dedo y pulsa «Quitar zoom».
- **Resultado esperado:** el doble toque **no** amplía (como mucho muestra u oculta el menú). Con dos dedos amplía;
  con un dedo se mueve la imagen ampliada; «Quitar zoom» vuelve al tamaño normal.
- **Es un fallo si:** el doble toque amplía en algún modo; no se puede ampliar con dos dedos; o «Quitar zoom» no
  aparece o no funciona.
- **Qué enviar:** el modo de lectura en el que falla y el *Diagnóstico* del lector.
- **Tiempo:** 4 min.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### A6. Cierre rápido de las fichas — *Modificada*

- **Dónde:** Cualquier ficha, abierta desde Inicio, Biblioteca, Colecciones, Explorar, Calendario e Historial.
- **Pasos:**
  1. Abre una ficha desde cada uno de esos sitios.
  2. Vuelve atrás con la flecha de arriba, y otra vez con el gesto de volver del teléfono.
- **Resultado esperado:** la ficha se cierra con un fundido corto (unos 150 ms) y vuelves a la misma pantalla y
  posición de la lista desde la que la abriste.
- **Es un fallo si:** la ficha se encoge despacio (como antes, medio segundo); se queda la pantalla en blanco o
  negra; o vuelves a otra pestaña o arriba del todo de la lista.
- **Qué enviar:** desde qué pantalla falla, y si fue con la flecha o con el gesto.
- **Tiempo:** 4 min.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### A7. Calendario sin parpadeos y según el estado de publicación — *Modificada*

![Calendario](img/capturas/calendario.webp)

- **Dónde:** pestaña Calendario.
- **Pasos:**
  1. Abre el Calendario y fíjate en la semana y el día que ves.
  2. Desliza hacia abajo para actualizar (o actualiza la Biblioteca) y mira el Calendario mientras se actualiza.
  3. Busca una obra que sepas que está **finalizada** y una en **hiatus**.
- **Resultado esperado:** mientras se actualiza sigue viéndose el mismo calendario, en la misma semana y posición,
  sin quedarse vacío ni parpadear. La finalizada no aparece en los días; la de hiatus aparece en «Otros».
- **Es un fallo si:** el Calendario se vacía o salta durante la actualización; una obra finalizada o cancelada
  sigue en un día de la semana.
- **Qué enviar:** captura antes y durante la actualización; el título de la obra mal colocada.
- **Tiempo:** 3 min.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

---

## B. Comprobaciones completas de lo nuevo

### B1. Gestionar colecciones — *Nueva*

- **Dónde:** Colecciones › menú (⋮) de una colección.
- **Pasos:**
  1. «Editar nombre, icono y color»: cambia el nombre de «Prueba».
  2. «Subir» / «Bajar»: cambia su posición en la lista.
  3. Arriba: «Buscar colecciones» y los filtros «Todas / Manuales / Inteligentes».
  4. Crea una colección de usar y tirar y elimínala con «Eliminar colección».
- **Resultado esperado:** los cambios se guardan; el orden se mantiene al reabrir; al eliminar una colección **las
  obras siguen en la Biblioteca**.
- **Es un fallo si:** al eliminar una colección desaparece alguna obra de la Biblioteca; el orden no se guarda.
- **Qué enviar:** captura de la lista antes y después.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### B2. Dentro de una colección manual — *Nueva*

- **Dónde:** Colecciones › abrir «Prueba».
- **Pasos:**
  1. «Buscar en esta colección» y los filtros de dentro; luego quítalos.
  2. Menú (⋮) › «Cambiar el orden a mano»: mueve una obra.
  3. Mantén pulsada una obra › «Quitar».
- **Resultado esperado:** buscar y filtrar dentro **no cambia** la colección (al quitar el filtro están todas). El
  orden a mano se guarda. «Quitar» la saca de la colección, no de la Biblioteca.
- **Es un fallo si:** un filtro borra obras de la colección; el orden se pierde; «Quitar» la saca de la Biblioteca.
- **Qué enviar:** capturas y el título de la obra afectada.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### B3. Exclusiones en una inteligente — *Nueva*

- **Dónde:** la colección inteligente de A3.
- **Pasos:**
  1. Mantén pulsada una obra › «Excluir».
  2. Menú (⋮) › «Obras excluidas» › «Recuperar».
  3. Menú (⋮) › «Editar condiciones»: añade una condición en negativo (interruptor «Excluir» de la condición) y mira
     la vista previa.
- **Resultado esperado:** la excluida sale y no vuelve sola aunque siga cumpliendo las condiciones; con «Recuperar»
  vuelve. La condición en negativo quita las obras que la cumplen.
- **Es un fallo si:** la obra excluida vuelve sola; «Recuperar» no la devuelve; la vista previa no coincide.
- **Qué enviar:** captura de las condiciones y de «Obras excluidas».
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### B4. Colecciones desde la ficha — *Nueva*

- **Dónde:** ficha de una obra de la Biblioteca › fila «Colecciones · …».
- **Pasos:** toca la fila, marca y desmarca colecciones manuales; crea una nueva desde ahí.
- **Resultado esperado:** la fila dice en cuántas colecciones manuales está; los cambios se ven en Colecciones.
- **Es un fallo si:** la fila no aparece en obras de la Biblioteca; los cambios no se guardan.
- **Qué enviar:** captura de la hoja «Colecciones» de la ficha.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### B5. Elegir la portada a mano — *Nueva*

- **Dónde:** ficha › tocar la portada.
- **Pasos:**
  1. En la hoja de portadas, elige otra con «Usar esta portada».
  2. Lee un capítulo y actualiza la Biblioteca.
  3. Vuelve a la hoja y pulsa «Volver a la portada automática».
- **Resultado esperado:** cambia solo la imagen: la fuente de lectura, los capítulos y el progreso siguen igual. La
  portada elegida no se cambia sola al actualizar. «Volver a la portada automática» la devuelve.
- **Es un fallo si:** cambia la fuente o el progreso; la portada elegida se pierde al actualizar.
- **Qué enviar:** captura de la hoja de portadas y de la ficha.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### B6. Etiquetas de estado de publicación — *Nueva*

![Biblioteca](img/capturas/biblioteca.webp)

- **Dónde:** tarjetas de la pestaña Biblioteca (abajo de cada tarjeta), en 2, 3 y 4 columnas y en lista.
- **Pasos:** mira varias obras y compara con lo que sabes de ellas; activa TalkBack un momento sobre una tarjeta.
- **Resultado esperado:** En publicación, Finalizada, Cancelada, En hiatus, En pausa indefinida, Entre temporadas,
  Pendiente de publicación o Estado por confirmar. Con poco sitio se abrevia; TalkBack lee el nombre entero.
- **Es un fallo si:** una etiqueta está claramente mal (una obra terminada como «En publicación»); el texto se
  corta sin abreviar o se monta sobre otro.
- **Qué enviar:** el título de la obra y la etiqueta que ves.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### B7. Identificación multilingüe con MyAnimeList — *Modificada* (con la cuenta conectada)

- **Dónde:** ficha de una obra sin vincular › tocar la fila «MyAnimeList: …» › ventana «Vincular con MyAnimeList» ›
  «Volver a buscar coincidencias».
- **Pasos:** pruébalo con una obra cuyo título en Shiori esté en español (el caso de «Nigromante» / *All Master
  Necromancer*).
- **Resultado esperado:** dice «Buscando coincidencias…» y termina en «Coincidencia encontrada y vinculada»,
  «Varias coincidencias posibles» (eliges tú), «Sin coincidencias» o «Error de conexión». Un error de conexión no
  se presenta como «sin coincidencias». Las dudosas no se vinculan solas.
- **Es un fallo si:** vincula sola una obra equivocada; un fallo de red sale como «Sin coincidencias».
- **Qué enviar:** el título de la obra, el mensaje final y la entrada de MyAnimeList que esperabas.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### B8. Revisar vinculaciones con MyAnimeList — *Nueva* (con la cuenta conectada)

- **Dónde:** pestaña Biblioteca › tarjeta de arriba › «Revisar vinculaciones con MyAnimeList».
- **Pasos:** púlsalo, mira el progreso y deja que termine (o pulsa «Cancelar» a medias y vuelve a empezar).
- **Resultado esperado:** revisa todas las obras sin vincular (sin mirar los filtros), una a una, con progreso. El
  resumen final cuadra (vinculadas + por confirmar + sin coincidencias + errores = revisadas). **No cambia tu lista
  de MyAnimeList.**
- **Es un fallo si:** las cifras no cuadran; «Cancelar» no para; cambia algo en tu lista de MyAnimeList.
- **Qué enviar:** captura del resumen.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### B9. Buscar por autor o dibujante — *Nueva*

- **Dónde:** Explorar › debajo de la búsqueda, «Título / Autor / Dibujante»; y en la ficha, tocar el nombre del
  autor.
- **Pasos:**
  1. Elige «Autor» y busca «Takehiko Inoue».
  2. En la pantalla de la persona, pulsa «Buscar en otros sitios».
  3. Desde una ficha, toca el nombre del autor.
- **Resultado esperado:** primero salen las obras de tu Biblioteca (sin internet); con «Buscar en otros sitios», las
  de MangaDex, MangaUpdates y tus fuentes que lo permitan, sin duplicados evidentes.
- **Es un fallo si:** no encuentra a una persona que tienes en la Biblioteca; mezcla otra persona con el mismo
  nombre sin avisar; la búsqueda no termina ni se puede cancelar.
- **Qué enviar:** el nombre buscado y capturas de los resultados.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### B10. Filtrar por autor en la Biblioteca y en colecciones — *Nueva*

- **Dónde:** Biblioteca › «Más filtros» › «Autor o artista»; y la condición «Autor o artista» de una inteligente.
- **Pasos:** elige una persona y mira el resultado; luego crea una inteligente con esa condición.
- **Resultado esperado:** solo las obras de esa persona, en los dos sitios, también sin internet.
- **Es un fallo si:** faltan o sobran obras.
- **Qué enviar:** la persona elegida y el título que falta o sobra.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### B11. Cierre de fichas con animaciones reducidas — *Modificada*

- **Dónde:** Ajustes del teléfono › Accesibilidad › Mejoras de visibilidad › «Reducir animaciones» o «Eliminar
  animaciones» (el nombre puede variar según la versión de One UI).
- **Pasos:** actívalo, repite A6 desde dos pantallas y vuelve a dejarlo como estaba.
- **Resultado esperado:** la ficha se cierra sin animación (o casi), y vuelves al mismo sitio.
- **Es un fallo si:** sigue animándose igual, o se queda la pantalla en blanco.
- **Qué enviar:** el nombre exacto del ajuste del teléfono que activaste.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### B12. Copias de seguridad con colecciones — *Modificada*

- **Dónde:** Ajustes › Copias de seguridad.
- **Pasos:** «Hacer una copia ahora» con las colecciones de prueba creadas; mira el resumen de la copia. **No
  restaures** sobre tu biblioteca real si no quieres.
- **Resultado esperado:** la copia se hace y su resumen incluye colecciones, reglas, exclusiones y portadas
  elegidas. No incluye tus tokens de MyAnimeList.
- **Es un fallo si:** la copia falla o no menciona las colecciones.
- **Qué enviar:** captura del resumen de la copia.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### B13. Tutoriales nuevos — *Nueva*

![Tutoriales](img/capturas/tutoriales.webp)

- **Dónde:** Ajustes › Tutoriales y ayuda (o Inicio › Tutoriales).
- **Pasos:** abre los temas nuevos (Colecciones, Portadas, Obras de un autor o artista, Volver a buscar coincidencias,
  Revisar vinculaciones…) y los marcados como «Actualizado».
- **Resultado esperado:** cada tutorial lleva al botón real que describe, con el mismo nombre.
- **Es un fallo si:** un tutorial nombra un botón que no existe o está en otro sitio.
- **Qué enviar:** el tema del tutorial y lo que no coincide.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

---

## C. Regresión

### C1. Lector: progreso y capítulos leídos

- **Dónde:** Lector, desde «Continuar» en Inicio.
- **Pasos:** lee un capítulo entero, sal y vuelve a entrar; mira la ficha.
- **Resultado esperado:** vuelves a la misma página; el capítulo terminado queda como leído; sin tirones nuevos.
- **Es un fallo si:** se pierde la posición, el capítulo no queda leído o hay tirones que antes no había.
- **Qué enviar:** el *Diagnóstico* del lector.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### C2. Biblioteca: pestañas, filtros, orden y vista

- **Dónde:** Biblioteca (Biblioteca, Colecciones, Historial, Descargas, Resumen).
- **Pasos:** usa la búsqueda, «Más filtros», el orden y las vistas de 2/3/4 columnas y lista.
- **Resultado esperado:** igual que en M3; el nuevo filtro de autor no cambia los demás.
- **Es un fallo si:** algún filtro u orden de M3 deja de funcionar o no se guarda.
- **Qué enviar:** captura con los filtros activos.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### C3. Valoraciones, reseñas, marcadores y notas

- **Dónde:** ficha › «Tu valoración», «Tu reseña»; lector › marcadores.
- **Pasos:** abre una obra que ya tenía valoración, reseña y marcadores.
- **Resultado esperado:** todo sigue igual que antes de actualizar.
- **Es un fallo si:** falta alguna valoración, reseña, marcador o nota.
- **Qué enviar:** el título de la obra y lo que falta.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### C4. Descargas y suscripciones

- **Dónde:** Biblioteca › Descargas; ficha › descargas automáticas.
- **Pasos:** abre un capítulo descargado sin internet; descarga uno nuevo.
- **Resultado esperado:** igual que en M3.
- **Es un fallo si:** una descarga anterior no se abre o una nueva no termina.
- **Qué enviar:** captura de Descargas y el motivo del error si sale.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### C5. Extensiones, Explorar y cambio de fuente

- **Dónde:** Extensiones; Explorar; ficha › «Buscar en otras fuentes».
- **Pasos:** busca una obra en Explorar con «Título»; cambia de fuente una obra de prueba.
- **Resultado esperado:** igual que en M3. Al cambiar de fuente se conservan progreso, valoración, colecciones y
  portada elegida.
- **Es un fallo si:** al cambiar de fuente se pierde algo de eso, o la obra sale de sus colecciones.
- **Qué enviar:** el título de la obra y las dos fuentes.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### C6. Firma y actualización

- **Dónde:** al instalar el APK y en Ajustes › Acerca de / buscar actualizaciones.
- **Pasos:** instala encima sin desinstalar.
- **Resultado esperado:** Android lo acepta como actualización de la misma app (misma firma); no pide desinstalar.
- **Es un fallo si:** Android dice que el paquete está en conflicto o pide desinstalar.
- **Qué enviar:** captura del mensaje de Android.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

---

## D. Uso prolongado

### D1. Colecciones inteligentes con capítulos nuevos reales (varios días)

- **Pasos:** deja la inteligente de A3 unos días mientras salen capítulos.
- **Resultado esperado:** las obras entran y salen solas según tengas capítulos pendientes.
- **Es un fallo si:** una obra con capítulos nuevos no entra, o una al día no sale.
- **Qué enviar:** el título y la fecha en que lo viste.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### D2. Calendario durante una semana

- **Pasos:** abre el Calendario cada día, también con mala conexión.
- **Resultado esperado:** nunca se vacía por una actualización lenta o cortada; las obras que terminan salen solas.
- **Es un fallo si:** un día aparece vacío y luego se rellena; una obra finalizada sigue en un día.
- **Qué enviar:** capturas y la hora aproximada.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### D3. Portadas que faltaban (varios días)

- **Pasos:** si tienes obras sin portada, abre Shiori normalmente unos días.
- **Resultado esperado:** se completan poco a poco (unas pocas por sesión, sin consultas masivas); una portada buena
  nunca se cambia por una vacía o rota.
- **Es un fallo si:** una portada buena desaparece; el teléfono gasta datos o batería de forma llamativa.
- **Qué enviar:** el título y captura antes y después.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### D4. Sesiones largas de lectura

- **Pasos:** lee 30–60 min seguidos en vertical y en páginas.
- **Resultado esperado:** sin tirones, sin páginas negras y sin cierres; el zoom solo con dos dedos.
- **Es un fallo si:** aparecen tirones, cierres o páginas que no cargan.
- **Qué enviar:** el *Diagnóstico* del lector.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**

### D5. Abrir Shiori con la biblioteca completa

- **Pasos:** abre Shiori en frío varias veces durante unos días.
- **Resultado esperado:** la Biblioteca aparece como en M3 (las tareas de fondo empiezan después de mostrarla).
- **Es un fallo si:** tarda claramente más que en M3, o Android dice que «no responde».
- **Qué enviar:** cuántas obras tienes y si fue tras actualizar.
- **Resultado:** ☐ Correcto · ☐ Error · ☐ Pendiente
- **Observaciones:**
