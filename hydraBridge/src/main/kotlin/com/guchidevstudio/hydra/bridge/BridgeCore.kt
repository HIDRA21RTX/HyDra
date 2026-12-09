package com.guchidevstudio.hydra.bridge

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.webkit.CookieManager
import com.guchidevstudio.hydra.bridge.potoken.PoTokenWebView
import com.guchidevstudio.hydra.data.MonotonicClock
import com.guchidevstudio.hydra.data.TrackLog
import com.guchidevstudio.hydra.data.YtMusicRepository
import com.guchidevstudio.hydra.data.innertube.InnerTubeXResolver
import com.guchidevstudio.hydra.data.innertube.Innertube
import com.guchidevstudio.hydra.data.innertube.StreamResolver
import com.guchidevstudio.hydra.data.innertube.potoken.PoTokenGenerator
import com.guchidevstudio.hydra.data.lyrics.LyricsRepository
import com.guchidevstudio.hydra.data.model.SearchFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Motor del puente: inicializa la capa de datos de Hydra igual que
 * AndroidStreamHooks/HydraApplication y expone cada consulta como
 * corrutina en Dispatchers.IO con respuesta JSON en el hilo principal.
 */
object BridgeCore {
    private const val TAG = "HydraBridge"
    private val main = Handler(Looper.getMainLooper())
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.IO)
    private val started = AtomicBoolean(false)
    @Volatile private var language: String? = null
    @Volatile private var maxKbps: Int = 0

    fun init(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        MonotonicClock.nowMs = SystemClock::elapsedRealtime
        TrackLog.echo = { level, tag, message, error ->
            if (HydraBridgeConfig.debug) when (level) {
                'D' -> Log.d(tag, message, error)
                'I' -> Log.i(tag, message, error)
                'W' -> Log.w(tag, message, error)
                else -> Log.e(tag, message, error)
            }
        }
        Innertube.appLanguage = { language }
        StreamResolver.maxKbps = { maxKbps.takeIf { it > 0 } ?: Int.MAX_VALUE }
        StreamResolver.premiumAudio = { false }

        val prefs = app.getSharedPreferences("innertubex_player_config", Context.MODE_PRIVATE)
        val webViewSupported by lazy { runCatching { CookieManager.getInstance() }.isSuccess }
        val poTokens = PoTokenGenerator(
            createMinter = { PoTokenWebView.getNewPoTokenGenerator(app) },
            available = { webViewSupported },
        )
        InnerTubeXResolver.init(
            filesDir = app.filesDir,
            store = object : InnerTubeXResolver.ConfigStore {
                override fun getString(key: String): String? = prefs.getString(key, null)
                override fun getLong(key: String): Long? = if (prefs.contains(key)) prefs.getLong(key, 0L) else null
                override fun putString(key: String, value: String) = prefs.edit().putString(key, value).apply()
                override fun putLong(key: String, value: Long) = prefs.edit().putLong(key, value).apply()
            },
            poTokenProvider = poTokens.asTokenProvider(),
        )
    }

    fun setLanguage(value: String?) { language = value?.takeIf { it.isNotBlank() } }
    fun setMaxKbps(value: Int) { maxKbps = value }
    fun cancelAll() { job.cancelChildren() }

    private fun filterOf(name: String?): SearchFilter =
        SearchFilter.entries.firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) } ?: SearchFilter.ALL

    private fun call(cb: HydraCallback, name: String, block: suspend () -> Any?) {
        check(started.get()) { "HydraApi.init(context) no se ha llamado" }
        scope.launch {
            val out = try {
                Result.success(Json.encode(block()))
            } catch (e: CancellationException) {
                return@launch
            } catch (t: Throwable) {
                if (HydraBridgeConfig.debug) Log.e(TAG, name, t)
                Result.failure(t)
            }
            main.post {
                out.fold(
                    onSuccess = { cb.onResult(it) },
                    onFailure = { cb.onError(it.message ?: it.javaClass.simpleName) },
                )
            }
        }
    }

    fun search(query: String, filter: String?, cb: HydraCallback) =
        call(cb, "search") { YtMusicRepository.search(query, filterOf(filter)).getOrThrow() }

    fun searchPage(query: String, filter: String?, cb: HydraCallback) =
        call(cb, "searchPage") { YtMusicRepository.searchPage(query, filterOf(filter)).getOrThrow() }

    fun searchMore(token: String, filter: String?, cb: HydraCallback) =
        call(cb, "searchMore") { YtMusicRepository.searchContinuation(token, filterOf(filter)).getOrThrow() }

    fun suggestions(input: String, cb: HydraCallback) =
        call(cb, "suggestions") { YtMusicRepository.searchSuggestions(input).getOrThrow() }

    fun home(cb: HydraCallback) = call(cb, "home") { YtMusicRepository.home().getOrThrow() }

    fun homeMore(token: String, cb: HydraCallback) =
        call(cb, "homeMore") { YtMusicRepository.moreHome(token).getOrThrow() }

    fun quickPicks(cb: HydraCallback) = call(cb, "quickPicks") { YtMusicRepository.quickPicks().getOrThrow() }

    fun moods(cb: HydraCallback) = call(cb, "moods") { YtMusicRepository.moodAndGenres().getOrThrow() }

    fun moodShelves(browseId: String, params: String?, cb: HydraCallback) =
        call(cb, "moodShelves") { YtMusicRepository.moodGenreShelves(browseId, params).getOrThrow() }

    fun artist(browseId: String, cb: HydraCallback) =
        call(cb, "artist") { YtMusicRepository.artistPage(browseId).getOrThrow() }

    fun artistByName(name: String, cb: HydraCallback) =
        call(cb, "artistByName") { mapOf("browseId" to YtMusicRepository.findArtistPageId(name).getOrThrow()) }

    fun browse(browseId: String, cb: HydraCallback) =
        call(cb, "browse") { YtMusicRepository.browseSongs(browseId).getOrThrow() }

    fun browseMore(token: String, cb: HydraCallback) =
        call(cb, "browseMore") { YtMusicRepository.moreSongs(token).getOrThrow() }

    fun browseAll(browseId: String, cb: HydraCallback) =
        call(cb, "browseAll") { YtMusicRepository.allSongs(browseId).getOrThrow() }

    fun playlistEntries(browseId: String, cb: HydraCallback) =
        call(cb, "playlistEntries") { YtMusicRepository.playlistEntries(browseId).getOrThrow() }

    fun radio(videoId: String, cb: HydraCallback) =
        call(cb, "radio") { YtMusicRepository.radio(videoId).getOrThrow() }

    fun track(videoId: String, cb: HydraCallback) =
        call(cb, "track") { YtMusicRepository.trackLinks(videoId).getOrThrow() }

    fun stream(videoId: String, cb: HydraCallback) = call(cb, "stream") {
        val url = StreamResolver.resolve(videoId)
        mapOf("videoId" to videoId, "url" to url, "headers" to StreamResolver.mediaHeadersFor(url))
    }

    fun lyrics(videoId: String, title: String, artist: String, durationMs: Long, cb: HydraCallback) = call(cb, "lyrics") {
        LyricsRepository.lyrics(videoId = videoId, title = title, artist = artist, durationMs = durationMs)
            ?: throw NoSuchElementException("Sin letra para $title - $artist")
    }
}
