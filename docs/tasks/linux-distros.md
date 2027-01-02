# Tasks: sección de gestión de sistemas Linux en Más

Objetivo: una sección en Más para administrar distros Linux — instalar/reemplazar,
actualizar, quitar, backup, restore, instalar desde archivo — y hacer opcional la
instalación inicial automática del runtime.

Modelo: **un solo sistema activo** en `files/linuxfs/`, pero cada sistema
instalado conserva su propia carpeta (`linuxfs-<distroId>`); cambiar de sistema
es renombrar carpetas (sesión parada), sin tocar los ~249 usos de
`LinuxRuntime.rootDir()`. Hasta que exista el cambio, instalar otra distro
reemplaza el slot con el swap atómico existente y el wizard ofrece backup del
anterior. El nombre real es **DroidDeck** (no DeskDroid): su runtime es la
imagen Ubuntu 26.04 de `tools/ubuntu/` y su desktop es el pack delta encima.

## 0. Decisiones bloqueantes (cerrar antes de código)

- [x] ¿Quién construye las imágenes? (recomendado) DroidDeck publica en
  `Droid-Deck-Components` imágenes por distro (base + `tools/linuxfs/overlay` +
  preloads, tar.zst con SHA-256), o se aceptan rootfs stock de cada distro.
  Con stock: verificar multilib 32 bits para Steam x86 y Mesa/Vulkan
  (`/usr/share/vulkan/icd.d`) antes de prometer la distro.
- [x] Al cambiar de distro, ¿modo por defecto: **limpio** o **conservar datos**,
  con el otro como opción? Define el texto de confirmación.
- [x] ¿Varias distros a la vez o una sola? **Varias, por renombre de carpetas**
  (ver Modelo): el activo vive siempre en `linuxfs/` y el resto en
  `linuxfs-<id>/`; `rootDir()` no cambia. Requiere puntero de distro activa en
  preferencias, guards de sesión en curso (ya existen) y que cada carpeta lleve
  sus `.version`/`.distro`/pack de desktop. Fase 1 llega con un solo slot +
  backup sugerido (omitible) en el wizard; el renombre es la fase 3.
- [x] ¿Catálogo de las otras distros? Mismo mecanismo que la actual: JSON por
  distro en `Droid-Deck-Components` (`linuxfs-<id>.json`, mismo
  `{version, url, sha256, size}`), reutilizando `fetchRelease`, el reintento
  por DNS y el override debug. Una distro **solo aparece en el wizard cuando su
  imagen existe**, porque DroidDeck tiene que construirla (base + overlay +
  preloads + Mesa/KGSL): Debian es viable clonando `tools/ubuntu/`; un Ubuntu
  stock no trae gamescope/`droiddeck-session` y no pasaría `hasRootfsIn`;
  Alpine queda fuera en v1 (musl frente a preloads glibc y Steam x86).
- [x] ¿Dónde va el desktop en el wizard? Paso propio tras elegir distro, solo
  para DroidDeck (su pack delta está nombrado en
  `usr/share/droiddeck/desktop-pack.json` dentro de la imagen): «Runtime +
  desktop» o «Runtime only». Otras distros: sin ese paso hasta tener pack. El
  botón del Home «Instalar Linux + escritorio» abre el wizard con DroidDeck y
  «Runtime + desktop» preseleccionados; en Más, «Linux runtime» pasa a llamarse
  «Instalar sistema…» y abre el wizard en el paso 1. El paso de datos del
  wizard, si hay sistema previo: **ninguna opción viene preseleccionada**. Se
  sugiere hacer backup (aviso de que lo actual dejará de estar activo) con un
  botón «Crear backup» que lo hace en el acto; «Omitir» continúa sin backup.
  Conservar-datos y limpio quedan como opciones explícitas. Si el backup no
  cabe o falla, se muestra el error y Omitir sigue disponible.
- [x] ¿La pestaña Linux de `DesktopOnlyActivity` se elimina al estrenar la
  sección, queda como espejo, o se extrae a composable compartido?
- [x] ¿Una pestaña nueva en `NavTabs.ALL` (shelved en Más) o una página propia
  solo accesible desde Más? Si es pestaña: decidir migración para quien ya
  personalizó pestañas (`SHELVED_WHEN_NEW` / layout version).

## 1. Catálogo multi-distro

