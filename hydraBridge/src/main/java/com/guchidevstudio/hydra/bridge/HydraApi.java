package com.guchidevstudio.hydra.bridge;

import android.content.Context;
import android.media.MediaPlayer;
import android.net.Uri;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Fachada pública del puente HyDra. Solo tipos Java/Android en las firmas:
 * el compilador ECJ de Sketchware la resuelve sin ver Kotlin ni ktor.
 *
 * Filtros de búsqueda: ALL, SONGS, VIDEOS, ALBUMS, ARTISTS, PLAYLISTS.
 */
public final class HydraApi {
    private HydraApi() {}

    /** Llamar una vez, en onCreate de la primera Activity (o en la Application). */
    public static void init(Context context) { BridgeCore.INSTANCE.init(context); }

    /** Idioma de los resultados (ej. "es"). null = idioma del sistema. */
    public static void setLanguage(String language) { BridgeCore.INSTANCE.setLanguage(language); }

    /** Techo de calidad de audio en kbps (0 = sin límite). */
    public static void setMaxKbps(int kbps) { BridgeCore.INSTANCE.setMaxKbps(kbps); }

    /** Activa trazas en logcat (etiquetas de Hydra). */
    public static void setDebug(boolean debug) { HydraBridgeConfig.setDebug(debug); }

    /** Cancela todas las peticiones en curso; sus callbacks no se llaman. */
    public static void cancelAll() { BridgeCore.INSTANCE.cancelAll(); }

    // ---------------------------------------------------------------- búsqueda
    /** Array de resultados; cada uno lleva "type": "TopTrack"/"Track" (con "song") o "Browse" (con "item": álbum, artista o playlist). */
    public static void search(String query, String filter, HydraCallback cb) { BridgeCore.INSTANCE.search(query, filter, cb); }
    /** Objeto con resultados + "continuation" para paginar. */
    public static void searchPage(String query, String filter, HydraCallback cb) { BridgeCore.INSTANCE.searchPage(query, filter, cb); }
    public static void searchMore(String continuation, String filter, HydraCallback cb) { BridgeCore.INSTANCE.searchMore(continuation, filter, cb); }
    /** Array de strings. */
    public static void suggestions(String input, HydraCallback cb) { BridgeCore.INSTANCE.suggestions(input, cb); }

    // ---------------------------------------------------------------- explorar
    public static void home(HydraCallback cb) { BridgeCore.INSTANCE.home(cb); }
    public static void homeMore(String continuation, HydraCallback cb) { BridgeCore.INSTANCE.homeMore(continuation, cb); }
    public static void quickPicks(HydraCallback cb) { BridgeCore.INSTANCE.quickPicks(cb); }
    public static void moods(HydraCallback cb) { BridgeCore.INSTANCE.moods(cb); }
    public static void moodShelves(String browseId, String params, HydraCallback cb) { BridgeCore.INSTANCE.moodShelves(browseId, params, cb); }

    // ------------------------------------------------- artistas, álbumes, listas
    public static void artist(String browseId, HydraCallback cb) { BridgeCore.INSTANCE.artist(browseId, cb); }
    /** Devuelve {"browseId": "..."} o {"browseId": null}. */
    public static void artistByName(String name, HydraCallback cb) { BridgeCore.INSTANCE.artistByName(name, cb); }
    /** Álbum o playlist: {"songs":[...], "continuation":..., "suggested":[...]}. */
    public static void browse(String browseId, HydraCallback cb) { BridgeCore.INSTANCE.browse(browseId, cb); }
    public static void browseMore(String continuation, HydraCallback cb) { BridgeCore.INSTANCE.browseMore(continuation, cb); }
    /** Todas las canciones de un álbum/playlist (sigue las continuaciones). */
    public static void browseAll(String browseId, HydraCallback cb) { BridgeCore.INSTANCE.browseAll(browseId, cb); }
    public static void playlistEntries(String browseId, HydraCallback cb) { BridgeCore.INSTANCE.playlistEntries(browseId, cb); }

    // ------------------------------------------------------------------ pistas
    /** Cola de radio a partir de una canción. */
    public static void radio(String videoId, HydraCallback cb) { BridgeCore.INSTANCE.radio(videoId, cb); }
    /** Metadatos completos de la pista (artista, álbum, enlaces). */
    public static void track(String videoId, HydraCallback cb) { BridgeCore.INSTANCE.track(videoId, cb); }
    /** {"url": "...", "headers": {...}} listo para reproducir. */
    public static void stream(String videoId, HydraCallback cb) { BridgeCore.INSTANCE.stream(videoId, cb); }
    /** {"source": "LRC_LIB", "lines": [{"timeMs":..., "text":..., "words":[...]}, ...]} o error si no hay letra. */
    public static void lyrics(String videoId, String title, String artist, long durationMs, HydraCallback cb) {
        BridgeCore.INSTANCE.lyrics(videoId, title, artist, durationMs, cb);
    }

    // --------------------------------------------------------------- utilidades
    /** Carga en un MediaPlayer el JSON devuelto por {@link #stream}, con sus cabeceras. Luego prepareAsync(). */
    public static void setDataSource(Context context, MediaPlayer player, String streamJson) throws Exception {
        JSONObject o = new JSONObject(streamJson);
        Map<String, String> headers = new HashMap<>();
        JSONObject h = o.optJSONObject("headers");
        if (h != null) {
            Iterator<String> keys = h.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                headers.put(k, h.getString(k));
            }
        }
        player.setDataSource(context, Uri.parse(o.getString("url")), headers);
    }

    /** Versión de la librería. */
    public static String version() { return "hydra-bridge 1.0.0"; }
}
