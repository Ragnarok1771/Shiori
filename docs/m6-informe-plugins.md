# Cierre de M6 — Informe de plugins (Agent Skills, Ponytail y Android CLI)

## Agent Skills: revisión independiente

Un revisor independiente (`agent-skills:code-reviewer`, sin acceso a las conversaciones previas) leyó
`git diff f760a39..HEAD -- app/src` y el código conectado. No encontró nada crítico, ni bloqueos mutuos entre cerrojos,
ni bucles de renovación, ni llaves en mensajes o registros. Hallazgos y qué se hizo con cada uno:

| # | Hallazgo | Gravedad | Qué se hizo |
| --- | --- | --- | --- |
| 1 | Con «Sincronizar sola» y «Añadir obras nuevas» apagadas, una vinculación hecha a mano se marcaba como enviada al sincronizar sin llegar a la lista | Importante | **Corregido.** Se recuerda que la elegiste tú hasta que llega (preferencia `manual_add`, sin cambiar la base de datos). Prueba `MalManualFlowM6Test.manualLinkReachesTheListWhenYouSyncEvenWithoutAutoAdd` (falla si se quitan las dos rutas del arreglo) |
| 2 | La retención de la búsqueda manual podía quedarse puesta (carrera al abrir y cerrar deprisa, o cierres sin «Cancelar»: elegir, confirmar, girar la pantalla) | Menor | **Corregido.** Poner y quitar van en orden con un cerrojo, se suelta la misma obra que se retuvo y se suelta siempre que el diálogo se cierra |
| 3 | Con la sesión cerrada a mitad, la sincronización seguía recorriendo la Biblioteca y el mensaje no pedía volver a conectar | Menor | **Corregido.** Se detiene y dice «Vuelve a conectar la cuenta en Ajustes» |
| 4 | Si se conectaba otra cuenta durante una sincronización larga, lo de la primera podía enviarse con la segunda | Menor (anterior a M6) | **Corregido en la sincronización completa:** se detiene si cambia la cuenta. El envío de una sola obra (`push`) mantiene una ventana muy pequeña; no se tocó |
| 5 | El final de la reparación (títulos rechazados y respaldo de títulos) quedaba fuera de la comprobación «la vinculación no cambió» | Menor | **Corregido.** Va en el mismo paso protegido |
| 6 | La búsqueda de portada de `forget()` ocurre con el cerrojo tomado | Menor (solo latencia) | **No cambiado.** No hay riesgo de bloqueo; solo puede retrasar otra vinculación mientras se busca una portada. Queda anotado |
| 7 | «Volver a buscar» ya no avisaba del conflicto cuando el número de la coincidencia era de otra obra | Menor | **Corregido.** Vuelve a quedar «En conflicto», con su explicación |
| 8 | Hueco en las pruebas: faltaba la sincronización posterior con la sincronización automática apagada | Menor | **Cubierto** con la prueba del punto 1 |
| 9 | Un 403 del servidor de renovación se trata como permiso retirado | Por verificar | **No cambiado.** Sin respuestas reales de MyAnimeList (no se consulta su API desde aquí), no hay pruebas de que un 403 sea temporal. 408 y 429 sí se tratan como temporales |

Además, al revisar el punto 1 apareció otro fallo anterior a M6: al cerrarse la sesión (caducada, revocada o
desconectada) se borraba todo el archivo de preferencias de la sesión, y con él «Sincronizar sola», que volvía a
activarse. **Corregido:** solo se borran las llaves de la sesión. Lo comprueba
`MalSessionM6Test.rejectedRenewalAsksToReconnectAndKeepsEverythingLocal`.

## Ponytail (complejidad)

- Las correcciones usan lo que ya había: el cerrojo de identificación, el archivo de preferencias y las colas
  existentes. No hay tablas, migraciones, dependencias ni capas nuevas.
- Lo único nuevo es un cerrojo (`refsLock`) y un conjunto en preferencias (`manual_add`).
- Queda una deuda: la búsqueda de portada dentro del cerrojo (punto 6). Merece cambiarse si la comprobación de
  vinculaciones se vuelve lenta en bibliotecas grandes.

## Android CLI

- Sin dispositivo ni emulador con pantallas en este entorno: no se pueden recorrer pantallas con `android layout` ni
  `android screen`.
- `android analyze` se usa con el APK publicado (`apk-analisis.txt` del paquete privado) para el paquete, la versión,
  los permisos y el tamaño.
- La sonda de extensiones corre en el emulador de la CI (Android 14) con el APK de publicación.

## Pruebas: simuladas frente a reales

- Todo lo de este informe se comprobó con MyAnimeList **simulado** (renovación y API) y obras inventadas.
- Nada se probó contra la cuenta real ni en el teléfono.

## M6.1

- **Agent Skills (`code-reviewer`)**, revisión independiente del cambio, solo lectura: 14 hallazgos. Corregidos los
  que tenían un caso concreto (carrera entre un envío y una decisión, 404 permanente, reintento de lo autorizado,
  «Sincronizar ahora» durante otra sincronización, sesión al guardar la cuenta y al renovar, transferencia de cuenta).
  Se descartó purgar elecciones a mano que no coinciden (crearía otra carrera). Detalle y pruebas en
  `m6-matriz-cumplimiento.md`.
- **Ponytail**: sin tablas, migraciones ni dependencias nuevas. Lo nuevo es el formato de cada elección a mano
  (obra, número, cuenta y si espera), una comprobación transaccional en el DAO y un número de sesión en el cliente.
  Pagada la deuda de M6: la portada y los datos públicos ya no se buscan dentro del cerrojo de identificación.
- **Android CLI**: igual que en M6. Sin dispositivo ni pantallas en este entorno. `android analyze` sobre el APK
  publicado; la sonda de extensiones corre en el emulador de la CI.
- **Prueba de interfaz**: el recorrido manual completo (panel MAL › pendientes › ficha › candidata › Cancelar ›
  Vincular) se ejecuta con Compose sobre Robolectric (`MalManualUiM61Test`). No es el teléfono.
- **Prueba inestable**: `CalendarM4Test` cerraba la base de datos con un ViewModel aún leyendo (falló la
  compilación 220 de la rama). Se corrige en la prueba, sin tocar el Calendario.
