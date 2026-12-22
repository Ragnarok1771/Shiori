# M5: informe del uso de plugins (§6)

Plugins de Claude Code usados en M5. Ninguno se incorpora a la app ni al APK: solo sirven para revisar el código,
mantener los cambios pequeños y analizar el APK.

## Inventario

| Plugin | Para qué se usó | Resultado |
|---|---|---|
| agent-skills (agente `code-reviewer`) | Revisión independiente, solo lectura, del diff de M5 (`2e2c503..81e83cb`, `app/src/main`) | 10 hallazgos (0 críticos, 3 importantes, 7 menores): 8 corregidos (5 con prueba nueva), 2 que se dejan con motivo. Tabla abajo |
| ponytail (modo «full») | Activo durante todo M5: el cambio más pequeño que resuelve cada punto, sin opciones ni capas que nadie pidió | Sin base de datos nueva (sigue en v28), preferencias nuevas que entran solas en las copias (exportación genérica), Descubrir reutiliza la búsqueda, la caché y los filtros de Inicio. 0 atajos `shortcut:` pendientes |
| android-cli 1.1.17205650 | `android analyze` del APK publicado (permisos y datos básicos) | Ver «Análisis del APK» en el paquete de entrega. Aquí no hay emulador ni dispositivo: no se hicieron recorridos con `layout`/`screen` |

Ninguna prueba se cambió para que pasara. Las pruebas de la barra inferior se adaptaron al cambio pedido (el nombre de
las pestañas no elegidas ya no se repite como descripción del icono): ahora buscan cada pestaña por su papel de
pestaña y su nombre, lo que comprueba además que TalkBack la nombra una sola vez.

## Revisión independiente del diff de M5 (agent-skills: code-reviewer)

| # | Gravedad | Hallazgo | Estado | Prueba |
|---|---|---|---|---|
| 1 | Importante | Las búsquedas de la Biblioteca y del Historial mostraban el texto que volvía del cálculo fuera del hilo de la pantalla: al escribir o dictar deprisa podían perderse letras | Corregido: el campo muestra lo escrito al momento; la lista sigue calculándose fuera del hilo | `LibraryOrganizeM3Test.typedSearchIsThereAtOnceWhileTheListCatchesUp` |
| 2 | Importante | Descubrir comprobaba si se podían leer todas las obras de las cuatro búsquedas (hasta ~120 consultas por tanda) | Corregido: solo las que se pueden mostrar, unas pocas por grupo y 40 como mucho | `DiscoverM5Test.fewQueriesNoCachedFailuresAndAddedWorksLeave` |
| 3 | Importante | Una obra añadida desde Descubrir seguía saliendo al volver | Corregido: la pantalla quita al momento las obras que pasan a la Biblioteca, sin buscar otra vez | Misma prueba |
| 4 | Menor | La tanda 4 repetía la búsqueda de la 0 sin aprovechar lo guardado | Corregido: la clave usa la misma vuelta de cuatro | Misma prueba |
| 5 | Menor | Una búsqueda fallida dejaba un grupo vacío guardado una hora | Corregido: con algún fallo no se guarda; el aviso de conexión sale solo si fallan todas | Misma prueba |
| 6 | Menor | El botón «No me interesa» con icono tenía una zona táctil menor de 48 dp | Corregido | Sin prueba (una línea) |
| 7 | Menor | En pantallas estrechas, TalkBack podía leer dos veces el nombre de la pestaña | Corregido: el nombre está una sola vez (invisible en las no elegidas) | `NavM5Test` (cada pestaña, una vez) |
| 8 | Menor | El «Deshacer» volvía a salir al volver a Descubrir | Corregido: al salir de la pestaña se da por visto | Sin prueba (una línea) |
| 9 | Menor | Explorar pasó de columnas adaptables a un número fijo: en tableta o en horizontal las portadas salen grandes | Se deja: es lo pedido (2, 3 o 4 columnas, igual que la Biblioteca desde B8). Anotado en las limitaciones | — |
| 10 | Menor | Una obra tuya de una extensión sin número de MangaDex podía salir recomendada | Corregido en parte: también se excluye por título; con otro título podría salir (anotado) | Sin prueba propia |

Además, la batería completa encontró una excepción que dejaba otra prueba al llamar directamente al receptor de
«Pausar / Reanudar / Cancelar» de las descargas (`goAsync()` vacío fuera de un aviso real). Corregido: el receptor
lo tolera.

## Fallos de la compilación (CI) y su corrección

Las primeras publicaciones de M5 (ejecuciones 210 a 213) no salieron: la batería de GitHub falló en dos pruebas que
aquí pasaban. Ninguna expectativa se cambió; se corrigió lo que esperaban o la causa:

- `DiscoverM5Test`: contaba también la consulta de la ficha que hace «Añadir» (por número de obra), no solo las
  búsquedas del catálogo. Ahora cuenta solo las búsquedas, que es lo que comprueba.
- `LibraryPubM4Test` t16: esperaba «1 resultado», y el filtro anterior también tenía 1; con la lista calculada aparte
  podía comprobar la lista vieja. Ahora espera la lista que ya lleva el filtro nuevo.
- Al repetirlas apareció una tercera (`LibraryPubM4Test` t13, sola): la cuadrícula no mostraba las tarjetas aunque el
  recuento decía «5 resultados». La causa era de la app: los filtros, el Historial y el Resumen también se calculaban
  fuera del hilo de la pantalla. Ahora solo las tarjetas (la parte pesada de la primera obra) van fuera; la medición
  de la primera obra se repitió y sigue sin fotogramas de más de 33 ms con 2000 obras.
- La batería completa dejó después una excepción de «base de datos cerrada» en una prueba de MyAnimeList: otra prueba
  anterior cerraba su base mientras la Biblioteca seguía preparando tarjetas en segundo plano (en el teléfono la base
  no se cierra). Las cinco pruebas que crean la Biblioteca la detienen ahora antes de cerrar su base
  (`stopViewModels`). Se midió también quitar del todo el trabajo en segundo plano: el arranque con 2000 obras volvía
  a un fotograma de 50 ms, así que las tarjetas siguen fuera del hilo de la pantalla.
- En la ejecución 212, `DiscoverM5Test` contó también la búsqueda por título con que la app identifica una obra al
  añadirla (llega en segundo plano, según el momento). Ahora cuenta solo las búsquedas sin título, que son las de
  Descubrir.

La publicación válida es la v1.0.214.

