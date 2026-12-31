# Registro de actualizaciones upstream

LinuxDesk es un fork de **DroidDeck**. Este archivo lleva el control de qué
versión de DroidDeck tenemos como base y qué cambios de cada release nuevo
revisamos y aplicamos a LinuxDesk, para mantener el Linux de escritorio al día
sin arrastrar lo que no usamos (Steam, Proton, tiendas, VR).

## Upstream

- Repo principal (releases): <https://gitlab.com/droiddeck/DroidDeck/-/releases>
- Espejo en GitHub: <https://github.com/Droid-Deck/DroidDeck>
- API de releases (GitLab):
  `https://gitlab.com/api/v4/projects/droiddeck%2FDroidDeck/releases?per_page=5`
- Componentes que la app descarga en tiempo de ejecución (runtime, paquete de
  escritorio, drivers): se sirven desde <https://gitlab.com/droiddeck/DroidDeck-CI>
  `catalog.json` (con el mirror de GitHub como respaldo). Ojo: el catálogo
  vigente para el runtime es el de la release base registrada abajo; si el
  upstream publica un runtime nuevo, hay que revisar si el instalador de
  LinuxDesk (`LinuxRuntimeInstaller` / `DesktopCatalog`) sigue apuntando a
  archivos compatibles antes de adoptarlo.

## Base actual

| Campo | Valor |
|---|---|
| Release upstream | **0.9.1** |
| Tag | `0.9.1` |
| Commit | `04d788a7239361c61d1ae4f1061f517aec1756ec` |
| Publicado | 2026-12-29 |
| versionName en este repo | 0.9.1 (versionCode 24) |
| Fecha de la base | 2026-12-31 (creación de LinuxDesk) |

## Registro

| Fecha | Release upstream | Commit | Estado | Notas |
|---|---|---|---|---|
| 2026-12-31 | 0.9.1 | `04d788a7239361c61d1ae4f1061f517aec1756ec` | **Base inicial** | Fork creado desde 0.9.1 y limitado al modo Desktop (ver README). Sin pendientes de ese release: es la base. |

## Proceso al salir una release nueva

1. **Detectar**: consultar la API de arriba (o la página de releases) y
   comparar el tag con la «Release upstream» de la tabla. Si hay una nueva,
   anotar tag, commit y fecha de publicación.
2. **Ver el diff completo** entre releases (API de compare de GitLab):
   `https://gitlab.com/api/v4/projects/droiddeck%2FDroidDeck/repository/compare?from=<tag anterior>&to=<tag nuevo>`
   Guardar la lista de archivos cambiados en la entrada del registro.
3. **Clasificar** cada cambio:
   - **Aplicar** (afecta al escritorio Linux): runtime/proot, instalador del
     runtime y del paquete de escritorio, drivers Vulkan (Turnip, Mali,
     PowerVR, adenools), compositor Wayland, sesión desktop
     (`SessionService` en `MODE_DESKTOP`), DirectAudio/PulseAudio,
     `session/` y `runtime/` en general, scripts de sesión del guest,
     correcciones de `tools/linuxfs/`.
   - **Revisar con cuidado**: cambios en código compartido con el frontend
     (`FrontEndActivity`, `ui/`) que puedan tocar ajustes del desktop;
     cambios de versión de NDK/Gradle/herramientas en `tools/ci/`.
   - **Ignorar**: Steam/Big Picture, Proton/Wine, tiendas (GOG, Epic, Xbox,
     Decky), Machlator, VR, batería de la UI Steam, seeds de shaders de
     juegos concretos.
4. **Aplicar** solo lo clasificado como aplicar, adaptándolo (este fork tiene
   otro `applicationId` y la pantalla inicial es `DesktopOnlyActivity`, no el
   frontend completo). Nada de merges automáticos a ciegas.
5. **Probar en el teléfono**: instalar, descargar runtime/desktop si cambió
   el instalador, abrir el escritorio y recorrer Configuración.
6. **Registrar**: nueva fila en la tabla de arriba y mover «Base actual»;
   si cambió el instalador, anotar qué versión del catálogo CI quedó vigente.

## Historial de revisiones

### 0.9.1 — base inicial (2026-12-31)

- Commit upstream: `04d788a7239361c61d1ae4f1061f517aec1756ec`
- LinuxDesk nace desde este tag, limitado al modo Desktop:
  pantalla inicial Escritorio/Configuración, sin frontend de Steam,
  sin descargas de Proton/tiendas, arranque directo a la sesión desktop.
- Renombre: proyecto `LinuxDesk`, `applicationId com.linuxdesk.launcher`.
  El paquete interno Kotlin `com.droiddeck.launcher` se mantiene (los nombres
  JNI dependen de él).