- [x] `LinuxRuntimeInstaller.Release`: agregar id de distro.
- [ ] Catálogo: un JSON por distro en `Droid-Deck-Components` con el formato
  actual `{version, url, sha256, size}` (ej. `linuxfs-debian.json`), en vez del
  único `linuxfs-ubuntu.json` (`LinuxRuntimeInstaller.CATALOG_URL`).
- [ ] `fetchRelease(distroId)` parametrizado; conservar el reintento por DNS y
  el override debug `debug.droiddeck.linuxfs`.
- [ ] Error de catálogo visible en UI (sin red / inalcanzable): no dejar un
  botón de instalar muerto.
- [ ] Instalar desde archivo: aceptar el SHA-256 de **cualquier** distro del
  catálogo, no solo el release vigente.
      - Verificar: `RuntimeCatalogFailureTest`, `LinuxRuntimeArchiveNameTest`.

## 2. Identidad de distro instalada

- [x] Escribir marcador `.distro` junto a `.version` al instalar
  (`installOnce` y `restoreBackup`).
- [x] `installedVersion/distro` legible; dato ausente (instalaciones viejas)
  se interpreta como la distro actual de DroidDeck (Ubuntu).
- [x] Comparación de update solo dentro de la misma distro (`isUpdateAvailable`/`hasUpdate`): `FrontEndSetup`, página de sistemas y `FrontEndActivity.onRuntimeButton`.
- [ ] `RuntimeAutoUpdate` sigue solo a la distro activa; no auto-instala otra.

## 3. Instalador: modos limpio / conservar y validación pre-swap

- [x] `LinuxRuntimeInstaller.install`: parámetro de política de datos
  (`CONSERVE` | `CLEAN`). Hoy el carry (`RuntimeFileTree.carryUserData`) es
  incondicional.
  - Conservar: `root/`, `home/linuxbrew`, `opt/appimages/user`,
    `opt/droiddeck-apps`, `opt/droiddeck/wincomponents`, `.desktop` de usuario.
  - Limpio: no copiar nada; el swap descarta el sistema anterior.
- [x] Validar la imagen **en staging, antes del swap**: `hasRootfs`
  (gamescope + `droiddeck-session`) + `.distro`. Si falla, rollback sin tocar
  el sistema actual y error claro ("esa imagen no es un sistema DroidDeck").
- [x] Cross-distro: `keepDesktop` no debe forzar el pack KDE de la distro
  anterior; si no aplica, degradar a "sin escritorio" sin fallar el install.
- [ ] Pre-chequeo de espacio antes de descargar: archivo + staging + sistema
  viejo (~3× el rootfs), con GB libres/necesarios en el mensaje.
- [ ] Guards sin cambios: sesión en curso, install/removal/maintenance en
  curso, `removalPending` — todos bloquean con aviso visible.
- [ ] Probar muerte del proceso durante el swap en cambio de distro
  (`recoverInterruptedSwap` restaura `.old`).
      - Verificar: `RuntimeUserDataCarryTest`, `RuntimeInstallRollbackTest`,
        `RuntimeRemovalTest`, `PackageExtractTest`.

## 4. Backup / restore / archivos en la sección

- [x] Metadato de distro **dentro** del backup (hoy restore solo valida
  `.version`); la lista muestra distro de cada copia.
- [ ] Restore: aviso con la distro de la copia ("esta copia es de Debian 12");
  prohibido si hay sesión en curso (ya existe, mantener).
- [ ] Crear backup: aviso de tamaño estimado y espacio libre antes de empezar;
  sin sistema instalado, mensaje claro (hoy: deshabilitado con explicación).
- [x] **Borrar** backup y archivo guardado, con confirmación y tamaño liberado
  (hoy no existe en la UI).
- [ ] Conservar archivos descargados (`keepInstallArchives`) y carpeta visible
  `/sdcard/linuxdesk` vs. almacenamiento de la app: mantener el comportamiento
  y el aviso si falta permiso de todos los archivos.
- [ ] Una copia `.part` interrumpida nunca aparece como restaurable.

## 5. Onboarding opcional (primer arranque)

- [ ] Estado nuevo **diferido**: sin elección de distro, onboarding no descarga
  el runtime por defecto; la app se puede explorar.
- [ ] Pantalla de elección con la distro DroidDeck como recomendada y acción
  "Decidir luego". Al primer Play, instalar la distro elegida.
- [ ] `Onboarding.Step.RUNTIME` resuelve contra el `Release` de la distro
  elegida (`recheck`, `installedAndReady`); Proton sigue declinable
  (`ProtonExtras.declined`), Steam queda como paso posterior automático.
