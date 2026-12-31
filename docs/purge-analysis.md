# Análisis de purga: qué demora la compilación y qué sobra para un Linux mínimo

Fecha: 2026-12-31. Medido sobre la base 0.9.1 ya limitada a desktop
(pantalla inicial `DesktopOnlyActivity`, sin frontend alcanzable).

## Qué demora la compilación (de mayor a menor)

1. **`compileDebugKotlin` en frío** — el cuello de botella con diferencia.
   1170 archivos Kotlin/Java, ~20k líneas solo en el paquete raíz.
   En incremental son segundos; en frío (sin `app/build`) tomamos
   **15–19 min** en esta máquina compartida (y un daemon trabado llegó a
   quemar >20 min al 500 %+ sin avanzar: ver `docs/use-cases.md` B2).
   Los archivos más pesados de compilar:
   `SessionActivity.kt` (9287 líneas, **se queda**: es la sesión desktop),
   `FrontEndActivity.kt` (4552, **no se usa**: solo lo alcanzaba el launcher viejo),
   `DriverMenus.kt` (945, se usa en Configuración).
2. **`tools/build_local.sh`** (preparación de componentes runtime) — ~7–8 min:
   compila pulseaudio/proot/gamescope/virgl y el binario Go de Syncthing
   (39 MB). Solo hace falta correrlo una vez por cambio de esos componentes;
   el resultado vive en `app/build/prepared-assets/` + `jniLibs/`.
3. **Empaquetado del APK** — el APK debug pesa ~226 MB: copia/merge de
   assets (106 MB en `assets/linuxfs` + 32 MB en `assets/hybris`),
   `jniLibs` (55 MB), dex y strip de símbolos. Cada MB de asset de más es
   tiempo de zip/IO en cada build.
4. Tests (no corren en `assembleDebug`; en CI sí: `unit-tests.yml`).

Conclusión: para compilar rápido importan (a) menos Kotlin que compilar
y (b) menos assets que empaquetar. Abajo, candidatos medidos.

## Candidatos a purgar — assets dentro del APK (~160 MB de assets + 55 MB de .so)

| Ruta | Tamaño | Qué es | Veredicto |
|---|---|---|---|
| `assets/linuxfs/usr/local/lib/droiddeck-xbox` | 49 MB | Backend Xbox (xCloud) | **Fuera**: ya ni se construye en CI; sigue en el árbol fuente y se empaqueta igual |
| `jniLibs/libsyncthingnative.so` (+ `tools/syncthing`) | 39 MB | Sincronización Syncthing (saves entre dispositivos) | **Decisión**: es la función Sync; quitarla ahorra 39 MB de APK y minutos de build Go. Si no se usa Sync, fuera |
| `assets/hybris` | 32 MB | libhybris (puente HAL Android↔Mesa) | **Queda**: gráficos del escritorio en muchos dispositivos |
| `assets/linuxfs/usr/local/lib/droiddeck-vr` | 11 MB | VR | **Fuera** |
| `assets/linuxfs/usr/local/lib/droiddeck-comet` | 11 MB | GOG Galaxy (`GalaxyCommunication.exe`) | **Fuera** |
| `libdroiddeck_tegra_*.so`, `libvirgl_render_server.so` | ~9 MB | VirGL/EGL para Tegra | Queda solo si se apunta a Tegra; si no, fuera |
| `assets/linuxfs/usr/local/lib/droiddeck-msitools` | 4,6 MB | 7z/cabextract para instaladores Windows (Proton) | **Fuera** |
| `assets/linuxfs/usr/local/lib/mangoapp` | 4,1 MB | Overlay estilo MangoHud de Steam | Revisable: el HUD de sesión desktop puede prescindir; confirmar antes de quitar |
| `assets/steam-startup` | 2,3 MB | Boot movies de Steam | **Fuera** (la opción de boot movie es solo-Steam) |
| `assets/droiddeck-esync` | 2,2 MB | esync (Wine/Proton) | **Fuera** |
| `assets/desktop-removal` | 4,6 MB | Inventario para desinstalar el escritorio | Queda si se quiere “desinstalar escritorio”; si no, fuera con esa función |
| `assets/linuxfs/x86_64`, `linuxfs/i386` | 2,8 MB | Librerías x86 para FEX/Proton | **Fuera** (sin FEX ni Proton no se usan) |
| `assets/xcloud` | 60 KB | xCloud | Fuera (residual) |

## Candidatos a purgar — código Kotlin/Java (tiempo de compilación)

