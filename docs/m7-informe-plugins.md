# M7 — Informe de plugins (Agent Skills, Ponytail y Android CLI)

## Agent Skills: revisión independiente

Un revisor independiente (`agent-skills:code-reviewer`, sin acceso a las conversaciones previas) leyó el diff de M7
desde la v1.0.221 y el código conectado. No encontró nada crítico. Hallazgos y qué se hizo con cada uno:

| # | Hallazgo | Gravedad | Qué se hizo |
| --- | --- | --- | --- |
| 1 | «Marcar como leído» en el lector tras llegar al final de un salto contaba como lectura real de ese día | Importante | **Corregido.** Solo cuenta como lectura si se llegó al final leyendo; si no, queda «a mano». Prueba `ActivityM7Test.markingReadAfterAJumpIsByHandNotActivity` |
| 2 | La comparación de «obras terminadas» con un periodo anterior a M7 mostraba un 0 falso (antes no se apuntaban) | Importante | **Corregido.** Solo se compara si el periodo anterior es posterior al primer dato que M7 registra. Prueba `PeriodsM7Test.worksDoneAreNotComparedWithDaysBeforeTheyWereRecorded` |
| 3 | Borrar los datos de una obra podía bajar el total del día por debajo de lo de las otras obras | Menor | **Corregido.** Nunca baja de la suma de las otras obras ese día. Prueba `ActivityM7Test.eraseNeverTakesTimeFromOtherWorks` |
| 4 | Pausar un objetivo sacaba del historial el periodo de ese día | Menor | **Corregido.** La pausa empieza al día siguiente; lo de hoy cuenta. `GoalsM7Test.historyListsClosedPeriodsAndSkipsFullyPausedOnes` |
| 5 | Un intervalo personalizado pausado entero seguía en el historial | Menor | **Corregido.** `GoalsM7Test.customIntervalPausedBeforeItStartsLeavesNoResult` |
| 6 | Diferencias que se redondean a 0 se veían como «(−0 %)» o «+0 min» | Menor | **Corregido.** Sin porcentaje si es 0 y «igual» si la diferencia no se ve. `PeriodsM7Test.noMisleadingPercentages` |
| 7 | Progreso de objetivos y recuento de la ficha calculados en cada recomposición | Menor | **Corregido.** Se recuerdan entre recomposiciones; el recuento de la ficha se hace solo al desplegar «Tus estadísticas» |
| 8 | El aviso de borrar una obra no mencionaba el tiempo de lectura apuntado | Menor | **Corregido.** Añade «N min de lectura (también se descuentan del tiempo de esos días)». Comprobado en `ActivityM7Test.eraseNeverTakesTimeFromOtherWorks` |

## Ponytail (revisión de calidad y complejidad)

Revisión del diff de M7 con `ponytail:ponytail-review`, centrada en duplicados de actividad, fechas, medianoche y
zona horaria, trabajo en el hilo principal y código sobrante. Carga supuesta: una persona en su teléfono, con
bibliotecas de hasta 10.000 obras.

Lo comprobado sin hallazgos:

- **Duplicados:** las lecturas en el lector se apuntan una vez por capítulo (relecturas aparte); lo marcado a mano o por
  MyAnimeList se apunta solo si el capítulo no constaba leído; restaurar dos veces la misma copia no duplica (clave
  primaria de los eventos y fusión por el mayor del tiempo); el cambio de fuente y la alternativa de un capítulo no
  crean lecturas nuevas.
- **Medianoche y zona horaria:** los tramos de lectura se reparten entre los días que cruzan con la zona del teléfono;
  el cambio de horario de Chile (que ocurre a medianoche) lo resuelve `atStartOfDay` de Java. El Resumen se recalcula
  solo al cambiar el día.
- **Hilo principal:** el cálculo del Resumen va en `Dispatchers.Default`; la ficha no consulta nada hasta desplegar.

Hallazgos y qué se hizo:

| # | Hallazgo | Qué se hizo |
| --- | --- | --- |
| 1 | Pausar un objetivo no dejaba de contar, aunque el tutorial dice que sí (un objetivo semanal pausado de lunes a miércoles contaba lo leído el martes) | **Corregido.** Los días en pausa no cuentan (desde el día siguiente a pausar hasta el día antes de reanudar). Prueba `GoalsM7Test.daysInPauseDoNotCount` |
| 2 | Pasar muchas obras a «Completado» a la vez hacía una consulta por obra para no apuntarlas dos veces el mismo día | **Corregido.** Una sola consulta para todas |

No se añadieron tablas, migraciones, dependencias ni capas para estas correcciones.

## Android CLI (análisis del APK de publicación)

`android analyze` sobre el APK de publicación compilado en local con el código de M7, comparado con el APK publicado
de la v1.0.221:

| | v1.0.221 | M7 |
| --- | --- | --- |
| Paquete | com.mangamanhwa.app | com.mangamanhwa.app |
| Permisos declarados | 8 | Los mismos 8 (ninguno nuevo) |
| Dex sin comprimir | 12,51 MB | 12,88 MB (+0,37 MB, las pantallas y cálculos de M7) |
| R8 | Activado, modo completo | Activado, modo completo |
| Aviso de optimización del dex | Sí (ya estaba) | Igual |

El aviso de «baja tasa de optimización del dex» ya aparecía en versiones anteriores y no lo causa M7. La comprobación
de la API compartida con las extensiones (2.896 clases públicas) pasa igual que antes. Lint de la compilación de
publicación: 0 errores y 33 avisos, los mismos tipos y número que la v1.0.221 (uno nuevo, de un contador del gráfico,
se corrigió usando `mutableIntStateOf`, no ocultándolo).
