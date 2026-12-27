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

## Mods propios
«Mis mods» (en «Agregar») lista los `.jar` del repo público `chewbacs/pojav-mods` (`OwnMods.REPO`), en una
carpeta por loader y versión: `forge-1.20.1/mi-mod-1.2.jar`. El mod se reconoce por el nombre del archivo
y se ofrece como actualización si el número de versión es mayor.

En «Agregar», «Cargar mis mods (.jar)» copia a `mods/` uno o varios `.jar` elegidos con el selector
del sistema. Si ya hay uno con el mismo nombre de archivo o el mismo id de mod, lo reemplaza (queda
en el punto para volver atrás). Instala las dependencias que el jar declara y avisa si es de otro loader.

## Volver atrás, mundos y servidor
- **Volver a como estaba:** antes de instalar, actualizar, reparar, borrar o activar/desactivar se
  guarda un punto en `<gameDir>/.pojavmods-backups/<fecha>/` (`punto.json` con la lista de jars +
  copia solo de los jars que se reemplazan o borran). Se guardan los últimos 5; volver consume el punto.
- **Mundos:** antes de cambiar la versión de un mod se cruza con la lista de mods que Forge guarda en
  cada `level.dat`; si un mundo se guardó con otra versión mayor o con una más nueva, se avisa
  nombrando el mundo y no se sigue sin confirmar.
- **Crear mundo plano:** en la pestaña Mundos, «+ Crear mundo» escribe `saves/<nombre>/level.dat`
  (sin pisar uno existente: agrega « (2)») con un generador `minecraft:flat` y plantillas (plano
  clásico, sueño redstone, solo piedra, desierto, océano, vacío, personalizado con capas). Sirve
  cuando el «Superplano» del juego no sale plano por mods de terreno. La base es el `level.dat` del
  mundo más reciente de esa misma versión (hereda la versión y los datapacks de los mods; se quitan
  el jugador, `fml` y el combate del End) o, si no hay, uno 1.20.1 hecho con el servidor vanilla
  (`app/src/main/resources/worldgen/`). Las plantillas se validaron abriendo cada mundo con el
  servidor 1.20.1: `./gradlew testDebugUnitTest -Pworldmaker.out=<dir>` deja los `level.dat`.
- **Servidor (AutoModpack):** AutoModpack y los jars de `automodpack/modpacks/*/mods/` quedan como
  «Del servidor» (fuera de Actualizar todo). Se puede crear un perfil para un jugador (copia del
  perfil en `launcher_profiles.json`, respaldado antes, con `gameDir` en `custom_instances/`); la
  sugerencia es una fila que se expande, se descarta con «No mostrar más» (se reactiva en Ajustes) y
  no aparece si ese perfil ya existe. Se
  avisa antes de instalar en el perfil del servidor un mod que el servidor no tiene.
- **Dependencias aprendidas:** cuando el log muestra que a un mod le falta otro que no declara
  (`NoClassDefFoundError`), se recuerda y se instala junto con ese mod la próxima vez.

## Modo liviano (teléfonos lentos)
En la pestaña Mods de cada instalación, una fila «⚡ Modo liviano» con un interruptor general
(texturas + ajustes; al apagar, apaga también los mods) y, al abrirla, uno por parte. Antes de cada
cambio se guarda el punto de restauración de siempre. Estado en `<gameDir>/.pojavmods-liviano.json`.
- **Texturas livianas:** genera en el teléfono `resourcepacks/pojavmods-liviano.zip` (pack_format
  15) con las texturas de `block/`, `item/`, `entity/`, `particle/`, `painting/` y `models/armor/`
  a la mitad (16×16 → 8×8), sacadas del `versions/<mc>/<mc>.jar` de `.minecraft` y de los jars de
  `mods/` (y de la carpeta de AutoModpack); los mods ganan sobre vanilla. No se tocan GUI, fuentes,
  colormaps, paletas ni cielo. Las animadas llevan su `.mcmeta` (con `width`/`height` a la mitad;
  si quedaran impares, esa textura se omite). Lo hace un trabajo de WorkManager en primer plano
  (notificación; se puede salir de la app o cancelar, y el paquete anterior queda intacto). Se
  activa arriba de todo en `resourcePacks` de `options.txt`; apagarlo solo lo saca de la lista.
  Si los jars cambiaron, al encenderlo se rehace; también hay «Rehacer». Es un zip (un solo archivo)
  porque crear miles de archivos por SAF sería lentísimo. PNG propio en Kotlin (`Png.kt`, lee todos
  los formatos) para que corra igual en el teléfono y en las pruebas.
  Validar con jars reales: `./gradlew testDebugUnitTest -Pliviano.jars=<dir> -Pliviano.out=<zip>`
  (el jar del juego debe llamarse `client*.jar` para ir al final).
- **Ajustes rápidos:** distancia 6 / simulación 5, gráficos rápidos, sin nubes ni sombras,
  partículas mínimas, sin iluminación suave, mipmap 0, entidades al 50 %, mezcla de biomas 0,
  sin vsync, 30 FPS. Copia completa en `options.txt.antes-del-modo-liviano` (una vez) y, al apagar,
  se devuelven solo esas claves a su valor anterior (lo demás que la persona cambió se respeta).
- **Mods de rendimiento (Modrinth):** FerriteCore, ModernFix y EntityCulling marcados;
  ImmediatelyFast y Embeddium como «experimental» (sin marcar: no verificados con LTW/Mali). En el
  perfil del servidor se avisa que pueden chocar con AutoModpack. Al apagar quedan `.disabled`
  (nunca se borran) y al encender otra vez se reactivan sin bajarlos de nuevo.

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
