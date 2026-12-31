# Qué pesa en el APK y qué se puede quitar (análisis 2026-12-31)

APK debug actual: **213 MB** (369 MB sin comprimir). Medido con `zipfile`
sobre `app-debug.apk`, tamaños sin comprimir.

## Desglose

| Grupo | Sin comprimir | % | Qué es |
|---|---:|---:|---|
| dex (7 archivos) | 120 MB | 33 % | Todo el código Kotlin/Java, **sin R8** en debug |
| assets/packs | 91 MB | 25 % | Packs instalables empaquetados (ver detalle) |
| assets/linuxfs | 54 MB | 15 % | Overlay del guest: mesa, gamescope, mangoapp… |
| libsyncthingnative.so | 37 MB | 10 % | Syncthing (sincronización) |
| assets/graphics_driver | 12 MB | 3 % | Drivers GPU alternativos (AdrenoTools/Turnip) |
| libjingle_peerconnection | 11 MB | 3 % | WebRTC (pantalla remota) |
| libvkbridge (jni+server) | 11 MB | 3 % | Puente Venus/Hybris para Mali |
| assets/desktop-removal | 5 MB | 1 % | Listas gz para quitar el escritorio |
| libdroiddeckwayland | 4 MB | 1 % | Compositor host (necesario) |
| virgl + virgl_server | 5 MB | 1 % | Render VirGL |
| resources.arsc | 3,5 MB | 1 % | Recursos (ya solo EN+ES tras la última purga) |
| venus, openxr, libc++… | ~5 MB | 1 % | Varios |

Detalle de `assets/packs` (91 MB, casi todo incompresible `.tar.zst`):

| Pack | Tamaño | Para qué | ¿LinuxDesk lo necesita? |
|---|---:|---|---|
| powervr | 33 MB | Driver PowerVR (glibc bridge) | Solo equipos PowerVR (raros) |
| tracking | 26 MB | Tracking VR | No (sin VR) |
| xbox | 13 MB | Mando Xbox inalámbrico | No en escritorio |
| butler | 8 MB | Cliente itch.io (tiendas) | No (sin tiendas) |
| machlator | 7 MB | Emulador | No |
| comet | 4 MB | VR (Comet) | No |
| proot | ~1 MB | **proot (necesario)** | Sí |
| directaudio | ~1 MB | **Audio (necesario)** | Sí |

## Quitas ordenadas por impacto (bytes del APK)

1. **Packs no usados fuera del APK** (−87 MB): sacar powervr, tracking,
   xbox, butler, machlator y comet de `assets/packs`. Opción conservadora:
   convertirlos en packs **descargables** como proot/directaudio
   (`AddonPack` ya descarga de CI) en vez de empaquetarlos; así se conservan
   sin pesar en el APK. La opción simple (fork solo-escritorio) es borrarlos,
   junto con el código de VR/tiendas que los usa.
2. **Syncthing** (−37 MB sin comprimir, ~−22 MB en el APK): `tools/syncthing`
   no se usa en el flujo LinuxDesk desktop; quitar la lib y el módulo de
   sincronización (ya previsto en la purga ronda 2). De paso desaparece el
   puntero de submódulo que el build ensucia.
3. **Release con R8/shrink** (−40 MB estimados en dex): el release ya
   minifica si `ciBuild` o `-PshrinkCode`; el debug nunca. Para distribuir,
   publicar el release recorta el código muerto del dex (120 MB → ~35 MB).
   La purga de código (frontend/tiendas/agente/ports/glasses) ayuda en
   ambos y además acelera la compilación.
4. **Strip de librerías del guest** (−10–20 MB): `linuxfs` trae
   `libgallium` (20 MB), `gamescope` (4 MB) y `mangoapp` (3 MB) con símbolos
   de debug. `llvm-strip` al preparar el overlay (en `tools/build_local.sh`
   o al copiar a `prepared-assets`) recorta sin quitar funciones.
5. **WebRTC/jingle** (−11 MB): si no se usa pantalla remota/moonshine,
   quitar `libjingle_peerconnection_so.so` con su código. Revisar antes:
   también alimenta Remote Play de Steam (descartado en este fork).
6. **VirGL/OpenXR** (−7 MB): `libvirglrenderer` + server y
   `libopenxr_loader` solo sirven para render alternativo/VR; Turnip
   (Adreno) y Venus/Hybris (Mali) cubren el escritorio.
7. **desktop-removal** (5 MB): las listas `.gz` de borrado KDE/LXQt pesan
   por sus tamaños de archivo; comprimir a nivel máximo o generarlas en el
   primer arranque recorta casi todo. Menor prioridad.

## Qué NO tocar

proot + directaudio (arranque/audio), waylandcomp (compositor host),
vkbridge (Mali), venus/Turnip (GPU), gamescope/mesa del guest, mangoapp.

## Resultado estimado

Sin packs no usados ni Syncthing: ~213 → **~105 MB** (debug).
En release con R8 y strip: **~60–75 MB**. El piso real lo fijan
linuxfs (54 MB sin comprimir, gran parte necesaria) + dex del código
que quede tras la purga.

## Aplicado (2026-12-31, commit posterior)

- `assets/packs`: tracking, xbox, butler, machlator y comet ya no se
  empaquetan (staging local limitado a proot, directaudio, powervr y los
  packs de tiendas menores). El código queda, pero inactivo/sin asset.
- `libjingle_peerconnection_so.so` (WebRTC) y `libopenxr_loader.so`
  excluidos del APK (`packaging.jniLibs.excludes`).
- **VirGL se queda**: `libvirgl_render_server.so` es el servidor de
  render de Venus para Mali, no la ruta Tegra.
- Extra: el empaquetado incremental dejaba ~76 MB de huecos en el zip;
  un empaquetado limpio del mismo contenido pesa 147 MB en vez de 223 MB.
