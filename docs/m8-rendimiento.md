# M8 — Rendimiento (simulación)

**Qué es esto:** mediciones en la JVM con Robolectric y una base de datos en memoria con obras inventadas. **No son
mediciones en un teléfono.** Sirven para comparar la misma operación entre la v1.0.223 (publicada, `8f6f376`) y M8 con el
mismo código de medición y en la misma máquina. Un resultado favorable aquí no prueba que en el teléfono vaya igual de bien.

Cómo repetirlas:

```
./gradlew testDebugUnitTest --tests '*NoticesBenchmark*' -Dperf=/ruta/resultado.md
./gradlew testDebugUnitTest --tests '*NoticesEditorialBenchmark*' -Dperf=/ruta/resultado.md
```

`NoticesBenchmark` usa solo funciones que ya existían en la v1.0.223, así que se ejecutó igual en una copia de trabajo de
esa versión. `NoticesEditorialBenchmark` mide una pasada que no existe en la v1.0.223 (no hay con qué compararla).

## Calendario y entrega de avisos (v1.0.223 frente a M8)

«Entrega de 20» = 20 obras con un capítulo nuevo cada una, desde que se apuntan hasta que se muestran.

| Obras | Calendario v1.0.223 (ms / consultas) | Calendario M8 | Entrega de 20 v1.0.223 (ms / consultas) | Entrega de 20 M8 |
|---:|---:|---:|---:|---:|
| 200 | 89 / 203 | 93 / 203 | 134 / 185 | 143 / 119 |
| 2.000 | 242 / 2.003 | 242 / 2.003 | 32 / 185 | 34 / 115 |
| 10.000 | 647 / 10.003 | 652 / 10.003 | 22 / 185 | 20 / 118 |

- **Calendario:** el mismo número de consultas en las dos versiones. Hace una consulta por obra, igual que antes de M8: no
  es una regresión de M8 y no se ha tocado. Los milisegundos varían unos ±10 % de una ejecución a otra.
- **Entrega:** la primera versión de M8 hacía **727 consultas (61 ms)** con 20 obras, frente a 185 (22 ms) en la v1.0.223,
  porque guardaba cada aviso uno por uno. Se corrigió agrupando las escrituras (un insert para todos los avisos, un cambio
  de estado por lote de hasta 500). Ahora son 115–119 consultas, también tras las correcciones de la revisión (el
repartidor comprueba en una sola consulta por lote si un capítulo se leyó mientras repartía). La primera fila (200 obras) incluye el arranque de la
  base de datos en las dos versiones.

## Pasada editorial (nueva en M8)

Se ejecuta después de cada revisión en segundo plano y compara el estado de cada obra con el último que se vio.

| Obras | Primera pasada (ms / consultas) | Sin cambios (ms / consultas) | 1 % de obras cambia (ms / consultas / avisos) |
|---:|---:|---:|---:|
| 200 | 57 / 833 | 8 / 14 | 15 / 54 / 2 |
| 2.000 | 90 / 8.033 | 16 / 14 | 30 / 177 / 20 |
| 10.000 | 179 / 40.030 | 59 / 16 | 69 / 737 / 100 |

- La **primera pasada** ocurre una sola vez tras actualizar: apunta el estado de cada obra sin avisar. Va en segundo plano,
  nunca en el hilo principal.
- Las pasadas siguientes solo escriben lo que cambia.
- Tras la revisión independiente, la pasada ya no reescribe la fila entera de cada obra con la copia leída al principio
  (podía pisar un silencio o una fecha guardados mientras tanto): crea la fila si falta y cambia solo esa columna, todo
  en una transacción. Por eso hace más consultas (antes 30.027 la primera vez con 10.000 obras) pero tarda menos
  (antes 775 ms), porque la transacción evita confirmar cada escritura por separado.

## Pendiente

- Medir en el teléfono, con la biblioteca real del usuario, el tiempo de abrir el Calendario y el de la revisión en segundo
  plano. Hacerlo solo en el teléfono, nunca publicando datos de su biblioteca.
- WorkManager puede retrasar las tareas programadas (fin de las horas de silencio, resumen diario) para ahorrar batería; la
  simulación no lo reproduce.
