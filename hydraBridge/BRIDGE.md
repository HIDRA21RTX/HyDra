# hydra-bridge — datos de Metrolist + BitChord para Sketchware-Pro

Librería sin interfaz. Expone la capa de contenido de BitChord sobre la misma
`innertubex` que usa Metrolist: búsqueda, home, artistas, álbumes, playlists,
radio, URL de audio (con PoToken BotGuard) y letras de 14 proveedores
(LrcLib, KuGou, BetterLyrics, SimpMusic, LyricsPlus, Unison, Genius, YouTube...).

## 1. Instalar la librería (solo móvil)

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
com.hydra.bridge.HydraApi.init(this);
com.hydra.bridge.HydraApi.setLanguage("es");
```

Buscar canciones y cargar un ListView con `listmap` (ArrayList<HashMap<String, Object>>):
```java
com.hydra.bridge.HydraApi.search(edittext1.getText().toString(), "SONGS", new com.hydra.bridge.HydraCallback() {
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
com.hydra.bridge.HydraApi.stream(videoId, new com.hydra.bridge.HydraCallback() {
    @Override
    public void onResult(String json) {
        try {
            mp = new MediaPlayer();
            com.hydra.bridge.HydraApi.setDataSource(getApplicationContext(), mp, json);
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

## 4. API completa (`com.hydra.bridge.HydraApi`, todo estático)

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
