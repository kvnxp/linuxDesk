# Casos de uso y puntos donde la app/build se puede quedar atascada

Documento vivo: cada vez que algo parezca “congelado”, anotar el caso aquí con
fecha y qué se hizo. Objetivo: que ningún atasco vuelva a pasar sin diagnóstico.

## App (en el teléfono)

| # | Caso de uso | Detonador | Síntoma | Estado hoy | Mejora propuesta |
|---|---|---|---|---|---|
| A1 | Primera instalación: descargar runtime + escritorio (~1 + ~973 MB) | Sin Wi-Fi, red inestable, portal cautivo | La descarga no avanza o muere; en el primer test real el teléfono no tenía Wi-Fi | La descarga **reanuda** (HTTP Range, maneja 416) si se reintenta; solo muestra error al final | Detectar “sin red” antes de empezar y decirlo en pantalla; reintento automático con backoff en vez de devolver error |
| A2 | Verificar SHA-256 del paquete (~1 GB) | Siempre, tras descargar | Pantalla en «Verificando» sin % ni movimiento: parece congelada minutos | Indeterminado (`-1`) en `DesktopCatalog.install` | Reportar % por bloques leídos (el hash se calcula leyendo el archivo: es trivial medir progreso) |
| A3 | Descomprimir (~4,6 GB, decenas de miles de archivos) | Siempre; peor en almacenamiento lento (medido: 0,2–2,6 MB/s, CPU ~2 %: manda el disco, no la CPU) | «Descomprimiendo» fijo sin %: el usuario cree que colgó y cancela/mata la app a mitad | Indeterminado (`-1`) en `LinuxRuntimeInstaller.extract`; hay journal + staging y marcador al final, reintentar es seguro | **Prioridad 1**: progreso real por entrada del tar (índice/total o bytes escritos/total) y texto “llevando X de Y MB”; no cancelar el proceso sin confirmar porque el staging protege el estado |
| A4 | Usuario cancela a mitad (botón B / matar app) | Percepción de atasco (A2/A3) | Queda descarga parcial o extracción a medias en staging | Reanudable: la descarga se reanuda; el marcador `.droiddeck-pkg-*` solo se escribe al terminar; hay journal | Confirmar cancelación larga y explicar “puedes seguir después, no se pierde lo descargado” |
| A5 | Sin espacio (ENOSPC) durante extracción | Teléfono casi lleno | Falla a mitad; error genérico de extracción | `extract` devuelve false ⇒ `deskpkg_extract_failed` | Pre-chequeo de espacio libre ≥ tamaño descomprimido estimado antes de empezar; mensaje específico “te faltan X GB” |
| A6 | Arranque de sesión KDE no aparece | Driver GPU/compositor falla al primer arranque (p. ej. conflicto de render por software, driver marcado sin aplicar) | Pantalla de «Iniciando el escritorio» que no termina | Hay watchdog parcial del host (`SessionService`: “host watchdog did not become ready”), pero la etapa visible puede quedarse minutos sin error claro | Timeout visible por etapa con botón “ver motivo” (últimas líneas del log de sesión) y salida al menú; nunca dejar una etapa sin explicación >60 s |
| A7 | Instalar paquete con una sesión en curso | Usuario abre la app mientras KDE corre | Guardia correcta: `LinuxRuntimeInstaller.isBusy()` bloquea el doble install | Ya mitigado en la pantalla inicial | — |
| A8 | Sistema mata el proceso a mitad (batería/thermal) | Instalación larga + ahorro de batería | Al reabrir, continúa desde staging/descarga parcial | Marcadores y reanudación lo cubren | Pedir ignorar optimización de batería en primera instalación (como hacen los instaladores largos) — solo si el SO lo permite con diálogo del sistema |

## Build (en la máquina de desarrollo)

