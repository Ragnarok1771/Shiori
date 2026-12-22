# M5: rendimiento antes (v1.0.208) y después

Tres niveles que no se mezclan:

- **Simulado (JVM + Robolectric)**: la app entera con obras INVENTADAS y MangaDex simulado; compara las dos versiones en
  la misma máquina. No son tiempos de un teléfono.
- **Emulador**: no hay emulador en este entorno de desarrollo (sin aceleración y sin la herramienta `android`); no se
  midió nada en emulador para M5.
- **Teléfono**: nada de esta página está medido en un teléfono. «Medición de apertura» (Información técnica de la
  ficha) da los datos del tuyo.

Pruebas que generan estas tablas (solo bajo demanda, `-Dperf=<archivo.md>`): `FirstWorkM5Benchmark` (primera obra de
«Leyendo»), `NavPerfM5Benchmark` (navegación con 2000 obras; la misma prueba se corrió sobre la v1.0.208) y
`StageBPerformanceTest` (extensiones, tiempo virtual).

## 1. La primera obra de «Leyendo» se abría a saltos

Medición en Robolectric (MainActivity + DemoServer, obras inventadas), **no en un teléfono**. Mismo equipo, mismo
orden de casos; la primera prueba de cada ejecución es calentamiento y no cuenta. Las tablas completas van en el paquete privado de la entrega.

### Causa encontrada

Cada apertura de una ficha escribía en la base de datos **durante la subida**: `library` (marcar vistos los
capítulos nuevos, aunque no hubiera cambios), `work_tracking` (dos veces: estado de publicación), `external_meta`
(catálogos) y `ref_meta`. La escritura en `library` hace que la Biblioteca que queda debajo de la ficha vuelva a
calcular todas sus tarjetas, recuentos, historial y resumen **en el hilo de la pantalla**, con un coste que crece con
el tamaño de la Biblioteca. La obra que está primera en «Leyendo» (orden «Actividad reciente») es la que tiene la
etiqueta NUEVO o la actividad más reciente: su primera apertura del día es la que más escribe (marca vistos, estado de
publicación), por eso el tirón «se mueve» con la primera posición. No hay nada especial en la posición en sí.

### Cambios (generales, sin excepciones por obra ni posición, sin esperas artificiales)

1. Lo que la ficha apunta al abrirse (géneros, estado de publicación, catálogos, marcar vistos) se hace cuando termina
   la subida (la espera ya existente de M4.4, como mucho 400 ms). La animación no cambia.
2. «Marcar vistos» no escribe si no hay nada que cambiar (antes escribía siempre e invalidaba la Biblioteca).
3. La Biblioteca rehace sus tarjetas (la parte pesada) fuera del hilo de la pantalla. Los filtros, el Historial y el
   Resumen, que van detrás y son ligeros, siguen en él: en la primera versión también salían fuera y, en una prueba, la
   cuadrícula se quedaba sin las tarjetas nuevas aunque el recuento ya estaba al día (ver «Fallos de la compilación»).
4. «Medición de apertura» dice ahora qué tablas se escribieron durante la subida (para comprobarlo en el teléfono).
5. Perfil de referencia (baseline profile) de la app: Android compila de antemano el código de Shiori al instalarla,
   así la primera apertura tras arrancar no se ejecuta interpretada (esto solo se nota en un dispositivo real; la JVM
   no lo refleja).

### Resultado (escrituras durante la subida)

| Caso | Antes | Después |
|---|---|---|
| 1.ª apertura (12 obras) | ref_meta, work_tracking ×2, library, external_meta | ref_meta (ficha en caché, no la mira la Biblioteca) |
| Otra vez (12 obras) | work_tracking ×2, library | ninguna |
| 2000 obras, 1.ª | ref_meta, work_tracking ×2, library, external_meta | ref_meta, source_checks |
| 2000 obras, otra vez | work_tracking ×2, library, source_checks | ninguna (o source_checks) |

### Fotogramas durante la subida (2000 obras, lo más parecido a una Biblioteca grande)

| Caso | Peor antes | Peor después | P95 antes | P95 después | > 33 ms antes | > 33 ms después |
|---|---:|---:|---:|---:|---:|---:|
| arranque · 1.ª | 41 | 27 | 27 | 22 | 1 | 0 |
| arranque · 2.ª | 34 | 25 | 33 | 20 | 1 | 0 |
| tras el arranque · 1.ª | 34 | 26 | 24 | 26 | 1 | 0 |

