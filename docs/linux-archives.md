# Sección Linux en Configuración: archivos conservados, backups e instalación desde archivo

## Qué se pidió

1. Al descargar runtime/escritorio, opción de **conservar los archivos** en la
   carpeta `linuxdesk` del almacenamiento.
2. **Copia del sistema instalado completo** en `linuxdesk/backups/<id>_<fecha>.<formato>`
   (tar / tar.gz / tar.zst a elegir).
3. En `settings/linux/runtime-desktop`: si ya existen los archivos originales,
   **cargarlos desde ahí** (instalación sin descargar).
4. En `settings/linux/backups`: **restaurar** una copia completa o ver las que hay.
5. Usar el **explorador del sistema** (SAF) para elegir archivos de backup
   (y de runtime/escritorio).

## Análisis (estado previo)

- Las descargas iban a `cacheDir` (`linuxfs-<versión>-<sha>.tar.zst` y
  `pkg-desktop-kde-<sha>.download`) y **se borraban al terminar**
  (`installOnce` borra el archivo; `DesktopCatalog` igual con el marcador).
- El instalador ya acepta archivos completos sin red: `Downloader`
  (`finishedEarlier`) y `DesktopCatalog.downloaded()` dan por bueno un archivo
  en caché cuyo SHA-256 coincide con el esperado. Instalar “desde archivo” =
  copiar el elegido a esa ruta de caché y lanzar el flujo normal, previa
  verificación de SHA contra el catálogo (runtime) o la entrada fijada (escritorio).
- Restaurar = extraer a staging, validar que trae `.version` (el instalador lo
  escribe en la raíz del rootfs), intercambiar carpetas
  (`root` ↔ `.oldrestore`, patrón ya usado por el instalador) y limpiar.
- Almacenamiento: la app declara `MANAGE_EXTERNAL_STORAGE`; sin ese permiso
  (`AllFilesAccess`) la carpeta visible es el `externalFilesDir` de la app.
  La UI muestra qué carpeta se está usando y permite conceder el permiso.

## Implementación

- `runtime/LinuxArchives.kt`: carpeta `linuxdesk/{runtime,desktop,backups}`
  en `/sdcard` (o almacenamiento de la app), copia conservada tras instalar si
  el toggle está activo, `createBackup` (tar/tar.gz/tar.zst con progreso por
  bytes; symlinks conservados; sockets/fifos salteados; escribe a `.part` y
  renombra), `restoreBackup` (extrae, valida `.version`, intercambia, no corre
  con sesión activa), `installRuntimeFile`/`installDesktopFile` (verifican SHA
  con progreso, copian a caché y reutilizan los instaladores).
- Pestaña **Linux** en Configuración (`DesktopOnlyActivity`): carpeta activa y
  botón de permiso si falta; toggle “Conservar archivos descargados”; botones
  para elegir runtime/escritorio con el explorador; lista de archivos guardados
  con botón Instalar; selector de formato; “Crear copia de seguridad” (deshabilitado
  sin sistema instalado); lista de backups con tamaño/fecha y Restaurar
  (con confirmación); “Elegir archivo de copia…” por explorador. Progreso
  lineal con % y texto de etapa para todas las operaciones.
- Nombres de backup: `linuxdesk-AAAAMMDD-HHMMSS.<tar|tar.gz|tar.zst>` en
  `linuxdesk/backups/`.

## Casos

| Caso | Comportamiento |
|---|---|
| Toggle conservar apagado (default) | Igual que antes: el archivo se borra tras instalar |
| Toggle encendido | Copia a `linuxdesk/runtime/` y `linuxdesk/desktop/` al terminar bien |
| Sin permiso de todos los archivos | Se usa `<app>/files/linuxdesk/` y la UI lo indica con botón para dar el permiso |
| Archivo elegido con SHA distinto | Error claro, no se instala nada (no pisa el sistema) |
| Backup sin `.version` | Se rechaza antes de tocar el sistema actual |
| Restaurar con la sesión abierta | Bloqueado con aviso (“cierra la sesión primero”) |
| Crear backup sin sistema | Botón deshabilitado con la explicación |
| Proceso cancelado a mitad de backup | Queda solo el `.part`, que no aparece en la lista |

## Pendiente de verificación en dispositivo

La compilación pasa; falta recorrer en el teléfono: crear una copia con el
sistema instalado, restaurarla, e instalar runtime/escritorio desde los
archivos conservados. El teléfono de pruebas estaba reservado por otra
sesión al terminar esta ronda.
