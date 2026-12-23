# Compilar Shiori desde el código

## Compilar

Requiere JDK 21 y el SDK de Android (plataforma 37.1).

```bash
./gradlew assembleRelease          # APK en app/build/outputs/apk/release/
./gradlew testDebugUnitTest        # pruebas
./gradlew testDebugUnitTest -DliveTests=true   # incluye una prueba contra la API real de MangaDex
```

Un APK compilado por tu cuenta no lleva la firma de Shiori: no se puede instalar encima de la versión
publicada (Android lo rechaza) y no recibe sus actualizaciones.

## Versiones

- La versión pública (la que ve la gente: 1.1.0, 1.1.1, 1.2.0…) está en `version.properties`.
- El número interno de Android (`versionCode`) es el número de compilación de GitHub Actions: siempre crece.
- Cada push compila y pasa las pruebas, pero **no publica**: esas compilaciones se llaman `<versión>-dev.<n>`.
- Una versión estable solo sale a mano: Actions → «Compilar APK» → Run workflow en `main` con «Publicar»
  marcado. La etiqueta es `v<versión>-build<n>` (el actualizador de la app lee el último número, también en
  las versiones 1.0.x) y las notas salen de `.github/release/notas.md`. Si ese nombre ya se usó, no publica.
- Tras comprobar la nueva, Actions → «Limpiar versiones» deja pública solo la última; las demás pasan a
  borrador (no se borra nada).

Para firmar y publicar hacen falta los secretos del repositorio (`KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`,
`SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`). Con `MAL_CLIENT_ID` (app registrada en MyAnimeList, tipo
"Android", redirección `shiori://mal-callback`) se activa la conexión con MyAnimeList; sin él, Ajustes lo indica.
Después de compilar, otro trabajo instala el APK en un emulador y ejecuta una extensión de prueba («sonda»).

## Tutoriales y documentación

Cada cambio visible actualiza su tema en `app/src/main/java/com/mangamanhwa/app/data/tutorials/Tutorials.kt`,
el índice `docs/usuario/tutoriales.md`, el manual de `docs/usuario/`, el README y las capturas. Un rediseño
sube la `revision` del tema y lo explica en `changes`. `TutorialsTest` comprueba el contenido, las capturas,
los accesos, la búsqueda, el progreso, que el índice coincide con la app y que los nombres citados entre
«comillas» existen en la app.