| Ruta | Tamaño | Qué es | Veredicto |
|---|---|---|---|
| `FrontEndActivity.kt` (4552 líneas) + `frontend/` + páginas de tiendas/biblioteca en `ui/` | ~1 MB+ fuente | UI completa de Steam/tiendas/library: inalcanzable desde la pantalla inicial nueva | **Fuera con cirugía**: es el mayor ahorro de compilación, pero `SessionActivity` y la pantalla de Configuración reutilizan widgets de `ui/` (`ModeSheetRows`, `PerformancePage` ya no, filas de ajustes). Hay que separar widgets compartidos de pantallas de tienda. No es un borrado de un archivo |
| `stores/` | 2,2 MB | Descarga/instalación Steam/GOG/Epic/Xbox | **Fuera** (con el frontend; el motor Rust de stores ya se saltea con `-PskipRust=true`) |
| `glasses/` | 444 KB | Gafas XR/VR | **Fuera** |
| `agent/` | 344 KB | Agente in-app de laboratorio (`dd-lab-build`) | Fuera si no se usa en el teléfono; es herramienta de desarrollo |
| `Hexen.kt` | 557 líneas | Port del juego Hexen (easter egg) | **Fuera** |
| `ports/` | 152 KB | Gestión de ports de juegos | Fuera |
| `PairingGuideActivity.kt`, `HomeWidgets.kt` | ~700 líneas | Widgets/guía de la home del frontend | Fuera con el frontend |
| `hud/` | 260 KB | HUD de sesión (stats sobre el juego/escritorio) | Revisable: la sesión desktop lo usa; se puede dejar mínimo u ocultar |

## Herramientas de build (`tools/`) que ya no hacen falta

- `tools/epic-launcher`, `tools/rockstar-launcher`, `tools/ubisoft-launcher`:
  ya no se compilan en CI (pasos quitados de `build.yml`); borrar fuentes ahorra poco tiempo local pero limpia el repo.
- `tools/packs` (add-on packs de emuladores): el build aún los genera; si no se
  publican ni se descargan desde LinuxDesk, fuera.
- `tools/fex*` / FEX: sin Steam no hace falta.
- `tools/syncthing`: solo si se conserva Sync (ver arriba).

## Mínimo viable para que funcione el Linux de escritorio

**Código:** `DesktopOnlyActivity`, `SessionActivity`, `session/`, `runtime/`,
`wayland/`, `gpu/`, `input/`, `core/`, `files/` (visor/recuperación),
`sync/` solo si se conserva Syncthing, y de `ui/` únicamente los widgets de
ajustes que usan la pantalla de Configuración y el cajón de sesión.
**Assets:** `linuxfs/usr/local/lib` núcleo (`droiddeck`, `vkbridge`,
`droiddeck-snapshot`, `droiddeck-mali`, `droiddeck-pipewire.tzst`,
`droiddeck-ime`, `gpuload`), `hybris`, `venus`, `directaudio`,
`pulseaudio.tzst`, `graphics_driver`.
**Nativos:** proot + loader, pulseaudio, virglrenderer/epoxy (según GPU),
wayland/gpuload según sesión. Sin syncthing: −39 MB y −minutos de build Go.

## Orden de purga recomendado (riesgo creciente)

1. **Assets seguros** (sin tocar código): xbox, vr, comet, msitools,
   steam-startup, esync, x86_64/i386, xcloud. Verificar que el instalador
   del runtime no los espere (el overlay `linuxfs` se copia tal cual;
   `stageRuntimeAssets` no los referencia salvo el inventario de remoción).
2. **jniLibs Syncthing** (+ `tools/syncthing`, `sync/`): solo si se decide
   no tener Sync. Revisar referencias desde Configuración/Sync.
3. **Código inalcanzable**: `glasses/`, `Hexen.kt`, `ports/`, `agent/`
   (si no se usa), y por último la cirugía del frontend (`FrontEndActivity`,
   `stores/`, páginas de tienda en `ui/`) separando widgets compartidos.
4. Re-medir: tiempo de `compileDebugKotlin` en frío y tamaño del APK antes/después.

## Segunda ronda (medido 2026-12-31)

Ya purgado en la primera ronda: assets Xbox/Comet/VR/msitools/esync/FEX-x86/
steam-startup/xcloud (−89 MB en `assets/linuxfs`: 106 MB → 27 MB).

### Recursos y strings

