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
