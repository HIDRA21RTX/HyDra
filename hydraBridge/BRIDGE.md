# hydra-bridge — GuChiDevStudio Hydra: datos para Sketchware-Pro

Librería sin interfaz. Expone la capa de contenido de YouTube Music sobre
`innertubex`: búsqueda, home, artistas, álbumes, playlists,
radio, URL de audio (con PoToken BotGuard) y letras de 14 proveedores
(LrcLib, KuGou, BetterLyrics, SimpMusic, LyricsPlus, Unison, Genius, YouTube...).

## 1A. Instalar desde Sketchware (descargador de librerías)

Requiere que el repositorio GitHub sea público (raw.githubusercontent.com no sirve repos privados).

1. Editar `/storage/emulated/0/.sketchware/libs/repositories.json` y añadir al array:
   ```json
   {"url": "https://raw.githubusercontent.com/HIDRA21RTX/HyDra/maven", "name": "HyDra"}
   ```
2. Sketchware → proyecto → Library Manager → Local Library → Download (icono de descarga).
3. Dependencia: `com.guchidevstudio.hydra:hydra-bridge:1.0.N` (N = número de la última ejecución verde; ver
   `https://raw.githubusercontent.com/HIDRA21RTX/HyDra/maven/README.md`).
4. Activar "Skip dependencies" no es necesario: el POM no declara ninguna.
5. Sketchware descarga el AAR, lo dexa en el teléfono y crea
   `local_libs/hydra-bridge-v1.0.N-api<minSdk>/`. Activarla en el proyecto.

## 1B. Instalar manualmente (ZIP del workflow)

1. GitHub → Actions → **HyDra Bridge -> Sketchware** → última ejecución verde → Artifacts → `hydra-bridge`.
2. Con ZArchiver: descomprimir el ZIP descargado y luego `hydra-bridge.zip`.
3. Mover la carpeta `hydra-bridge/` completa a
   `/storage/emulated/0/.sketchware/libs/local_libs/hydra-bridge/`
   Debe quedar así:
   ```
   local_libs/hydra-bridge/classes.dex
   local_libs/hydra-bridge/classes2.dex ... classesN.dex
   local_libs/hydra-bridge/classes.jar
   local_libs/hydra-bridge/jni/<abi>/*.so   (si existe)
   local_libs/hydra-bridge/assets/          (si existe)
   ```

## 2. Configurar el proyecto Sketchware

| Ajuste | Valor |
|---|---|
| Library Manager → Local Library | activar `hydra-bridge` |
| Permission Manager | `INTERNET`, `ACCESS_NETWORK_STATE` |
| Build settings → minSdk | 26 |
| Excluded built-in libraries | `okhttp`, `okio`, `kotlin-stdlib` (si aparecen en la lista) |

## 3. Uso (bloque "add source directly")

En `onCreate`:
```java
com.guchidevstudio.hydra.bridge.HydraApi.init(this);
com.guchidevstudio.hydra.bridge.HydraApi.setLanguage("es");
```

Buscar canciones y cargar un ListView con `listmap` (ArrayList<HashMap<String, Object>>):
```java
com.guchidevstudio.hydra.bridge.HydraApi.search(edittext1.getText().toString(), "SONGS", new com.guchidevstudio.hydra.bridge.HydraCallback() {
    @Override
    public void onResult(String json) {
        listmap = new Gson().fromJson(json, new TypeToken<ArrayList<HashMap<String, Object>>>(){}.getType());
        listview1.setAdapter(new Listview1Adapter(listmap));
    }
    @Override
    public void onError(String message) {
        SketchwareUtil.showMessage(getApplicationContext(), message);
    }
});
```
Cada elemento: `{"type":"Track","song":{"videoId","title","artist","thumbnailUrl","durationText","artistId","albumId","albumName",...}}`
o `{"type":"Browse","item":{"title","subtitle","thumbnailUrl","videoId","browseId",...}}`.
En el adapter: `HashMap<String,Object> song = (HashMap<String,Object>) ((Map) listmap.get(_position).get("song"));`
(Gson entrega `LinkedTreeMap`, que es `Map`).

Reproducir:
```java
com.guchidevstudio.hydra.bridge.HydraApi.stream(videoId, new com.guchidevstudio.hydra.bridge.HydraCallback() {
    @Override
    public void onResult(String json) {
        try {
            mp = new MediaPlayer();
            com.guchidevstudio.hydra.bridge.HydraApi.setDataSource(getApplicationContext(), mp, json);
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer p) { p.start(); }
            });
            mp.prepareAsync();
        } catch (Exception e) {
            SketchwareUtil.showMessage(getApplicationContext(), e.toString());
        }
    }
    @Override
    public void onError(String message) {
        SketchwareUtil.showMessage(getApplicationContext(), message);
    }
});
```

## 4. API completa (`com.guchidevstudio.hydra.bridge.HydraApi`, todo estático)

Todas las respuestas llegan en el hilo principal por `HydraCallback.onResult(String json)` / `onError(String)`.

| Método | Respuesta |
|---|---|
| `init(Context)` | — |
| `setLanguage(String)` / `setMaxKbps(int)` / `setDebug(boolean)` / `cancelAll()` | — |
| `search(query, filter, cb)` | array de resultados. filter: ALL, SONGS, VIDEOS, ALBUMS, ARTISTS, PLAYLISTS |
| `searchPage(query, filter, cb)` / `searchMore(continuation, filter, cb)` | página + `continuation` |
| `suggestions(input, cb)` | array de strings |
| `home(cb)` / `homeMore(continuation, cb)` | `{"shelves":[{"title","items":[...]}],"continuation"}` |
| `quickPicks(cb)` | array de canciones |
| `moods(cb)` / `moodShelves(browseId, params, cb)` | secciones de géneros/estados de ánimo |
| `artist(browseId, cb)` | página del artista |
| `artistByName(name, cb)` | `{"browseId": ...}` |
| `browse(browseId, cb)` / `browseMore(continuation, cb)` | álbum/playlist: `{"songs","continuation","suggested"}` |
| `browseAll(browseId, cb)` / `playlistEntries(browseId, cb)` | array de canciones completo |
| `radio(videoId, cb)` | array de canciones (cola de radio) |
| `track(videoId, cb)` | canción con artista/álbum resueltos |
| `stream(videoId, cb)` | `{"videoId","url","headers":{...}}` |
| `lyrics(videoId, title, artist, durationMs, cb)` | `{"source","lines":[{"timeMs","text","words":[...]}]}` |
| `setDataSource(Context, MediaPlayer, streamJson)` | carga el stream con sus cabeceras |

## Proyecto de prueba (HyDraTest.swb)

Cada build publica `https://raw.githubusercontent.com/HIDRA21RTX/HyDra/maven/sketchware/HyDraTest.swb`.
El `.swb` lleva la librería dentro (`local_libs/HyDraBridge-v<versión>/`): al restaurarlo,
Sketchware pregunta si restaura las librerías locales; responder SÍ. No hace falta descargar
nada desde el descargador de librerías para este proyecto.