- `res/values/strings.xml`: 5552 líneas (+5422 en `values-es`). Hay
  **decenas de locales** de ~600 KB cada uno (hi, th, el, bg, ru, uk, ar, ja…):
  son varios MB de APK y tiempo de `aapt`/link, y la gran mayoría de strings
  son de features que LinuxDesk no muestra (tiendas, VR, Proton).
  **Propuesta**: quedarse con `values` + `values-es`, borrar el resto
  (`values-*/strings.xml`) y luego purgar strings sin referencias
  (con control de lint `UnusedResources` como red de seguridad).

### Auto-actualización — corregir antes de distribuir

- `update/AppUpdates.kt` lee el catálogo de CI desde
  `raw.githubusercontent.com/$CI_REPO/$UPDATE_CATALOG_BRANCH/catalog.json`
  (repo de DroidDeck). Tal cual está, LinuxDesk se ofrecería actualizarse…
  ¡a builds de DroidDeck! **Hay que quitar el chequeo de updates o
  re-apuntarlo a un catálogo propio.** Prioridad alta, aunque hoy la UI que
  lo muestra es el frontend inalcanzable.

### VR / XR (cirugía media)

- Módulo Gradle `:xr-core` (`settings.gradle` lo incluye siempre;
  `app/build.gradle` depende de él), `cpp/questxr` y `cpp/viture` en CMake,
  paquete Kotlin `glasses/`, headers `headpose_shm.h`/`spatialpose_shm.h`
  en `waylandcomp`, y el pack `tracking` (OpenCV/MediaPipe de las
  **LIBS empaquetadas**: hand-tracking para VR).
  Quitarlo = sacar el include/deps y las referencias desde `SessionActivity`.

### `tools/` que aún sobran

| Ruta | Tamaño | Veredicto |
|---|---|---|
| `tools/fex` | 1,1 MB | FEX (emulación x86/Steam): fuera |
| `tools/dxvk` | 188 KB | DXVK para Proton: fuera (quitar también de `SOURCE_PATHS`) |
| `tools/xcloud-player` | 200 KB | xCloud: fuera |
| `tools/bionic-runtime` | 960 KB | Pack Bionic: fuera (ya sin workflow) |
| `tools/packs` | 3,9 MB | Add-on packs (emuladores): el build aún los genera a `app/build/packs`; fuera junto con ese paso |
| `tools/components/prepare.py` | 156 KB | Recetas de packs Xbox/Comet/Butler/Epic/Rockstar/Ubisoft/DiRT/Machlator/Tegra: el job `components` de CI aún los compila aunque el manifiesto ya no los exige; recortar recetas = menos minutos de CI |
| `tools/syncthing` | 30 MB | Solo si se conserva Sync (ver abajo) |

### `jniLibs` (55 MB en total)

- `libsyncthingnative.so` (39 MB): la decisión Sync sigue pendiente.
  Quitarla exige sacar `sync/` y la pestaña/paneles de sincronización.
- Tegra (`libdroiddeck_tegra_*.so`, ~9 MB con virgl server): solo si no se
  apunta a dispositivos Tegra. Ojo: `runtime_inputs` marca las tres como
  opcionales (si existe una, deben existir las tres).
- El resto (proot, pulseaudio, virglrenderer, epoxy, sndfile) es núcleo.

### Nativo (`cpp/`)

- `cpp/framegen` (1,3 MB): LSFG/frame-gen de juegos. La configuración de
  sesión lo expone; en escritorio puro sobra, pero quitarlo toca ajustes
  de sesión. Decisión menor.
- `cpp/shaders` (1,6 MB): filtros de escalado de sesión. **Queda**.
- `cpp/questxr`, `cpp/viture`: fuera con VR (arriba).

### Dentro de `SessionActivity` (9287 líneas, tercera ronda)

Es el archivo más grande y mezcla la sesión de escritorio con paneles
heredados del Gaming Mode: overlay estilo Steam, Decky/plugins,
Remote Play, logros, capturas. Recortarlo es la mayor ganancia de
compilación que queda, pero es cirugía fina (el cajón de sesión del
escritorio comparte código con esos paneles). Hacerlo por pasos,
compilando entre cada uno, nunca en un solo borrado.

### Menores

- `artwork/` (banners SVG del README original): fuera, el README ya no
  lleva imágenes.
- `external/MaliBridge` (28 MB vendorizado): solo hace falta en dispositivos
  Mali; se puede dejar (fuente) — no va en el APK, no cuesta tiempo de build.
- `docs/` upstream (guías de dispositivos, previews): no cuesta build; queda
  como referencia o se poda al final.
