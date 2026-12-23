# M9 — Personalización: especificación

Escrita antes de conectar cada pantalla, como pide la autorización de M9. Al final, la matriz de aceptación relaciona
cada escenario con su prueba y dice con honradez qué queda por comprobar en el teléfono.

## 1. Lo que ya había (inventario)

| Pieza | Dónde | Qué hacía | Qué se hace en M9 |
|---|---|---|---|
| Ajustes › Apariencia | `ui/settings/SettingsScreen.kt` (`AppearancePage`) | Siete temas listos (Shiori, AMOLED, Océano, Bosque, Atardecer, Lavanda, Claro), rueda de color para principal, secundario, fondo, «NUEVO» y estados de lectura, «Restablecer todos los colores». | Se sustituye por el **centro de personalización** (`ui/settings/AppearanceCenter.kt`). Los colores guardados se leen igual (`theme_colors`): nadie pierde su tema. |
| Colores | `ui/theme/Theme.kt` (`ThemeColors`, `colorSchemeFor`) | Guardaba solo los colores cambiados. | Se reutiliza. Se añaden claves que, sin elegir, salen de las de siempre (superficies, textos, iconos, seleccionados, etiquetas, progreso, gráficos), por lo que nada cambia hasta que el usuario elige. |
| Orden y visibilidad de Inicio | `home_order`, `home_hidden` (M5) | Reordenar y ocultar secciones. | Se reutiliza tal cual. M9 añade, aparte, cuántas obras, tamaño de portada y fila o cuadrícula por sección, y un «Inicio mínimo». |
| Visualización de Biblioteca, Explorar y Descargas | `library_layout`, `explore_layout`, `downloads_layout` | 2, 3 o 4 columnas o lista, cada pantalla la suya. | Se reutiliza. El centro enlaza a esas mismas opciones; no las duplica. |
| Ajustes del lector | `ReaderOption` | Propios del lector, generales y por obra. | No se tocan. Las animaciones de M9 no afectan al lector ni al zoom. |
| Copias de seguridad | `SettingsRepository.exportAll/importAll` | Copian todas las preferencias de texto y sí/no. | Las dos claves nuevas (`appearance`, `appearance_profiles`) son de texto y entran solas. Una copia antigua, sin ellas, deja lo de serie. |

## 2. Decisiones de diseño

- **Sin migración ni tablas nuevas.** Toda la personalización vive en el almacén de ajustes (DataStore) en dos claves
  JSON. Si la apariencia es la de serie, la clave no se guarda.
- **Lo de serie es lo de antes.** `Appearance()` reproduce exactamente las tarjetas, Inicio, Calendario, fichas y
  animaciones de la v1.0.229. Al actualizar, la app se ve igual.
- **Tolerante con valores raros.** Una clave dañada, de otra versión o con números fuera de rango se lee con
  `ignoreUnknownKeys`/`coerceInputValues` y se corrige (`sanitized()`); nunca impide abrir Shiori.
- **Solo aspecto.** Ninguna opción cambia el seguimiento, las descargas automáticas, la entrega de avisos, las
  consultas a proveedores ni los datos. Ocultar un dato o una sección de la ficha no la compone (ni consulta nada).
- **Cada pantalla, sus tarjetas.** Biblioteca, Inicio y Explorar tienen un `CardStyle` propio.
- **Perfiles solo visuales.** Un perfil guarda colores, apariencia y orden/visibilidad de Inicio. El archivo exportado
  (`shiori-apariencia`, versión 1) no lleva cuentas, obras, historial, valoraciones ni nada personal; se importa con
  vista previa y explica por qué rechaza un archivo (no es de Shiori, versión más nueva, demasiado grande).
- **Contraste.** Se avisa si el texto queda por debajo de 4,5:1 o iconos y color principal por debajo de 3:1 frente
  al fondo, con «Corregir automáticamente» y «Volver a los colores de antes de corregir».
- **Animaciones.** Normales, reducidas (mitad de duración) o sin decorativas. No se pide cambiar ningún ajuste de
  Android y no se toca el zoom del lector.
- **Texto.** La escala de Shiori (85 %–130 %) se multiplica por la de Android; TalkBack sigue leyendo el título de
  una obra aunque se oculte en la tarjeta.

## 3. Qué hay en Ajustes › Apariencia

Vista previa con una obra de ejemplo y nueve secciones: Temas y colores; Tarjetas y portadas; Inicio; Biblioteca;
Explorar; Calendario; Fichas; Navegación y animaciones (también el tamaño del texto); Perfiles de apariencia. Cada
sección tiene su «Restablecer»; «Restablecer toda la apariencia» pide confirmación y no borra los perfiles.

