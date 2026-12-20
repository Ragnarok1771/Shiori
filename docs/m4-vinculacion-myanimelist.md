# M4 — Investigación: obras que no se vinculaban solas con MyAnimeList

Caso de estudio: **El Nigromante Inigualable**, que la fuente de lectura identifica también como
**All Master Necromancer**. Se usa solo para investigar: la solución es general y no hay ninguna regla
escrita para esta obra.

## 1. Lo que dicen los catálogos públicos (consultado el 16-12-2026)

| Catálogo | Título principal | Otros títulos | Número de MyAnimeList | Estado de publicación |
|---|---|---|---|---|
| MangaDex | All-Master Necromancer | All-Master Necromancer, 올 마스터 네크로맨서, Absolute Necromancer, Ol Maseuteo Nek Romaenseo | 160118 | completed |
| MangaUpdates | All-Master Necromancer | Absolute Necromancer, All Master Necromancer, 올 마스터 네크로맨서, オールマスター・ネクロマンサー, 全能死靈術師… | — | «96 Chapters (Complete/Axed)» |

Ningún catálogo conoce el título en español «El Nigromante Inigualable». El único puente entre la obra de
la Biblioteca y su entrada de MyAnimeList es el nombre alternativo que da la propia fuente
(«All Master Necromancer»). No se consultó MyAnimeList desde aquí: su API necesita el Client ID de la app,
que solo existe como secreto de la compilación.

## 2. Cómo funcionaba hasta v1.0.150 (código de `MalSync.kt`)

`resolve()` es lo único que vincula solo, y se ejecuta:

- únicamente dentro de `syncAll()` y de `linkUnlinked()` (al importar), es decir, **solo con la cuenta
  conectada**;
- para una obra «no encontrada», **otra vez solo pasados 7 días** (`RETRY_NOT_FOUND_MS`), y no había
  ningún botón para forzarlo.

Con qué títulos busca:

1. El título de la Biblioteca, los alias que escribiste tú y `manga.altTitles` de la fuente.
2. En MangaDex, **una sola consulta** (`findOnMangaDexByTitle(titles, maxQueries = 1)`): la del título de la
   Biblioteca.
3. En MyAnimeList, **como mucho dos consultas** con los títulos en alfabeto latino, empezando por el de la
   Biblioteca.
4. Acepta el resultado solo si algún título coincide **exactamente** (sin mayúsculas, tildes ni signos).

## 3. Causa concreta

1. **Shiori tiraba los nombres alternativos de las extensiones.** Las extensiones (formato Tachiyomi) no
   tienen un campo de títulos alternativos: las webs los ponen dentro de la descripción («Nombres
   alternativos: …», «Alternative Name: …», «Otros nombres: …»). Al convertir la obra de la extensión
   (`SManga.toManga`), `altTitles` quedaba siempre vacío. Para esta obra, la lista de títulos era solo
   «El Nigromante Inigualable».
2. Con ese único título, MangaDex no encuentra nada (no conoce el título en español) y MyAnimeList tampoco.
   La obra queda «no encontrada» y no se vuelve a intentar en 7 días, ni aunque luego aparezcan títulos nuevos.
3. Sin la cuenta conectada no se intentaba nunca, aunque los datos públicos de MyAnimeList se pueden
   consultar con el Client ID de la app.

La comparación de títulos en sí no era el problema en este caso: «All Master Necromancer» y «All-Master
Necromancer» ya eran iguales para Shiori (se quitan guiones y espacios). Sí fallaba con diferencias de
orden de palabras, artículos o romanizaciones («Maou» / «Maō» / «Mao»), que se tratan en M4.

## 4. Qué cambia en M4 (resumen; detalle en `m4-novedades.md`)

- Los nombres alternativos de la descripción de la fuente se leen y se guardan como títulos de la obra (sin
  cambiar su nombre en la Biblioteca).
- La identificación usa todos los títulos conocidos (fuente activa, fuentes vinculadas, MangaDex,
  MangaUpdates, títulos guardados de MyAnimeList y tus alias), con consultas sin repetir las equivalentes.
- Cada candidato se verifica (formato, país, autores, año, secuela/remake) y recibe un nivel de confianza:
  vincular sola, pedir confirmación o dejar sin vincular.
- «Revisar vinculaciones con MyAnimeList» en Biblioteca (con la cuenta conectada) y «Volver a buscar
  coincidencias» en la ficha permiten volver a buscar sin esperar 7 días.
