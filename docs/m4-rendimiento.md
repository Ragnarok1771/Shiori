# M4: rendimiento antes y después

**Nivel: simulado.** Todo se midió en el ordenador de compilación (JVM + Robolectric), con obras inventadas y
sin ninguna petición real a proveedores ni a MyAnimeList. Sirve para comparar M3 con M4; **no dice cuánto tarda
en el teléfono** y no promete ningún tiempo.

## Cómo se midió

- Prueba bajo demanda `LibraryBenchmark` (`./gradlew :app:testDebugUnitTest --tests '*LibraryBenchmark*'
  -Dperf=<archivo.md>`). Sin `-Dperf` no se ejecuta.
- Bibliotecas de 100, 500 y 2000 obras. Mediana de 5 ejecuciones por tamaño.
- «Abrir» es el tiempo hasta tener calculada la lista que se pinta, desde la base de datos, sin dibujarla.
- La misma prueba, sin cambios, con el código de M3 (v1.0.150, `da8d3fe`) y con el de M4.
- Entre una ejecución y otra de la misma versión los tiempos de «Abrir» varían unos ±10 ms.

## Biblioteca

| Obras | Abrir: M3 → M4 (ms) | Buscar | Filtrar por estado | Ordenar por título | Listas calculadas al abrir |
|---|---|---|---|---|---|
| 100 | 19,5 → 17,2 | 0,3 → 0,5 | 0,2 → 0,4 | 0,2 → 0,3 | 2 → 2 |
| 500 | 22,9 → 20,3 | 0,5 → 0,5 | 0,3 → 0,4 | 0,2 → 0,5 | 2 → 2 |
| 2000 | 30,9 → 27,3 | 1,1 → 1,0 | 0,6 → 0,6 | 0,2 → 0,4 | 2 → 2 |

Buscar, filtrar y ordenar quedan por debajo de 1,1 ms en los tres tamaños; las diferencias de décimas son ruido.

### Lo que se encontró y se corrigió durante la auditoría

La primera medición de M4 dio **50,5 ms** al abrir con 2000 obras (M3: 30,9). El cálculo de la pantalla no era
más lento: sin las tareas de segundo plano de cada sesión daba 28,2 ms. La causa era que tres tareas nuevas
(completar autores de las obras antiguas, completar géneros y buscar portadas que faltan) arrancaban al mismo
tiempo que el primer cálculo y competían con él.

Corrección (`LibraryViewModel.startBackgroundWork`): esas tareas empiezan **después** de que la primera lista
esté calculada, y la de autores fuera del hilo principal. No se quitó ninguna tarea, ni límite de caché, ni
calidad de imagen, ni precarga; no hay esperas artificiales. Resultado: 27,3 ms con 2000 obras (tabla de arriba).

Mediciones intermedias, para que se vea el camino:

| Medición | 100 | 500 | 2000 |
|---|---|---|---|
| M4, primera medición | 25,2 | 27,8 | 50,5 |
| M4 sin tareas de segundo plano (solo diagnóstico) | 20,9 | 26,0 | 28,2 |
| M4 con autores fuera del hilo principal | 28,5 | 30,4 | 59,4 |
| M4 con las tareas tras el primer cálculo (versión final) | 17,2 | 20,3 | 27,3 |

## Colecciones

`CollectionsM4Test.t42_largeLibraries`: 15 colecciones (10 inteligentes con 3 condiciones y 5 manuales de 400
obras) sobre 2000 obras se calculan en **25 ms** en la última ejecución de la suite. La prueba comprueba además
que cada colección inteligente cuenta exactamente las obras que cumplen sus reglas. Su límite (5 s) solo existe
para detectar algo desproporcionado.

## Lo que queda para el teléfono

- Abrir la Biblioteca, Colecciones, la ficha y el Calendario con la biblioteca real (`m4-checklist-telefono.md`).
- La primera apertura tras actualizar desde M3 tarda algo más: se hace una copia de la base de datos antes de
  migrarla (una sola vez).
- En el emulador de este entorno (sin aceleración) los tiempos no valen como medida
  (`m4-recorridos-emulador.md`).
