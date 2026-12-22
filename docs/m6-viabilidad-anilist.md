# M6-0 — Viabilidad de AniList y condiciones de uso

**Fecha de la revisión:** 22 de diciembre de 2026.
**Fuente:** documentación oficial de AniList (https://docs.anilist.co/guide/terms-of-use y https://docs.anilist.co/).
El dominio de la documentación no resolvía desde el entorno de trabajo. Se leyó su origen público, el repositorio
oficial `AniList/docs` de GitHub (último cambio el 14 de diciembre de 2026, commit `9054fce`). Es el mismo texto que
publica docs.anilist.co.
No se envió ninguna petición a la API de AniList, no se creó ninguna aplicación ni cuenta y no se aceptó nada en
nombre del usuario.

## Conclusión

**La integración de AniList no es viable con las condiciones actuales.**

- No se ha construido ninguna integración operativa: ni conexión de cuenta, ni sincronización, ni consultas a su API.
- Lo independiente de AniList sí está hecho:
  - la corrección de la búsqueda manual de MyAnimeList (M6-1);
  - la aclaración de «Descubrimiento inteligente»;
  - la tabla de estados de este documento.
- **Decisión del usuario («Cierre de M6»): alternativa A, sin AniList.** M6 — Evaluación de viabilidad completada.
  Integración de AniList descartada por las condiciones actuales del proveedor. No se envía el borrador, no se usa
  ningún intermediario ni otro proveedor, y solo se reconsidera con una nueva petición expresa si las condiciones
  cambian.

## Las condiciones, tal como están (texto literal)

> 1. Free for non-commercial usage.
> 2. Using the AniList API as a backup or data storage service is strictly prohibited.
> 3. **Hoarding** or mass collection of data from the AniList API is strictly prohibited.
> 4. Applications or services must comply with our naming guidelines.
> 5. Use of the AniList API within competing, non-complementary services of the same nature is prohibited. This
>    includes, but is not limited to, anime and manga list or tracker services. The restriction applies to all data
>    provided through the API, including both user data and media data.

Hasta el 17 de agosto de 2026 la cláusula 5 terminaba así:

> Competing services may be authorized on request if they provide significant sustained integration/syncing with
> the AniList API and AniList user accounts.

Ese día AniList quitó esa frase (commit `03281c0`, «Update wording of competing services terms»). El mensaje del
cambio dice:

> Please stop emailing me. No you can't use the API.

Desde entonces:

- ya no existe la vía de pedir autorización;
- la prohibición abarca también los datos públicos de obras («media data»), no solo los de las cuentas.

## Por qué afecta a Shiori

Lo que dice la cláusula 5, en sencillo: no se puede usar la API en «servicios de listas o seguimiento de anime y
manga» que compitan con AniList.

Shiori es una app de lectura, pero también es un servicio de seguimiento:

- biblioteca con estados (Leyendo, Plan para leer, Completado, Pausado, Abandonado);
- capítulos leídos e historial;
- valoraciones y reseñas;
- estadísticas y colecciones;
- sincronización con MyAnimeList.

**A favor de llamarla «complementaria»:** su función principal es leer; la lista sería un accesorio de la lectura.
Además, la integración sincronizaría con las cuentas de AniList en lugar de sustituirlas.

**En contra (lo que pesa más):**

- El texto pone como ejemplo justo las «list or tracker services», sin excepción para lectores.
- La frase que permitía autorizar a quien sincroniza con cuentas de AniList se eliminó a propósito. Esa era
  exactamente la vía que habría encajado con Shiori.
- La restricción alcanza también los datos públicos, así que tampoco cabe una versión «solo metadatos».
- El propio autor del cambio pide que no se le escriba para pedir permiso.

No hay otra cláusula ni otra página oficial que permita una excepción. Usar intermediarios, otros servicios que
reexpongan los datos de AniList, o cualquier mecanismo para eludir estas condiciones queda descartado, como pediste.

## Datos técnicos revisados (para cuando cambien las condiciones)

Se apuntan para no tener que rehacer la revisión. No se ha programado nada de esto.

- **Autorización:** OAuth 2.0.
  - Para apps móviles la documentación recomienda el flujo «Implicit», solo con el identificador de cliente:
    `https://anilist.co/api/v2/oauth/authorize?client_id=…&response_type=token`. El token llega en el fragmento de
    la dirección de vuelta, que puede ser un esquema propio (como el `shiori://mal-callback` de MyAnimeList).
  - No hay secreto de cliente en el APK.
  - No hay permisos parciales («scopes»).
  - Los tokens duran 1 año y no hay renovación: se vuelve a conectar.
- **Aplicación:**
  - Se crea en anilist.co/settings/developer, con nombre y dirección de vuelta.
  - No se puede borrar después.
  - Si el nombre incluye «AniList», debe añadir «UNOFFICIAL» o «for AniList».
- **Límites:**
  - Normalmente 90 peticiones por minuto; ahora, en estado «degradado», 30.
  - Avisan con las cabeceras `X-RateLimit-Limit` y `X-RateLimit-Remaining`.
  - Al pasarse, error 429 con `Retry-After` y un minuto de espera.
  - Hay un límite de ráfagas, y bloqueo automático a quien ignore los 429.
  - No se conceden aumentos.
- **Otros:**
  - La API puede estar desactivada (error 403).
  - Las obras para adultos se marcan con `isAdult`; «Ecchi» no cuenta como adulto.
- **Uso comercial:** gratis por debajo de 150 dólares de ingresos al mes. Shiori no tiene ingresos, así que esto no
  es el obstáculo.

## Preparación reutilizable: correspondencia de estados

Sirve para MyAnimeList hoy y para cualquier servicio futuro. La columna de AniList usa sus valores oficiales
(`MediaListStatus`).

| Shiori | MyAnimeList | AniList |
|---|---|---|
| Leyendo | `reading` | `CURRENT` |
| Plan para leer | `plan_to_read` | `PLANNING` |
| Completado | `completed` | `COMPLETED` |
| Pausado | `on_hold` | `PAUSED` |
| Abandonado | `dropped` | `DROPPED` |
| (sin equivalente: Shiori no tiene estado de relectura y no lo envía) | (`is_rereading`, no se usa) | `REPEATING` (no se usaría) |

Reglas que ya cumple la sincronización con MyAnimeList y que valdrían igual para otro servicio:

- Nunca se baja el progreso local sin una regla explícita.
- No se vuelve a añadir lo que quitaste de tu lista.
- Una vinculación rechazada no se envía.
- No se borra nada remoto sin confirmación.
- Las valoraciones externas no se tocan solas.

## Alternativas (decidido: la 1)

1. **Sin AniList (recomendada y elegida).**
   - Shiori sigue con MyAnimeList, MangaDex y MangaUpdates, que ya funcionan sin AniList.
   - Las pantallas no muestran ningún botón de AniList.
   - Este documento queda como constancia por si AniList cambia sus condiciones.
2. **Solo datos públicos de AniList (portadas, fechas, nombres).** No es una salida: desde agosto de 2026 la
   cláusula 5 prohíbe también esos datos en apps de seguimiento.
3. **Integrarla igualmente.** No recomendada: incumpliría las condiciones. La aplicación podría bloquearse en
   cualquier momento, y Shiori quedaría con una función que deja de funcionar.
4. **Escribir a AniList de todos modos.** Posible, pero sus condiciones ya no lo prevén y el autor pide expresamente
   que no se le escriba. Si aun así lo quieres, abajo tienes un borrador. Lo enviarías tú, desde tu cuenta, si
   decides hacerlo. Hasta tener una respuesta afirmativa por escrito no se construye nada.

Otro servicio de seguimiento sería una fase distinta. Necesitaría su propia revisión de condiciones y no serviría
para esquivar las de AniList.

### Borrador opcional (en inglés), descartado con la alternativa A (se conserva solo como constancia)

> **Subject:** Question about API terms for a non-commercial reader app
>
> Hello,
>
> I maintain Shiori, a free, non-commercial, open-source Android manga reader. It has no ads, no servers and no
> revenue. Its main purpose is reading. It also keeps a personal reading list on the device and can optionally
> sync it with MyAnimeList.
>
> I have read your updated terms (clause 5, August 2026) and understand that list or tracker services may not use
> the API. Before deciding not to build anything, I would like to confirm one point. Would an optional
> "Connect with AniList" feature in a reader app count as a competing service? With it, users would update their
> own AniList list from what they read. It would use the implicit grant and stay within your rate limits.
>
> If the answer is no, I fully respect it and will not integrate the API.
>
> Thank you for your time.

## Qué queda en la app

- Ningún código de AniList: ni pantallas, ni ajustes, ni consultas, ni tokens.
- Los textos de la app, los tutoriales y `docs/usuario/limitaciones.md` dicen ahora que AniList no se consulta ni se
  puede conectar porque sus condiciones no lo permiten en apps de seguimiento. Antes decían «exigen autorización»,
  que ya no es exacto.
- El origen «AniList» del calendario y de los identificadores existe solo para leer datos antiguos o importados. No
  hace ninguna consulta.