Repetida con el ajuste del cambio 3 (solo las tarjetas fuera del hilo de la pantalla), con 2000 obras (dos ejecuciones): el peor fotograma, entre 22 y 30 ms;
ningún fotograma de más de 33 ms (`rendimiento/despues/primera-obra-final.md` del paquete). Sin ningún trabajo
fuera del hilo de la pantalla, «2000 obras · arranque · 1.ª» vuelve a 50 ms con un fotograma de más de 33 ms
(`primera-obra-sin-hilo.md`): las tarjetas se quedan fuera.

Con 12 obras las diferencias están dentro del ruido de la JVM (la primera prueba de cada ejecución sigue siendo la
más lenta por la compilación en caliente: 52 ms antes, 67 ms después en «arranque · 1.ª»; en un teléfono esa parte la
cubre el perfil de referencia). No se promete ninguna velocidad concreta en el teléfono: para eso, «Medición de
apertura» en Información técnica de la ficha.


## 2. Navegación con 2000 obras (pestañas, Explorar, Descubrir, sin conexión, memoria)

Trabajo del hilo principal por fotograma (ms). Una ejecución de cada versión; las diferencias pequeñas son ruido.

| Caso | P95 antes | P95 después | Peor antes | Peor después | > 33 ms antes | > 33 ms después | Contenido antes / después |
|---|---:|---:|---:|---:|---:|---:|---|
| Explorar · 1.ª vez | 4,7 | 5,3 | 90 | 103 | 2 | 2 | 220 / 250 ms |
| Explorar · 2.ª vez | 4,2 | 3,9 | 71 | 65 | 1 | 1 | 28 / 25 ms (sin volver a buscar) |
| Descubrir · 1.ª vez | — | 3,5 | — | 34 | — | 1 | — / 177 ms |
| Descubrir · 2.ª vez | — | 3,6 | — | 30 | — | 0 | — / 58 ms (guardado una hora) |
| Biblioteca (2000 obras) | 7,7 | 5,8 | 168 | 155 | 2 | 2 | |
| Cambio rápido de pestañas (una cada 150 ms, 3 vueltas) | 47,7 | 13,2 | 143 | 128 | 9 | 4 | |
| Sin conexión · Inicio | 2,0 | 2,2 | 28 | 29 | 0 | 0 | |
| Sin conexión · Explorar (ya visto) | 2,0 | 1,8 | 25 | 24 | 0 | 0 | 50 / 49 ms |
| Sin conexión · Descubrir (ya visto) | — | 1,9 | — | 11 | — | 0 | — / 40 ms |
| Sin conexión · Biblioteca | 2,7 | 2,3 | 44 | 44 | 1 | 1 | |

Memoria tras 15 vueltas por todas las pestañas (montón de la JVM tras recolectar): 110 → 110 MB antes, 113 → 111 MB
después: no crece con la sesión. El cambio rápido de pestañas mejora porque la Biblioteca (2000 obras) ya no rehace
sus tarjetas en el hilo de la pantalla (cambio 3 de la sección 1). Descubrir hace como mucho cuatro búsquedas en
MangaDex por tanda y las guarda una hora: la segunda visita no consulta nada.

## 3. Muchas extensiones (5 a 210)

M5 no cambia el motor de búsqueda de Explorar; se vuelve a pasar la simulación de la etapa B (tiempo virtual, fuentes
rápidas, lentas y que no responden) para comprobar que sigue igual: con 210 extensiones el primer resultado de
«Todas las fuentes» llega a unos 830 ms del arranque simulado (12 880 con el algoritmo anterior a la etapa B), nunca
hay más de 7 consultas a la vez y una fuente lenta o rota no bloquea a las demás.

## Lo que no se midió

- La vuelta desde el lector: M5 no toca el lector ni su guardado de progreso; no se volvió a medir.
- Portadas pendientes frente a guardadas y obras con muchos capítulos al abrir desde Inicio en la medición de la primera
  obra (la apertura de fichas con 10 a 1000 capítulos ya se midió en M4.4).
- Cualquier tiempo en emulador o teléfono.
