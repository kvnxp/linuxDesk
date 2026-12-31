# Por qué demora la compilación y cómo acelerar

Medido el 2026-12-31 en esta máquina (8 núcleos, carga media 13–28:
hay otros agentes/procesos compitiendo).

## Tiempos reales observados

| Build | Resultado | Tiempo |
|---|---|---|
| Incremental chico (purge2, 13:51) | OK | 1m 07s |
| Incremental chico (wizard, 13:59) | OK | 1m 32s |
| Frío tras `rm -rf app/build` (12:5x) | Fallo IR | 19m 31s |
| Frío (build_local release) | Fallo al final | 7m 28s |
| Sección Linux (14:19) | Daemon trabado >12 min sin escribir nada | matado a mano |
| Sección Linux (14:33) | en curso | >5 min en `compileDebugKotlin` |

## Causas, en orden de impacto

1. **Máquina compartida saturada.** Load average 13–28 sobre 8 núcleos.
   El compilador Kotlin usa todos los núcleos: con el doble de carga de
   procesos que cores, todo tarda ~2–3× y los timeouts internos del
   daemon se disparan. No es el proyecto: es contención. (Aislar
   `GRADLE_USER_HOME` evita daemons cruzados, no la falta de CPU.)
2. **Daemon Kotlin que se cuelga (“wedged”).** Dos veces hoy: proceso al
   550–630 % de CPU durante >12 min sin avanzar ni escribir outputs
   (PIDs 59004 y 47852, ambos de builds míos). Síntoma: el log queda
   fijo en `> Task :app:compileDebugKotlin`. Causa probable: presión de
   memoria/GC con la máquina saturada + compilación de archivos enormes.
   Solución práctica: matar **solo ese PID** y relanzar (probado: la
   siguiente corrida avanza). Regla en `docs/use-cases.md` B2.
3. **Archivos Kotlin gigantes.** `SessionActivity.kt` (9287 líneas) y
   `FrontEndActivity.kt` (4552) se compilan como unidad: tocar algo que
   referencian obliga a recompilarlos enteros, y el costo de Kotlin
   crece más que lineal con el tamaño del archivo (IR lowering ya
   explotó una vez en frío). `FrontEndActivity` además es **código
   muerto** (inalcanzable desde la portada): son ~4500 líneas compilando
   para nada en cada build en frío.
4. **Cambios en `strings.xml` recompilan casi todo.** Al cambiar recursos,
   se regenera `R` y Kotlin recompila cada archivo que referencia
   `R.string.*`: en esta base son cientos. Las rondas de strings (wizard,
   sección Linux) son las que más demoraron pese a cambios chicos.
5. **Limpieza que borra `app/build`** (2,4 GB): pierde incremental de
   Kotlin, caché de CMake (`.cxx`), assets preparados y el manifest.
   La siguiente compilación es fría sí o sí (~15–20 min). Ver B1/B5.
6. **APK de 227 MB**: `compressDebugAssets` + dex + zip mueven cientos
   de MB en cada build. La purga de assets (106→27 MB en linuxfs) ya
   ayudó; quedan `jniLibs` (55 MB, 39 de Syncthing) y 34 locales de
   strings (~18 MB de `res`) por delante.
7. **Sin kapt/KSP** (bien), pero `org.gradle.jvmargs=-Xmx4096m` con dos
   daemons (Gradle + Kotlin) en una máquina cargada invita al swapping.

## Mejoras concretas (ordenadas por retorno)

1. **Purga ronda 2 de código** (ya documentada en `docs/purge-analysis.md`):
   borrar `FrontEndActivity` + `stores/` + páginas de tienda, `glasses/`,
   `agent/`, `ports/`, `Hexen.kt`. Es el mayor recorte de compilación en
   frío y de superficie muerta. Requiere separar widgets compartidos de
   `ui/` antes de borrar el frontend.
2. **Recortar locales**: quedarse con `values` + `values-es` (34 carpetas
   hoy). Menos `aapt2`, menos `R` que recompilar, APK más chico.
3. **Dividir `SessionActivity.kt`** en archivos por responsabilidad
   (sesión, overlay, input, paneles) cuando se toque: archivos de
   <1500 líneas compilan incremental fino y rara vez se cuelgan.
4. **Batch de strings**: acumular cambios de `strings.xml` en una sola
   ronda en vez de uno por feature (cada ronda fuerza recompilación amplia).
5. **Nunca borrar `app/build` entero**; limpiar solo rutas puntuales.
   Si hay que limpiar por espacio, preservar `prepared-assets/` +
   `runtime-inputs.json` + `.cxx`.
6. **Watchdog de build local**: script corto que vigile el log; si
   `compileDebugKotlin` no avanza en 5 min y el daemon >500 % CPU,
   matar ese PID y reintentar una vez. (Manual por ahora, documentado en B2.)
7. **Bajar la presión de memoria del daemon Kotlin** en esta máquina:
   `kotlin.daemon.jvmargs=-Xmx2g` en `gradle.properties` local (no commitear
   si molesta en CI; CI tiene máquinas limpias).
8. **Compilar en las horas de menos carga** cuando sea frío inevitable, o
   aceptar el incremental de 1–2 min: el flujo normal ya es rápido si no
   se toca `SessionActivity` ni `strings.xml` global.
