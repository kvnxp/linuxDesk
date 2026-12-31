# Análisis de GitHub Actions para LinuxDesk

Contexto: LinuxDesk es un fork de DroidDeck limitado al modo Desktop (Linux).
El repo se mudó a `kvnxp/linuxDesk` sin los secrets de la organización
(firma de releases, tokens de runners, webhooks), así que todo workflow que
dependía de ellos fallaría o no aplica. Fecha del análisis: 2026-12-31,
sobre la base upstream 0.9.1 (ver `docs/update-log.md`).

## Queda (adaptado)

| Workflow | Por qué |
|---|---|
| `build.yml` (Build APK) | Es el build principal. Adaptado: sin jobs `sign/scan/packs/announce/catalog*` (firmaban con secrets de la org y publicaban en el catálogo upstream), sin job `xbox` ni descarga `xbox-arm64`, sin pasos de launchers de tiendas (Ubisoft/Rockstar/Epic) en el job `build`, y `tools/release/variants.txt` reducido a la única variante `standard` con `com.linuxdesk.launcher` (fuera las variantes `pubg/antutu/ludashi`, que spoofean el package id de otros juegos/benchmarks). Sigue produciendo el APK firmado con testkey como artefacto de cada run. Pendiente opcional: recortar el job `components` (hoy compila también preloads/shims de juegos Windows que el escritorio no usa) y el paso «Build the add-on packs». |
| `unit-tests.yml` | Tests unitarios de la app; agnóstico al modo. Se queda tal cual. |
| `authorship.yml` | Valida autoría/sin trailers de bot en PRs y pushes. Se queda. |
| `build-ubuntu-runtime.yml` | Publica el paquete del runtime Linux que la app descarga. Manual/dispatch: sirve si algún día autoalojamos el runtime en este repo. Nota: hoy la app descarga el runtime desde el catálogo upstream (GitLab `DroidDeck-CI`), no desde aquí. |
| `build-desktop-kde.yml` | Idem para el paquete de escritorio KDE. |
| `build-gamescope.yml` | Gamescope parcheado: lo usa la sesión. Se queda (manual). |
| `build-venus.yml` | Driver Venus (Mali): lo usa el escritorio en GPUs Mali. Se queda. |
| `build-aaudio-sink.yml` | Módulo de audio AAudio del guest: lo usa el escritorio. Se queda. |
| `publish-tegra-virgl.yml` | VirGL para Tegra: manual, solo publica el paquete. Se queda. |

## Eliminado (motivo)

| Workflow | Motivo |
|---|---|
| `build-fex.yml` | FEX = emulación x86-64 del cliente de Steam. Fuera de alcance (sin Steam). |
| `graphics-patches.yml`, `graphics-upstream.yml` | Series de parches/releases DXVK y VKD3D-Proton: capa de compatibilidad Windows para juegos. Fuera de alcance. |
| `android-xr.yml` | Puente Android XR / VR. Fuera de alcance. |
| `build-bionic-runtime.yml` | Pack «Bionic» (herramienta DroidDeck-Bionic para correr binarios Android/glibc en el guest). No lo necesita el escritorio KDE; se puede re-agregar si se decide soportarlo. |
| `sign.yml`, `scan.yml`, `release.yml` | Pipeline oficial de releases: firma con secrets de la org (`RELEASE_KEYSTORE_B`, `RELEASE_STORE_PASSWORD`, `VIRUSTOTAL_API_KEY`), escaneo y publicación con catálogo. Sin esos secrets no corre en este repo; el APK de `build.yml` (testkey) alcanza para uso personal. |
| `publish-packs.yml` | Publica add-on packs (emuladores/juegos) al catálogo upstream. |
| `update-catalog.yml` | Actualiza el catálogo de componentes de la org tras publicar release. |
| `pr-release-publish.yml`, `pr-release-cleanup.yml`, `pr-release-sweep.yml`, `pr-rebuild-on-version.yml` | Bot de releases de previews por PR (versions bumps, limpieza, barrido programado): proceso de la organización, no de este fork. |
| `pick-runner.yml` | Elección de runner vía gist + `RUNNER_STATUS_TOKEN` (ahorro de minutos de la org). |
| `ci-debian-image.yml` | Publica la imagen Debian de CI en releases upstream que los builds fijan por checksum (`tools/linuxfs/debian-image.env`). El pin actual sigue válido (apunta al asset upstream); solo se pierde la capacidad de republicar una imagen nueva. |
| `prebuilt-inventory.yml` | Valida el inventario de binarios precompilados del repo original contra los archivos; con los binarios vendorizados de este fork daría falso positivo. La integridad la cubre `verifyRuntimeInputs`. |

## Trabajos futuros si se quiere afinar

- Recortar el job `components` de `build.yml` a lo que el escritorio realmente
  consume (runtime, desktop, gamescope, drivers, audio, syncthing) y saltar
  preloads de juegos/tiendas: hoy se compila todo por compatibilidad con el
  snapshot aprobado.
- Si se decide autoalojar runtime/paquete de escritorio en este repo,
  apuntar `LinuxRuntimeInstaller`/`DesktopCatalog` al catálogo propio en vez
  de `DroidDeck-CI` y usar los workflows `build-ubuntu-runtime` /
  `build-desktop-kde` con tags.
- Firma release propia: crear keystore nuevo, cargarlo como secrets y
  restaurar un `sign` simple (sin el pipeline completo de la org).
