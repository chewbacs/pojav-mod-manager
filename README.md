# Mods para Pojav

**Descargar:** https://github.com/chewbacs/pojav-mod-manager/releases/latest/download/pojav-mods.apk

App Android para buscar e instalar mods de Minecraft (Modrinth y CurseForge) directo en la
carpeta de PojavLauncher, con sus dependencias obligatorias (las que declara el sitio y también las
que el propio jar declara en `mods.toml` / `fabric.mod.json`).

## Cómo llega a la carpeta de Pojav
PojavLauncher expone su carpeta de juego como `DocumentsProvider` (`FolderProvider`, con
`FLAG_SUPPORTS_IS_CHILD`). La app pide esa carpeta una vez con el selector del sistema
(`ACTION_OPEN_DOCUMENT_TREE`), guarda el permiso y escribe en `<gameDir>/mods/`.
Los perfiles salen de `.minecraft/launcher_profiles.json`: `lastVersionId` da la versión y el
loader, y `gameDir` (relativo a la raíz de Pojav, con o sin `pojav://`) la instancia.

## Instalaciones y actualizaciones
La pantalla principal lista cada carpeta de juego distinta (la `.minecraft` principal, el `gameDir`
de cada perfil y `custom_instances/`), con sus perfiles. Dentro de una, cada `.jar` de `mods/` se
identifica por SHA-1 en Modrinth (`/version_files`) o por fingerprint (MurmurHash2 sin espacios)
en CurseForge, y las actualizaciones salen de `/version_files/update` (Modrinth) o del archivo más
nuevo compatible (CurseForge). Lo no identificado se nombra con `fabric.mod.json` / `mods.toml`.

## CurseForge
Necesita una API key propia (console.curseforge.com), que se ingresa en Ajustes y queda solo en
el teléfono. Los mods cuyo autor bloquea la distribución por terceros (`downloadUrl` nulo) se
ofrecen para abrir en la web.

## Compilar
Requiere JDK 21 y Android SDK (platform 36).

```bash
export JAVA_HOME=~/.local/opt/jdk-21.0.13.1+2 ANDROID_HOME=~/Android/Sdk
./gradlew assembleRelease   # firma con keystore.properties + release.jks (no versionados)
./gradlew assembleDebug
```

## Publicar una versión (se actualiza sola)
La app consulta el último release de `chewbacs/pojav-mod-manager` (`updateRepo` en
`gradle.properties`) y, si su tag es mayor que su `versionName`, ofrece descargar la APK e
instalarla. Para publicar:

1. Subir `versionCode` y `versionName` en `app/build.gradle.kts`.
2. `./gradlew assembleRelease` (firmada con `release.jks`: **siempre la misma llave**, si no
   Android no instala encima).
3. Subir la APK dos veces: con versión y con nombre fijo (el nombre fijo mantiene vivo el link de
   descarga directa):
   ```bash
   cp app/build/outputs/apk/release/app-release.apk /tmp/pojav-mods-X.Y.Z.apk
   cp app/build/outputs/apk/release/app-release.apk /tmp/pojav-mods.apk
   gh release create vX.Y.Z /tmp/pojav-mods-X.Y.Z.apk /tmp/pojav-mods.apk --notes "..."
   ```

La fuente de los títulos es Pixelify Sans (SIL OFL 1.1, ver `FONT_LICENSE_OFL.txt`).
