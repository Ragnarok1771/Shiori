# M4: informe del uso de plugins (auditoría previa al cierre, §2.4)

Plugins de Claude Code usados en la auditoría previa al cierre de M4. Ninguno se incorpora a la app ni al APK:
solo se usaron para revisar el código y recorrer la app.

## Inventario

| Plugin | Versión | Autor y licencia | Para qué se usó | Resultado |
|---|---|---|---|---|
| agent-skills | 0.6.20 | Addy Osmani, MIT | Agente `code-reviewer` sobre el diff desde v1.0.150 | 12 hallazgos: 10 corregidos (7 con una prueba que fallaba antes), 1 sin prueba posible por ser una carrera de hilos (razonado), 1 que no es defecto (#8) |
| android-cli | 1.1.17123800 | Google, Apache-2.0 | `sdk list`, `screen capture`, `layout` en un emulador Android 16 | Recorridos E1–E12 en [m4-recorridos-emulador.md](m4-recorridos-emulador.md). `sdk install` falló («Failed to create codec»); la imagen del sistema se instaló aparte |
| ponytail | 5.4.0 | Dietrich Gebert, MIT | `ponytail-review` (duplicados, complejidad, consultas repetidas) y `ponytail-debt` | 4 hallazgos: 2 corregidos con mediciones, 2 que se dejan con motivo; 0 atajos pendientes |

Ninguna prueba se cambió para que pasara: cada corrección tiene una prueba que fallaba antes, o se explica por qué
no la tiene.

## Revisión de código del diff desde v1.0.150 (Agent Skills: agente code-reviewer)

| # | Gravedad | Hallazgo | Estado | Prueba |
|---|---|---|---|---|
| 1 | Alta | Identificar una obra reescribía su vínculo MAL con malId=0 | Corregido (e37dd37) | MalIdentifyM4Test.k01 (fallaba antes) |
| 2 | Alta | Portada manual sobrescrita por resolución automática lenta | Corregido (a45f1e0) | CoversM4Test.t08 (fallaba antes) |
| 3 | Media | Número MAL borrado (404) cortaba la búsqueda por títulos | Corregido (e37dd37) | k02 (fallaba antes) |
| 4 | Media | Clave de caché calculada antes de aprender títulos | Corregido (e37dd37) | k03 (fallaba antes) |
| 5 | Media | Despertar perdido en identifySoon | Corregido (a45f1e0) | Sin prueba determinista (carrera de hilos); razonado |
| 6 | Media | backfillPeople consultaba la red | Corregido (a45f1e0) | Sin prueba (cambio de una línea a la caché) |
| 7 | Baja | Siguiente candidata sin título tras rechazar | Corregido (e37dd37) | k04 (fallaba antes) |
| 8 | Baja | CoverErrors.classify: desconocido → INVALID | No es defecto: reportBroken vuelve a comprobar con verify() antes de dar por mala una portada; classify solo decide si se mira la conexión | — |
| 9 | Media | Regla de persona con número deja de cumplir sin homónimos | Corregido (a45f1e0) | AuthorSearchM4Test.a17 (fallaba antes) |
| 10 | Baja | Reordenar manda las ocultas al final | Corregido (a45f1e0) | CollectionsM4Test.t19b (fallaba antes) |
| 11 | Baja | edit()/setSort() fuera de transacción | Corregido (a45f1e0) | Sin prueba (carrera) |
| 12 | Baja | Indicador «Buscando portada» sin reiniciar | Corregido (a45f1e0) | Sin prueba (una línea) |

## Revisión con Ponytail (ponytail-review 5.4.0) del diff da8d3fe..HEAD, app/src/main (50 archivos, +7203/−278)

Carga supuesta: una persona, Biblioteca de hasta 2000 obras (las cifras de los benchmarks).

| # | Grupo | Hallazgo | Caso concreto | Estado |
|---|---|---|---|---|
| P1 | Debería | `backfillPeople` hacía 3 consultas por obra sin autores en cada apertura | 2000 obras sin autores: 225 ms (JVM, medido) en cada arranque, compitiendo con la primera carga | Corregido: 4 consultas en total, 9,7 ms; prueba a18 |
| P2 | Debería | `PeopleIndex.build` se rehacía con cada cambio de progreso, formatos o datos | 2000 obras con autores: 36 ms (JVM, medido) por cada emisión | Corregido: solo cuando cambian obras o autores |
| P3 | Bonito | `MalIdentifier.identify` llama a `facts()` dos veces (corrección #4) | Unas consultas locales más por identificación, que ya espera a la red | Se deja: la segunda lectura es la que trae los títulos aprendidos |
| P4 | Bonito | `CollectionsScreen.kt` tiene 1463 líneas | Ningún fallo concreto | Se deja (dividir no cambia comportamiento; M4 no pide simplificar) |

- Duplicados: no se encontraron funciones casi copiadas entre archivos (nombres repetidos son DAO/observadores distintos).
- Atajos marcados (`shortcut:`/`ponytail:`): ninguno en app/src/main (ponytail-debt sin entradas).

## Después de la revisión

- **Arranque de la Biblioteca** (hallado al medir M3 frente a M4, ver [m4-rendimiento.md](m4-rendimiento.md)):
  las tareas de cada sesión competían con la primera lista (50,5 ms con 2000 obras frente a 30,9 en M3). Ahora
  empiezan después de mostrarla: 27,3 ms.
- **Copia previa a la migración**: M4 ya la hace al pasar de la v25 a la v26 (en M3 comparaba con una versión
  fija y no se hacía); comprobado en el emulador (E6).
- **Textos que no coincidían con la pantalla** (hallado en el emulador y al escribir la guía del teléfono): el
  botón «Añadir a colección» y la ubicación de «Volver a buscar coincidencias», corregidos en la app, los
  tutoriales y las novedades.

## Límites

- El emulador no tiene aceleración por hardware: sus tiempos no sirven como medida y Android mostró avisos de «no
  responde» también con M3 (análisis en [m4-recorridos-emulador.md](m4-recorridos-emulador.md)).
- Nada de esto es una comprobación en el teléfono.
