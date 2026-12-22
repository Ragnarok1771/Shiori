# M6 — Matriz de aceptación (§14)

**Estado general:**

- AniList **no se integra** porque sus condiciones de uso no lo permiten en apps de seguimiento
  (`docs/m6-viabilidad-anilist.md`). Por eso las filas que solo tienen sentido con AniList quedan
  **«Bloqueado (AniList)»**: no hay nada que probar y no se presenta ninguna prueba como hecha.
- Lo de MyAnimeList y el resto de la app se comprueba con las pruebas automáticas existentes y con las nuevas de M6-1.

**Niveles:**

- **Automática:** prueba en el ordenador, con obras y números inventados, base de datos en memoria y MyAnimeList
  simulado.
- **Teléfono:** pendiente de tu comprobación. Nada de esta tabla se ha comprobado en un teléfono real.

| # | Requisito | Estado | Cómo se comprueba | Nivel |
|---|---|---|---|---|
| 1 | Sin cuentas conectadas | Cumple: sin cuenta no hay botón de seguimiento y todo lo local funciona | `MalSyncTest`, `LibraryTest`, suite completa | Automática |
| 2 | Solo MyAnimeList | Cumple (sin cambios, salvo M6-1) | `MalSyncTest`, `MalSyncNowM44Test`, `MalPanelM5Test` | Automática |
| 3 | Solo AniList | Bloqueado (AniList) | — | — |
| 4 | Ambos servicios | Bloqueado (AniList) | — | — |
| 5 | Conexión y desconexión | MyAnimeList: cumple (desconectar borra los tokens); AniList: bloqueado | `MalTokensTest.logoutRemovesTokens` | Automática |
| 6 | Credenciales caducadas o revocadas | MyAnimeList: sin cambios en M6 y **sin prueba automática específica** (la renovación existe desde fases anteriores); AniList: bloqueado | — | Teléfono pendiente |
| 7 | Identificación multilingüe | Cumple (MyAnimeList) | `MalIdentifyM41Test`, `MalIdentifyM43Test`, `AltTitleParserM43Test` | Automática |
| 8 | Referencias externas | Cumple (MangaDex y MangaUpdates hacia MyAnimeList) | `MalIdentifyM4Test`, `MalIdentifyM43Test` | Automática |
| 9 | Obras homónimas | Cumple: quedan por confirmar | `MalConfidenceM44Test`, `MalFixesM5Test` | Automática |
| 10 | Novelas frente a adaptaciones | Cumple | `NovelRefsTest`, `MalConfidenceM44Test` | Automática |
| 11 | Vinculaciones seguras y dudosas | Cumple: «Vincular automáticamente» solo vincula lo seguro | `MalIdentifyM4Test`, `MalManualFlowM6Test.automaticReviewDoesNotDecideWhileTheManualSearchIsOpen` | Automática |
| 12 | Confirmación manual obligatoria | **Corregido en M6-1**: buscar a mano y «Volver a buscar» nunca vinculan solos | `MalManualFlowM6Test.manualSearchNeverLinksWithoutConfirmation`, `MalIdentifyM4Test.r05` | Automática |
| 13 | Cancelar sin modificar | Cumple: cancelar no vincula ni envía nada | `MalManualFlowM6Test.manualSearchNeverLinksWithoutConfirmation` (pasos 7 y 8) | Automática |
| 14 | Cambio de vinculación | Cumple | `MalManageM44Test`, `MalProvenanceM44Test` | Automática |
| 15 | Limpieza de metadatos anteriores | Cumple, y no retira una vinculación cambiada a la vez (M6-1) | `MalProvenanceM44Test`, `MalManualFlowM6Test.repairDoesNotUndoALinkChangedMeanwhile` | Automática |
| 16 | Importar sin duplicados | Cumple (MyAnimeList) | `MalSyncTest` | Automática |
| 17 | Sincronizar el progreso | Cumple; al confirmar se respeta «Sincronizar sola» (M6-1) | `MalSyncNowM44Test`, `MalManualFlowM6Test.confirmingRespectsAutomaticSyncOff` | Automática |
| 18 | Conflictos entre servicios | Bloqueado (AniList): con un solo servicio no hay conflicto entre servicios | — | — |
| 19 | Valoraciones privadas | Cumple: no se envían a ningún servicio | `RatingsM3Test`, `MalSyncTest` | Automática |
| 20 | Reseñas y notas | Cumple: quedan en el móvil | `ReviewsRemovalM3Test`, `BookmarksM2Test` | Automática |
| 21 | Sin internet | Cumple | `OfflineProgressTest`, `MalSyncTest` | Automática |
| 22 | Operaciones pendientes | Cumple (cola persistente de MyAnimeList) | `MalSyncTest`, `MalSyncNowM44Test` | Automática |
| 23 | Límites de solicitudes | MyAnimeList: consultas acotadas por intento y separadas entre sí (sin cambios en M6); AniList: bloqueado | `MalIdentifyM41Test`, `MalIdentifyM43Test` | Automática |
| 24 | Fallos temporales del servidor | Cumple: un 503 es un error, no «sin coincidencias» | `MalIdentifyM4Test` (búsqueda con 503) | Automática |
| 25 | Restaurar copias anteriores | Cumple: sin cambios en el formato de copia; base de datos v28 | `BackupTest`, `BackupM4Test`, `PresentationM5Test` | Automática |
| 26 | Actualización desde la v1.0.216 | Cumple: sin migraciones nuevas (v28) | `MigrationV18Test`, suite completa | Automática; teléfono pendiente |
| 27 | Sin eliminaciones remotas automáticas | Cumple | `MalManageM44Test` | Automática |
| 28 | Sincronizaciones concurrentes | Cumple; también la comprobación frente a un cambio de vinculación simultáneo | `MalFixesM5Test.twoQuickTapsStartOneCheck`, `MalManualFlowM6Test.repairDoesNotUndoALinkChangedMeanwhile` | Automática |
| 29 | Rendimiento de Biblioteca | Sin regresión: M6-1 no añade consultas al abrir ni al desplazar | `StageBPerformanceTest`, `LibraryTest` | Automática |
| 30 | Fluidez de las fichas | Sin regresión: la retención es memoria; no hay consultas nuevas al abrir | `FichaOpeningM44Test`, `DetailOpenTest` | Automática; teléfono aceptado en M5.1 |
| 31 | Regresión del lector | Cumple | `Reader*Test` | Automática |
| 32 | Regresión de las descargas | Cumple | `DownloadsRedesignTest`, `AutoDownloadsTest`, `DownloadErrorsM2Test` | Automática |
| 33 | Calendario | Cumple, sin cambios | `CalendarAcceptanceTest`, `CalendarM43Test` | Automática |
| 34 | Compatibilidad de extensiones | Cumple, sin cambios | `ExtensionsTest`, `ExtensionStabilityTest` | Automática |
| 35 | Sin datos sensibles en diagnósticos | Cumple: no hay tokens nuevos; los de MyAnimeList siguen fuera | `MalTokensTest`, `BackupTest` | Automática |
| 36 | Tutoriales y documentación | Cumple: «Volver a buscar coincidencias» (revisión 3) y «Buscar coincidencias a mano» (revisión 2); textos de AniList corregidos; documentación de usuario y documento maestro | `TutorialsTest` | Automática |

## Recorrido de §3.2 (búsqueda manual de MyAnimeList)

`MalManualFlowM6Test.manualSearchNeverLinksWithoutConfirmation` sigue los diez pasos con el modelo de la ficha
(`DetailViewModel`) y la misma decisión de confirmación que la pantalla (`pickNeedsConfirmation`):

1. La obra sale en «Revisar pendientes».
2. Se busca por su título en español y por el inglés.
3. Aparece la coincidencia de confianza alta.
4. Se pulsa «Volver a buscar coincidencias».
5. Sigue sin vincular; queda «por confirmar».
6. Se elige la candidata, y la ficha pide confirmación.
7. Se cancela.
8. No cambia ninguna vinculación y no se envía nada a la cuenta.
9. Se repite y se confirma.
10. Queda vinculada y se envía una vez, con «Sincronizar sola» activada.

Además, la prueba lanza una identificación automática de fondo con la búsqueda abierta, y no vincula la obra.

El diálogo con su campo de texto no se pulsa en la prueba: en Robolectric un `AlertDialog` con un campo de texto
nunca queda en reposo. Lo que hacen sus botones se llama directamente: «Cancelar» no llama a nada y «Vincular»
llama a `malLink`.