- [ ] No duplicar la retención existente por red medida / ahorro de batería
  (`heldBack`, `AutoComponents.firstRunHeldBack`).
- [ ] Sin runtime y sin elección: "Instalar Linux" lleva a la nueva sección.
      - Verificar: `OnboardingTest`, `SetupRetryTest`.

## 6. Sección en Más (UI)

- [x] Pestaña nueva (decisión 0.4): `NavTabs.ALL` + shelved por defecto,
  `railLabelIcon` (etiqueta + icono), badge si la distro activa tiene update,
  ruta en `FrontEndContent`, entrada en `SettingsIndex` y regenerar
  `settings-map.md` (`UPDATE_SETTINGS_MAP=1 ./gradlew ... --tests '*SettingsMapTest*'`).
- [ ] Pantalla con tres bloques:
  1. **Sistema actual**: distro/versión, tamaño en disco, estado (al día /
     update / instalación interrumpida / remoción pendiente), escritorio KDE
     sí/no. Acciones: Actualizar, Quitar sistema.
  2. **Instalar sistema**: catálogo con nombre, versión y tamaño de descarga;
     elección limpio/conservar; "Instalar desde archivo…" (SAF, offline);
     progreso con % etapa a etapa (descarga, verificación, extracción).
  3. **Copias y archivos**: crear copia (formato tar/tar.gz/tar.zst), lista
     con distro+fecha+tamaño (Restaurar, Borrar), archivos conservados
     (Instalar, Borrar), carpeta activa y permiso si falta.
- [ ] Textos de confirmación exactos sobre qué se pierde en modo limpio:
  biblioteca interna y Proton propio viven dentro del rootfs y se pierden;
  bibliotecas en tarjeta/SD (registradas en preferencias) sobreviven.
- [x] Strings EN (`values`) + ES (`values-es`) para todo texto nuevo; correr
  `./gradlew :app:lintVitalRelease` antes del PR.
- [ ] Reutilizar progreso de `RuntimeInstallService` (misma notificación que
  instalación/actualización/remoción).
- [x] Extraer la UI de backups/archivos de `DesktopOnlyActivity` a un
  composable compartido con la pestaña Linux, o eliminar esa pestaña
  (decisión 0.3); dejar como acceso directo la fila "Runtime de Linux" de
  Configuración apuntando a la sección nueva.
- [x] Previews: agregar casos en `PreviewRenderTest` y revisar portrait y
  21:9 (`app/build/preview-renders/{handheld,portrait,tall}/`).
      - Verificar: `NavTabsTest`, `NavTabsUiTest`, `RuntimeRemovalUiTest`,
        `PortraitLayoutTest`.

## 7. Verificación en dispositivo

- [ ] Instalar una distro limpia sobre la actual: arranca Steam, Proton y
  (si aplica) escritorio KDE.
- [ ] Cambiar conservando datos: saves/AppImages/.desktop de usuario presentes.
- [ ] Crear backup de una distro y restaurarla sobre otra; volver con el
  backup anterior.
- [ ] Imagen inválida (sin gamescope): no reemplaza el sistema actual.
- [ ] Sin espacio suficiente: error previo, sin descarga.
- [ ] Primer arranque con "Decidir luego": app explorable, Play ofrece instalar.
- [ ] Reservar device con `tools/droiddeckctl` (`docs/device-reservations.md`)
  y liberar al terminar, también si falla.

## 8. Cierre

- [ ] `tools/pre_pr.sh` antes del push; merge/rebase sobre `origin/main` y
  compilar (CI construye el merge).
- [ ] Tests de lo tocado: `testDebugUnitTest` de las clases de §1/3/5/6;
  suite Python de `tools/tests` solo si se toca build.
- [ ] `git diff --check` y revisión de comentarios (regla del repo: escasos,
  solo restricciones no obvias).
- [ ] PR con screenshots/video de la sección en landscape, portrait y 21:9
  dentro de la descripción, sin datos personales.
- [ ] Actualizar `docs/linux-archives.md` y `docs/use-cases.md` (casos nuevos).

## 9. Fases (wizard de instalación)

