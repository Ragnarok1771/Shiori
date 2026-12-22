# Cierre de M6 — Compilaciones de comprobación y números de versión (estudio, §7)

**Estado: recomendación documentada; el sistema de publicación no se ha cambiado.** Cambiarlo ahora, en la misma
publicación que cierra M6, añadiría riesgo sin ninguna ventaja inmediata.

## Cómo funciona hoy

- `.github/workflows/android.yml` («Compilar APK») se ejecuta con cada push a **cualquier** rama.
- La versión sale del contador de ejecuciones de ese flujo: `versionCode = run_number` y
  `versionName = 1.0.run_number`.
- Solo en `main` (y con la firma configurada) se crea la Release que la app detecta como actualización.
- Por eso cada push a una rama de trabajo **gasta un número**: entre la v1.0.216 y la siguiente versión publicada,
  las ejecuciones 215, 217 y 218 fueron de la rama de trabajo. Las versiones publicadas no son consecutivas, aunque
  siempre van en aumento, que es lo que Android exige para actualizar.

## Qué no es un problema

- Los saltos de número no afectan a la instalación ni a la actualización: Android solo pide que `versionCode` crezca.
- La firma, el paquete y el nombre no dependen del número.

## Recomendación (para una fase futura, con autorización)

Separar la comprobación de la publicación **sin reiniciar el contador**:

1. Limitar `android.yml` a `branches: ["main"]` (más `workflow_dispatch`). El contador de un flujo es propio de ese
   flujo y no se reinicia, así que seguiría por donde va y solo avanzaría con publicaciones reales.
2. Crear un flujo nuevo, p. ej. `comprobar.yml`, para las demás ramas: pruebas, Lint, compilación release sin firmar
   y sonda en el emulador, con `versionName = 0.0.<run>-prueba` y sin Release. Su contador es independiente.
3. Mantener la sonda del emulador en los dos flujos.

Riesgos que habría que vigilar al hacerlo: duplicar pasos entre los dos flujos (mejor una acción compuesta común) y
no perder la sonda en `main`. Alternativa descartada: calcular la versión con `git rev-list --count`, porque los
commits de `main` se crean con `commit-tree` y el recuento quedaría por debajo de 216, lo que impediría actualizar.

Mientras no se cambie: los números de versión publicados seguirán teniendo huecos y la siguiente versión publicada
será la primera ejecución libre del contador (la v1.0.219 en este cierre, si no se cruza otra ejecución).