| # | Caso | Detonador | Síntoma | Estado hoy / lección | Regla propuesta |
|---|---|---|---|---|---|
| B1 | Borrado de `app/build` (git clean, limpieza) | `rm -rf app/build` | `verifyRuntimeInputs` falla: “Runtime inputs have not been prepared” aunque los `.so` sigan en `jniLibs` | La marca de preparación vive en `app/build/runtime-inputs.json` y los assets preparados en `app/build/prepared-assets/` | **Nunca borrar `app/build` entero al limpiar**: usar el escape `-PallowStaleRuntime=true` solo compila, no prepara; lo correcto es no tocar `app/build/prepared-assets` ni el manifest, o re-correr `tools/build_local.sh` asumiendo ~8 min |
| B2 | Daemon Kotlin trabado en máquina compartida | Varios agentes compilando a la vez con el mismo `GRADLE_USER_HOME` | Compilador al 500 %+ de CPU por >20 min sin avanzar; termina en `BackendException: IR lowering` o no termina | Pasó el 2026-12-31: daemon compartido wedged tras un error IR en frío | Compilar con Gradle home propio: `GRADLE_USER_HOME=/tmp/dd-gradle GRADLE_RO_DEP_CACHE=$HOME/.gradle/caches ./gradlew ...`; si un `compile*Kotlin` pasa de ~5 min sin escribir outputs, reiniciar solo el daemon propio |
| B3 | Pérdida de submodules al perder `.git` | Se borra `.git` (pasó el 2026-12-31) | Los gitdirs de submódulos (`/.git/modules/...`) desaparecen; builds anidados (syncthing) quedan con gitfiles rotos | Resuelto vendorizando submódulos dentro del repo (MaliBridge, syncthing-android), sin `.gitmodules` | En LinuxDesk ya no hay submódulos: el riesgo queda cerrado. Si se reintroduce uno, clonar con `--recursive` y commitear el gitlink |
| B4 | `build_local.sh` largo y frágil al final | Genera componentes nativos + compila release para verificar | 7–8 min; el paso final de Gradle puede fallar aunque la preparación quedó bien (el manifest ya existe) | Verificar con `python3 tools/release/runtime_inputs.py verify --allow-stale-sources` antes de culpar a la preparación | Tratar “manifest verificado OK” como éxito de preparación aunque el Gradle final falle; correr el Gradle final aparte solo cuando se necesite el artefacto |
| B5 | Limpieza con `git clean -fdx` | Limpieza “a fondo” | Borra también lo ignorado: `.signing.env`, preparados, `.cxx` nativo… | `.signing.env` está en `.gitignore` pero `clean -x` lo borra igual | Prohibido `git clean -x` en este repo; limpiar solo rutas concretas (`app/build/generated`, artefactos puntuales) |
| B6 | Reloj/daemon compartido | Otros agentes en la misma máquina | Builds lentísimos sin causa visible en el log | Ver B2: aislar `GRADLE_USER_HOME` por tarea cuando hay contención | — |

## Reglas rápidas (resumen)

1. Si una pantalla lleva >60 s sin cambiar texto ni %, **no** asumir cuelgue:
   las etapas VERIFYING y EXTRACTING hoy son indeterminadas por diseño (A2/A3).
2. Antes de matar nada, mirar señal de vida: tamaño de la carpeta destino
   creciendo (`files/linuxfs`), logcat `LinuxRuntimeInstaller`, o % de descarga.
3. Al limpiar el repo: jamás `rm -rf app/build` entero ni `git clean -x`;
   la preparación vive ahí (B1/B5).
4. Compilaciones en máquina compartida: Gradle home propio (B2).

## Registro

- 2026-12-31 — Creación del documento tras: atasco aparente en
  «Descomprimiendo» (A3, medido en Honor real), daemon Kotlin trabado (B2),
  pérdida de `.git` y submódulos (B3), borrado accidental de preparados (B1).

## Wizard de instalación (portada por estado)

La portada muestra el estado de **Linux** y del **escritorio KDE** por
separado y el botón primario cambia según el estado. Si falta algo, abre el
wizard en vez de instalar a ciegas:

| Caso | Estado detectado | Flujo |
|---|---|---|
| Nada instalado | runtime ✗, escritorio ✗ | Portada: “Instalar Linux + escritorio” → wizard: pre-chequeo (red validada, espacio ≥ descargas + 4 GB) → descarga/verificación/extracción del runtime → ídem escritorio → “Abrir escritorio” |
| Solo runtime | runtime ✓, escritorio ✗ | Portada: “Instalar escritorio” → wizard salta el paso de runtime |
| Instalación interrumpida | marcador/journal sin completar | Portada: “Continuar instalación” (la descarga se reanuda por Range; la extracción reinicia desde staging) |
| Todo instalado | ✓ / ✓ | Portada: “Abrir escritorio” directo a la sesión |
| Sin red al abrir el wizard | chequeo `VALIDATED` falso | Botón Instalar deshabilitado con el motivo visible; no se gasta tiempo en descargas que morirán |
| Sin espacio | libre < descargas + 4 GB | Ídem, mostrando GB libres y necesarios |
| Catálogo no responde | `fetchRelease()` null | Error visible en el pre-chequeo; Reintentar re-chequea |
| Cancelar (solo escritorio) | botón Cancelar con token (desconecta HTTP/Range) | Vuelve al paso de instalación con nota “nada se perdió”; el runtime no es cancelable en curso (su `install()` no acepta token): se muestra la nota de reanudación |
| Progreso | descarga % (fracción del Downloader), verificación % (hash con reporte por MB), extracción % (**nuevo**: bytes del `.tzst` consumidos/archivo, tope 99 hasta cerrar) | Barra lineal determinada cuando hay %; indeterminada solo en etapas sin medida |
| Proceso muerto a mitad | el SO mata la app | Al volver, el estado se recalcula (`isInstalled`/`desktopInstalled`/journal) y el wizard continúa desde la descarga parcial |

Notas de implementación: el `%` de instalación antes se descartaba en la
portada (solo se usaba el texto de etapa); la extracción reportaba `-1`
siempre. Ambos quedaron corregidos al crear el wizard.