- [x] **Fase 1 — Wizard + un slot + backup (código y dispositivo):** pasos (1) elegir sistema del
  catálogo, recomendado DroidDeck; (2) Runtime+desktop / Runtime only (solo
  DroidDeck); (3) datos si hay sistema previo — sugerencia de backup con botón
  «Crear backup» y «Omitir» (nada preseleccionado), aviso «lo actual dejará de
  estar activo», conservar y limpio como opciones sin marcar;
  (4) progreso del `RuntimeInstallService` existente. Entradas: Home
  (`home_install_all`, preselecciona DroidDeck + desktop) y Más («Instalar
  sistema…», paso 1). Solo se listan distros con JSON publicado; hoy, DroidDeck.
- [ ] **Fase 2 — Otras distros:** imagen Debian (y su desktop) construida como
  la de Ubuntu y publicada; aparece en el wizard sin tocar la app. Alpine no.
- [ ] **Fase 3 — Varios instalados:** carpetas `linuxfs-<id>/` + puntero de
  activa; «Activar» renombra con la sesión parada; borrar un sistema inactivo
  libera su carpeta. Verificar en dispositivo: Steam/biblioteca de cada
  sistema quedan en su carpeta y sobreviven al cambio.

## 10. Fase 1b — Bases stock + resto manual o por script

Estado: implementada y verificada en ALT_LX3 (Debian 13 trixie aarch64 arrancó
terminal con essentials instalados). El escritorio apt sobre base queda sin
probar en dispositivo. El script apt necesita `APT::Sandbox::User "root"` y
`Acquire::Check-Valid-Until=false` (el reloj del teléfono iba adelantado).

Modelo revisado: además de la imagen DroidDeck completa, el wizard ofrece
**bases oficiales arm64** (Ubuntu `ubuntu-base-26.04.1-base-arm64.tar.gz` con
SHA-256 ya fijado en `tools/ubuntu/base.env`; Debian
`debian-13-nocloud-arm64.tar.xz` de cdimage.debian.org con `SHA512SUMS`
oficial). La base se instala tal cual y el usuario completa el sistema a mano
(terminal) o el wizard instala el escritorio elegido con un script guest
(`apt-get install` del meta-paquete) tras la descarga.

- [x] Desempaquetado por formato: `.tar.zst` hoy; añadir `.tar.xz`/`.tar.gz`
  (xz ya es dependencia: `org.tukaani:xz`) detectando por cabecera, no por
  nombre de archivo inventado.
- [x] Capa mínima inyectada tras extraer la base, desde assets del APK
  (`assets/linuxfs/usr/local/bin/droiddeck-session` y familia
  `droiddeck-desktop*`): sin `droiddeck-session` ninguna sesión arranca
  (`SessionService` siempre lo invoca). Alpine queda fuera: sin bash, el
  script ni siquiera arranca.
- [x] Validación por tipo: imagen completa exige `hasRootfsIn` (gamescope +
  sesión); base exige bash + sesión inyectada y escribe marcador `.base`.
  `isInstalled`/`ready` distinguen ambos: en una base, Play/Steam quedan
  deshabilitados con explicación («requiere la imagen DroidDeck»), Terminal
  funciona, y Desktop abre el escritorio si está instalado o re-ofrece el
  script de instalación.
- [x] Paso «escritorio» para bases: Sin escritorio (manual) / meta-paquetes
  apt por distro (DE a decidir). El script corre en el guest tras el swap con
  progreso; si falla, la base queda instalada y el escritorio se puede
  reintentar desde la página Desktop. En Debian/Ubuntu stock no hay Mesa
  KGSL/DD-Turnip: el escritorio irá por llvmpipe salvo que el usuario
  instale drivers a mano.
- [x] Catálogo de bases: entradas fijadas en la app (URL+SHA-256 fijados por
  snapshot) o JSON `linuxfs-<id>.json` con `kind:"base"` publicado en
  Droid-Deck-Components (requiere push allí; convierte xz→zst si se publica).
- [x] Verificar en dispositivo: base Debian arranca terminal manual
  (`apt update` dentro), escritorio por script abre, y la imagen DroidDeck
  sigue instalando igual que antes.

### Pendiente al retomar (detectado en dispositivo, 2027-01-01)
- [ ] Textos genéricos: Home dice «Linux (Ubuntu runtime)» y «KDE desktop»
  aunque el sistema sea Debian+XFCE; wizard dice «Installing the KDE
  desktop…». Cambiar a «Linux system»/«Desktop»/«Installing the desktop…»
  (EN+ES): `home_linux_row`, `home_desktop_row`, `wizard_installing_desktop`,
  `wizard_done`, `bottom_desktop_starting`.
