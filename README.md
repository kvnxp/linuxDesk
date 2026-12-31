# LinuxDesk

> ⚠️ **Fork de DroidDeck, solo para Linux de escritorio.**
> Esto **no** es DroidDeck completo: no esperes Steam Gaming Mode, ni tiendas, ni Proton para jugar juegos de Windows. LinuxDesk entra directo a un escritorio Linux (KDE Plasma) y nada más. Si buscas jugar con Steam/Proton en Android, usa el proyecto original: [DroidDeck](https://github.com/Droid-Deck/DroidDeck).

App para Android (arm64) que ejecuta un **escritorio Linux completo (KDE Plasma, Ubuntu)** dentro de un proot, sin root y sin emulación de PC. Abres la app y entras directo al escritorio.

LinuxDesk está limitado deliberadamente al **modo Desktop**: no incluye Steam Gaming Mode, ni tiendas (Steam/GOG/Epic/Xbox), ni Proton, ni VR. Solo Linux + escritorio.

## Qué hace

- La pantalla inicial tiene dos botones: **Escritorio** y **Configuración**.
- **Escritorio** instala (primera vez) y arranca la sesión KDE Plasma a pantalla completa, con sonido (DirectAudio/PulseAudio), aceleración gráfica Vulkan/OpenGL, controles táctiles y de mando.
- **Configuración** reúne los ajustes del modo desktop:
  - **Pantalla**: resolución horizontal/vertical, posición de la imagen, zero-copy, filtro de escalado y nitidez, HDR, renderizado por software del compositor y resumen del driver GPU activo.
  - **Controles**: modo táctil (auto/touchpad/directo/gestos), ajustes de lápiz si hay uno conectado.
  - **Sesión**: política de suspensión, memoria en disco, PiP automático.
  - **Rendimiento**: núcleos de CPU para los juegos, pace-cores, reloj GPU, límite de memoria gráfica y toggles de compatibilidad GL (zink, GL thread, fsync/esync, etc.).

## Primera ejecución

Necesitas **Wi-Fi con internet** la primera vez. La app descarga, verifica (SHA-256) y descomprime dos cosas:

1. El runtime Linux (Ubuntu arm64 + proot + audio).
2. El paquete de escritorio KDE (~973 MB).

Son ~6 GB en el teléfono y la descompresión puede tardar varios minutos según el almacenamiento: es normal ver la pantalla en «Descomprimiendo» un rato. Las siguientes aperturas entran directo, sin descargas.

## Requisitos

- Android arm64 (probado en Android 16).
- Sin root.
- ~6 GB libres la primera vez.
- Internet solo para la primera instalación.

## Compilar desde fuente

Requisitos: JDK 17, Android SDK + NDK (el proyecto usa el de `tools/ci/toolchains.env`), `python3` y `zstd`.

```bash
git clone git@github.com:kvnxp/linuxDesk.git
cd linuxDesk
./tools/build_local.sh        # una vez: prepara los componentes del runtime
./gradlew :app:assembleDebug  # APK en app/build/outputs/apk/debug/app-debug.apk
```

Para iterar rápido sin lint: `./tools/quick_deploy.sh` (compila, firma e instala en ~30 s).

Instalar en un teléfono conectado por ADB:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Los submódulos originales (MaliBridge, syncthing-android) van vendorizados dentro del repo, así que un clon fresco compila sin descargar dependencias de terceros.

## Estructura

- `DesktopOnlyActivity` — pantalla inicial (Escritorio/Configuración) y ajustes del desktop.
- `SessionActivity` / `session/SessionService` — la sesión de escritorio (Wayland/gamescope).
- `runtime/` — proot, instalador del runtime y del paquete de escritorio, drivers gráficos.
- `ui/` — widgets de ajustes compartidos (filas, grupos, selectores).

## Licencia y créditos

GPLv3 — ver [LICENSE](LICENSE).

LinuxDesk es un fork de **DroidDeck** (© sus autores, también GPLv3), reducido al modo desktop. Todo el trabajo pesado —proot parcheado, DirectAudio, drivers Turnip/Mali, composición Wayland— viene de ese proyecto y de la comunidad open-source detrás de él.