Restablecer la apariencia nunca toca: biblioteca, historial, progreso, capítulos leídos, fuentes y extensiones,
descargas, colecciones, valoraciones y reseñas, marcadores y notas, estadísticas, objetivos, cuentas y vinculaciones,
sincronización ni avisos (comprobado en `resettingTheAppearanceTouchesNothingElse`: solo cambian `appearance`,
`theme_colors`, `home_order` y `home_hidden`).

## 4. Matriz de aceptación

Pruebas en `app/src/test/java/com/mangamanhwa/app/AppearanceM9Test.kt` salvo que se diga otra cosa. Son pruebas en la
JVM (Robolectric); «Teléfono» significa que falta verlo en un móvil real.

| # | Escenario | Prueba | Resultado |
|---|---|---|---|
| 1 | Actualizar conserva el aspecto | `afterUpdatingNothingChanges` | Automatizada |
| 2 | Temas listos (10 pedidos + Atardecer) y contraste de cada uno | `theTenThemesAndTheirLabelsAreKept` | Automatizada |
| 3 | Perfiles: crear, aplicar, exportar | `profilesExportAndImportOnlyVisualPreferences`, `backupsKeepTheAppearanceAndOldBackupsStillWork` | Automatizada (crear/duplicar/renombrar en pantalla: Teléfono) |
| 4 | Importar archivo válido e inválido | `profilesExportAndImportOnlyVisualPreferences`, `importedColorsWithoutAlphaStayOpaque` (colores escritos a mano sin transparencia) | Automatizada |
| 5 | Restablecer a lo de serie sin tocar datos | `resettingTheAppearanceTouchesNothingElse`, `theCenterChangesThemeAndExplainsTheReset` | Automatizada |
| 6 | Texto grande | `textScaleAddsToAndroidsOwn`; `LibraryCardsLayoutTest` con letra 1,3 | Automatizada / Teléfono |
| 7 | Dispositivo estrecho | `labelsBelowTheCoverNeverOverlap` (tarjeta de 90 dp) | Parcial; Teléfono |
| 8 | Claro, oscuro, AMOLED y seguir el modo del móvil | `theTenThemesAndTheirLabelsAreKept`, `followingThePhoneModeUsesALightThemeOnlyInLightMode` | Automatizada |
| 9 | Biblioteca vacía | Pruebas de Inicio y Biblioteca existentes (sin cambios de lógica) | Suite completa |
| 10 | 200 / 2.000 / 10.000 obras | `LibraryBenchmark` con 100, 500 y 2.000 (v1.0.229 frente a M9, ver `docs/m9-rendimiento.md`); 10.000 no se midió para M9 | Simulación parcial |
| 11 | Cambios rápidos de tema | `theCenterChangesThemeAndExplainsTheReset` | Automatizada; fluidez: Teléfono |
| 12 | Muchos capítulos en la ficha | Pruebas de ficha existentes (`FichaOpen*`), secciones ocultas no se componen | Suite completa |
| 13 | Ajustes independientes por pantalla | `libraryCardsShowOnlyWhatIsChosen`, `densityPresetsKeepCornersAndCover` | Automatizada |
| 14 | Copias nuevas y antiguas | `backupsKeepTheAppearanceAndOldBackupsStillWork` | Automatizada |
| 15 | Reinicio | La apariencia se lee al arrancar (`MainActivity`) de la misma clave que guarda el centro | Teléfono |
| 16 | Sin conexión | Nada de M9 usa la red | Por diseño |
| 17 | Accesibilidad (TalkBack, daltonismo) | `libraryCardsShowOnlyWhatIsChosen` (portada con nombre), `colorblindStatusesAreDistinct` | Automatizada / Teléfono |
| 18 | Rendimiento del lector | El lector no lee la apariencia salvo el tema | Suite completa (pruebas del lector) |
| 19 | Integridad de avisos | Ninguna opción toca avisos; suite de M8/M8.1 | Suite completa |
| 20 | Integridad de sincronización | Ninguna opción toca MyAnimeList; suite de M6 | Suite completa |
| — | Fichas: orden, plegadas, ocultas y recuperarlas | `fichaSectionsCanBeReorderedAndRecovered`, `oddValuesAreBroughtBackToSensibleOnes` | Modelo automatizado; la ficha con secciones plegadas u ocultas: Teléfono |
| — | Animaciones reducidas o sin decorativas | `animationsCanBeReducedOrRemoved` | Automatizada; aspecto: Teléfono |