- [ ] La sesión MODE_DESKTOP no reconoce el escritorio de base: al pulsar
  «Open desktop» descargó el pack KDE (972 MB) sobre la base Debian.
  `DesktopCatalog.desktopInstalled(root)` debe aceptar también el marcador
  `.base-desktop` con `usr/local/bin/droiddeck-base-desktop` ejecutable, o
  `needDesktop` en SessionActivity debe excluir `isBaseInstalled` con
  marcador. Verificar que XFCE abre sin descargar nada.

### Verificado en ALT_LX3 (2027-01-01, sesión 2)
- Textos Home/wizard ya genéricos («Linux system»/«Desktop»).
- La sesión reconoce `.base-desktop`: ya no descarga el pack KDE sobre bases.
- XFCE en base Debian: el launcher ahora fuerza llvmpipe (sin él, Xwayland
  crashea en libepoxy/EGL contra el loader Android) y arranca su Xwayland.
  `xwayland`, `libegl1`, `libgl1`, `libgbm1` añadidos a distros.json.
- Bug corregido: la imagen rc9 no contiene `droiddeck-session` (la stagea la
  app); el chequeo previo al swap inyecta el script en staging antes de validar.
- DroidDeck instalada OK (imagen+pack KDE, escritorio abre). Inventario vs
  base Debian: gamescope completo, kwin_wayland propio, Mesa multi-GPU con
  11 ICDs Vulkan (freedreno/panfrost/broadcom/asahi/powervr...) y zink,
  ~40 utilidades droiddeck-* (steam-*, x64-arm-proton/FEX, vkbridge,
  trainers, xbox), apt 50droiddeck, juegos KDE, 1994 paquetes dpkg.
  La base queda en terminal/escritorio genérico con llvmpipe; jugar
  (Steam/Proton/gamescope/GL hardware) exige la imagen DroidDeck.

## 11. Pack de drivers agnóstico (sin publicar nada)

Restricción: en GitLab solo se lee. No se sube ningún artefacto nuevo.
Fuentes públicas ya disponibles en `droiddeck/DroidDeck-Components`
(verificado por API, 2027-01-01): imagen `ubuntu-r1-rc9`, `desktop-kde-r3`,
`steam-proton-arm64-*`, `fex*`, `Dxvk*/Vkd3d-proton`, `component-snapshots-v1`.
Mesa parcheado y gamescope **no** están sueltos: viven dentro del tarball
rc9 (y sus fuentes/recetas en este repo: `tools/ubuntu/patches/mesa`,
`packages-runtime.txt`, `build-debs.sh`).

Objetivo: que cualquier sistema instalado (DroidDeck, Ubuntu base, Debian
base, Fedora) pueda recibir los drivers gráficos DroidDeck sin depender de
la imagen completa.

Consumo solo-lectura, en orden de preferencia:
1. Paquetes sueltos de GitLab cuando existan (fex, proton, dxvk ya lo están).
2. Extracción desde el tarball rc9 ya espejado: descargar una vez y copiar
   solo `dri` de Mesa, ICDs Vulkan, `zink`/turnip y `usr/games/gamescope*`.
   Son ~378 MB de descarga, reutilizable como caché de instalación.
3. Pack local desde archivo («install from file», patrón ya existente en
   LinuxArchives): se genera con `build-debs.sh` en esta máquina y nunca
   sale de aquí.

Aplicación sobre el sistema vivo:
- Detectar layout: multiarch (`/usr/lib/aarch64-linux-gnu`, Debian/Ubuntu)
  vs `/usr/lib64` (Fedora); colocar dri/ICD según layout, sobrescribiendo
  el Mesa de la distro.
- Compilar objetivos contra la glibc más vieja (Ubuntu 24.04, 2.39) para
  que corran en Debian 13 (2.41) y Fedora alike.
- El entorno (llvmpipe solo como fallback, zink/Turnip por hardware) lo fija
  el script de sesión ya stageado; sin pack, las bases quedan en software.

Fedora como sistema base:
- Entrada en `distros.json` tipo docker (`registry.fedoraproject.org`),
  misma ruta ya probada con Debian.
- Los essentials/escritorios por apt hay que abstraerlos por gestor
  (apt/dnf): hoy `runBasePackages` genera un script apt fijo. Fedora usa
  `dnf install -y` y nombres de paquete distintos en algunos casos.

Pendiente de decidir: ¿pack desde GitLab (extracción rc9) una sola vez, o
primero solo «install from file» local? En ambos casos: nada se publica.
