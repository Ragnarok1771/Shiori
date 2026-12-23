# M9 (con M8.1) — Rendimiento (simulación)

**Qué es esto:** mediciones en la JVM con Robolectric y obras inventadas. **No son mediciones en un teléfono.** Sirven
para comparar la misma operación entre la v1.0.229 (publicada, `066e9a3`) y M9 con el mismo código de medición, en la
misma máquina y una detrás de otra. Un resultado favorable aquí no prueba que en el teléfono vaya igual de bien.

Cómo repetirlas (en cada versión):

```
./gradlew testDebugUnitTest --tests '*LibraryBenchmark' -Dperf=/ruta/biblioteca.md
./gradlew testDebugUnitTest --tests '*FichaOpenM51Benchmark' -Dperf=/ruta/ficha.md
```

Los dos archivos de medición son idénticos en las dos versiones.

## Qué podía empeorar con M9

- **Biblioteca:** cada tarjeta lee su estilo (un valor que no cambia mientras no se toca la apariencia) y la lista
  apunta el nombre de la fuente de cada obra (una búsqueda en un mapa que ya estaba en memoria).
- **Fichas:** las secciones secundarias se recorren en el orden elegido. Una sección plegada u oculta no se compone,
  así que no hace ninguna consulta.
- **Tema y texto:** se calculan una vez al cambiar un ajuste, no en cada fotograma.

## Biblioteca (de la base de datos a la lista lista para pintar)

| Obras | Abrir v1.0.229 (ms) | Abrir M9 (ms) | Buscar v1.0.229 / M9 (ms) | Filtrar v1.0.229 / M9 (ms) | Ordenar v1.0.229 / M9 (ms) | Listas al abrir |
|---|---:|---:|---:|---:|---:|---:|
| 100 | 21,0 | 20,9 | 0,4 / 0,5 | 0,3 / 0,3 | 0,1 / 0,3 | 2 / 2 |
| 500 | 23,8 | 18,9 | 0,5 / 0,6 | 0,4 / 0,4 | 0,2 / 0,2 | 2 / 2 |
| 2.000 | 31,1 | 32,5 | 1,2 / 1,2 | 0,6 / 0,6 | 0,2 / 0,2 | 2 / 2 |

Diferencias dentro del ruido de una sola repetición. Esta medición llega hasta 2.000 obras; la de 10.000 obras de
M8 (Calendario y entrega de avisos) no depende de M9.

## Apertura de la ficha (10 a 2.000 capítulos, dos pasadas)

Medianas de todos los casos de cada grupo, en ms desde el toque:

| Grupo | Primer fotograma 229 / M9 | Fin de la subida 229 / M9 | 1ª fila compuesta 229 / M9 | Peor fotograma en la subida 229 / M9 | Fotogramas > 50 ms en la subida (suma) 229 / M9 |
|---|---:|---:|---:|---:|---:|
| Primera apertura | 65,5 / 73,5 | 211 / 210 | 229,5 / 228 | 35,5 / 36 | 7 / 4 |
| Siguiente apertura | 82 / 65,5 | 219 / 218,5 | 63 / 52 | 43 / 42,5 | 7 / 4 |
| Datos al momento o bloqueados | 55 / 51,5 | 191 / 197 | 209 / 214,5 | 25 / 28,5 | 0 / 0 |

No hay apertura escalonada nueva: la lista sigue llegando con la ficha y la subida termina a la misma altura.

## Pendiente

- Todo en el teléfono: fluidez al cambiar de tema muchas veces seguidas, al desplazarse por una Biblioteca grande con
  las etiquetas debajo de la portada, y al abrir fichas con secciones plegadas.
- No se midió el lector: M9 no lo toca (solo recibe el tema).
