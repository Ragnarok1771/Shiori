# M7 — Rendimiento de estadísticas y objetivos

Todas las cifras son **simulaciones** en el ordenador (JVM con Robolectric, sin GPU ni teléfono real), con datos
inventados. Sirven para comparar versiones en igualdad de condiciones, no para decir cuánto tarda en un móvil
concreto. **En el teléfono queda pendiente** (lista de comprobación del paquete de entrega).

## Cómo se calcula

- El Resumen lee la actividad con unas pocas consultas agregadas (ninguna por obra) y lo recalcula entero **fuera del
  hilo principal** (`Dispatchers.Default`), solo mientras el Resumen está abierto (se deja de observar 5 s después de
  salir).
- La sección «Tus estadísticas» de la ficha no consulta nada hasta que se despliega, y el recuento de capítulos sin
  leer de esa sección se hace solo al desplegarla.
- El progreso y el historial de cada objetivo se recuerdan entre recomposiciones (solo se rehacen si cambia el
  objetivo, el día o la actividad).

## Tamaños de biblioteca (`StatsM7SizesTest`)

20 capítulos leídos por obra repartidos en 3 años; cálculo completo de la vista de Actividad.

| Obras | Capítulos leídos | «Todo el historial» (ms) | «Esta semana» (ms) | Historial de un objetivo diario de 3 años (ms) |
|---:|---:|---:|---:|---:|
| 0 | 0 | 0 | 0 | 3 |
| 1 | 20 | 0 | 0 | 0 |
| 200 | 4.000 | 9 | 6 | 0 |
| 2.000 | 40.000 | 51 | 34 | 0 |
| 10.000 | 200.000 | 387 | 200 | 0 |

La prueba comprueba además los totales exactos en cada tamaño. Con 10.000 obras el cálculo tarda unos 0,4 s, pero en
segundo plano: la pantalla no se congela, solo tarda ese tiempo en aparecer la cifra.

## Comparación con la v1.0.221 (misma máquina, mismas pruebas)

### Biblioteca (`LibraryBenchmark`, abrir, ms)

| Obras | v1.0.221 | M7 |
|---:|---:|---:|
| 100 | 20,1 | 16,2 |
| 500 | 20,8 | 15,7 |
| 2.000 | 34,9 | 32,8 |

Buscar, filtrar y ordenar dan cifras parecidas en las dos versiones.

### Navegación (`NavPerfM5`, 2.000 obras, tiempo por fotograma en el hilo principal, ms)

| Caso | v1.0.221 media / P95 / peor | M7 media / P95 / peor |
|---|---|---|
| Biblioteca | 4,7 / 5,5 / 152,2 | 3,4 / 4,7 / 118,8 |
| Cambio rápido de pestañas | 7,4 / 23,5 / 134,4 | 6,5 / 19,0 / 125,2 |
| Inicio sin conexión | 0,8 / 2,1 / 28,4 | 0,8 / 1,6 / 32,1 |

Memoria: 112→111 MB (v1.0.221) y 113→111 MB (M7).

### Apertura de la ficha (`FichaOpenCompare`, primer fotograma, mediana, ms)

| Caso | v1.0.221 | M7 |
|---|---:|---:|
| 10 capítulos, primera apertura | 75 | 111 |
| 223 capítulos, primera apertura | 76 | 47 |
| 1.000 capítulos, primera apertura | 66 | 48 |

La primera apertura de la tanda es ruidosa (el compilador de la JVM aún está en frío, como ya se vio en M5.1): el caso
de 10 capítulos sale peor y los de 223 y 1.000 mejor. Capítulos en pantalla y fotogramas de más de 50 ms durante la
subida son parecidos; memoria 93 MB antes y después de 20 fichas en las dos versiones (pico 165 frente a 169 MB).

### Lector (`ReaderM2Benchmark`, tres pasadas)

| Versión | Abrir (ms) | Leer (ms) | Siguiente precargado | Siguiente (ms) | Restaurar (ms) | Peticiones | Memoria (MB) |
|---|---|---|---|---|---|---|---|
| v1.0.221 | 2.269 / 2.062 / 2.125 | 2.103 / 1.213 / 1.256 | 7 / 4 / 4 de 16 | 334 / 116 / 132 | 488 / 423 / 402 | 34 / 35 / 35 | 94 |
| M7 | 1.928 / 1.946 / 1.801 | 1.174 / 1.261 / 1.342 | 3 / 4 / 5 de 16 | 157 / 142 / 108 | 403 / 457 / 442 | 34 / 35 / 34 | 93–94 |

## Lectura honesta

- En simulación, M7 queda **equivalente a la v1.0.221 dentro del ruido** en Biblioteca, Inicio, ficha y lector.
- El cálculo de estadísticas crece con el historial (387 ms con 200.000 capítulos), siempre fuera del hilo principal.
- Ninguna de estas cifras es una medición en el teléfono.
