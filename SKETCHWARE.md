# HyDra: Metrolist + BitChord en un solo proyecto, empaquetado para Sketchware-Pro

## 1. Estructura del proyecto unificado

```
HyDra/
├── settings.gradle.kts        build host (toolchain de Metrolist: Gradle 9.9.3, AGP 9.5.3, Kotlin 2.5.0, JDK 25)
├── build.gradle.kts           pins de versión únicos: media3, ktor, coil3, innertubex
├── androidApp/                Metrolist  -> com.android.library  (namespace com.metrolist.android)
├── shared/ opusDecoder/ listenTogetherProto/   Metrolist (sin cambios)
├── bitchord/
│   ├── app/                   BitChord   -> com.android.library  (:bitchord, namespace com.music.bitchord)
│   ├── shared/                :bitchordShared   (KMP migrado a com.android.kotlin.multiplatform.library)
│   ├── sharedUi/              :bitchordSharedUi (KMP migrado, compose resources)
│   ├── native/ wearos/protocol/
└── hydraApp/                  APLICACIÓN host com.hydra.music
    ├── HydraApplication       extiende App (Metrolist) + arranca BitChordApplication como delegado
    ├── HubActivity            selector Metrolist / BitChord (sin recursos)
    ├── HydraMediaButtonReceiver  sustituye al de media3 (2 MediaSessionService en un paquete)
    └── exportSketchware       genera la librería local de Sketchware
```

Conflictos resueltos en la fusión:

| Conflicto | Solución |
|---|---|
| Dos `Application` | `HydraApplication : App` (Metrolist hace `application as App`); BitChord arranca con `bootInside()` |
| WorkManager sin inicializador (BitChord lo retira) | `HydraApplication : Configuration.Provider` |
| Dos `SingletonImageLoader.Factory` | ImageLoader de Metrolist + componentes Coil de BitChord |
| 35 recursos con el mismo nombre | BitChord renombrado con prefijo `bc_` (ficheros, valores y referencias en código) |
| FileProvider con la misma autoridad y distinto XML | un provider, `@xml/hydra_file_paths` = unión |
| `com.google.android.gms.car.application` doble | prevalece el de Metrolist (tiene CarAppService) |
| `MediaButtonReceiver` de media3 con 2 servicios | `HydraMediaButtonReceiver` enruta al último reproductor usado |
| Lanzadores por defecto de ambas apps | apagados; el lanzador es HyDra |
| innertubex `v0.7.0` (BitChord) vs commit de Metrolist | una sola versión: `innerTubeXVersion` de gradle.properties |
| media3 1.11 vs 1.12-rc01, ktor 3.5.2 vs 3.6.2, coil 3.0.4 vs 3.6.3 | versión única por familia (root build.gradle.kts) |
| BitChord KMP con `com.android.library` (no soportado en AGP 9) | migrado a `com.android.kotlin.multiplatform.library` |
| Actualizadores internos | Metrolist `UPDATER_ENABLED=false` |

## 2. Compilar en Android Studio (Windows)

Requisitos: JDK 25 (el build lo exige), Android SDK Platform 37.2 y 36, NDK `30.0.16248370`, CMake 3.22.1, Build-Tools.

```bat
cd HyDra
gradlew.bat :hydraApp:assembleRelease
adb install -r hydraApp\build\outputs\apk\release\hydraApp-release.apk
```

El APK firmado con la clave debug valida la fusión: abre HyDra, entra a Metrolist y a BitChord.

## 3. Generar la librería Sketchware

```bat
gradlew.bat :hydraApp:exportSketchware
```

Salida en `hydraApp\build\outputs\sketchware\`:

```
hydra-core/                    -> librería local completa
    classes.dex … classesN.dex  código de Metrolist + BitChord + dependencias + desugaring (R8)
    classes.jar                 recursos Java (META-INF/services, etc.). Sketchware los mete en el APK
    res/                        recursos Android fusionados (validados con AAPT2)
    assets/                     composeResources de ambas apps, po_token.html, ...
    jni/<abi>/*.so              opus, ffmpeg, bitchord_*, onnxruntime, quickjs, sentry, ...
    AndroidManifest.xml         manifest fusionado (referencia)
sketchware-config/
    app_components.txt          componentes de <application> (actividades, servicios, providers, receivers)
    attributes.json             permisos + atributos de <application> + <queries>/<permission>/<uses-feature>
    android.jar                 android.jar con el que se validaron los recursos
    MainActivity_onCreate.java  código del lanzador
    project-settings.txt        ajustes exactos del proyecto Sketchware
mapping.txt                     mapa R8
```

Cómo funciona el truco de los R: el código de las librerías lee `R` en tiempo de ejecución (`sget`).
La exportación elimina todas las clases `R` y genera stubs (`androidx.appcompat.R.attr.x = com.hydra.music.R.attr.x`).
Sketchware genera `com.hydra.music.R` al compilar `res/`, y los stubs toman sus IDs reales en el arranque.
Por eso el paquete del proyecto Sketchware **tiene que ser `com.hydra.music`**.

Propiedades (gradle.properties o `-P`):

| Propiedad | Defecto | Uso |
|---|---|---|
| `hydra.sw.shrink` | `true` | `false` = D8 sin R8 (DEX más grande, sin riesgo de reglas keep) |
| `hydra.sw.androidJarApi` | `36` | android.jar para validar y para Sketchware |
| `hydra.sw.targetSdk` | `36` | targetSdk de la validación |
| `hydra.sw.dexHeap` | `6g` | heap de R8/D8 |

## 4. Integración en Sketchware-Pro (rutas exactas)

1. Crear proyecto nuevo: **package `com.hydra.music`**, nombre HyDra.
2. Copiar la librería:
   `hydra-core\` → `/storage/emulated/0/.sketchware/libs/local_libs/hydra-core/`
   (sin fichero `config`: no hace falta un R extra; los stubs usan el R de la app).
3. Copiar `sketchware-config\android.jar` → `/storage/emulated/0/.sketchware/libs/hydra-android.jar`.
4. Proyecto → **Library** → desactivar *AppCompat and Design*, Firebase, AdMob, Google Maps (cero librerías integradas: evita clases AndroidX duplicadas).
5. **Local Library Manager** → marcar `hydra-core`.
6. **Project settings**: minSdkVersion `26`, targetSdkVersion `36`, Application class `com.hydra.music.HydraApplication`.
7. **Build settings**: *android.jar path* = `/storage/emulated/0/.sketchware/libs/hydra-android.jar`; *No HTTP Legacy* = activado.
8. Manifest. Con el proyecto creado (su id es `<sc_id>`, p. ej. `601`):
   - `app_components.txt` → `/storage/emulated/0/.sketchware/data/<sc_id>/Injection/androidmanifest/app_components.txt`
   - `attributes.json` → `/storage/emulated/0/.sketchware/data/<sc_id>/Injection/androidmanifest/attributes.json`
9. MainActivity → evento `onCreate` → bloque *add source directly* con el contenido de `MainActivity_onCreate.java`.
10. Compilar en modo **debug** primero (minSdk ≥ 21: Sketchware añade los DEX sin fusionarlos, mínimo uso de memoria).

## 5. Checklist final

- [ ] `:hydraApp:assembleRelease` termina y el APK abre HubActivity.
- [ ] Metrolist abre, reproduce y descarga.
- [ ] BitChord abre, reproduce y descarga.
- [ ] `:hydraApp:exportSketchware` termina con "N DEX".
- [ ] Sketchware compila (debug), instala y abre MainActivity → HubActivity.
- [ ] Desde Sketchware: Metrolist y BitChord abren sin crash.
