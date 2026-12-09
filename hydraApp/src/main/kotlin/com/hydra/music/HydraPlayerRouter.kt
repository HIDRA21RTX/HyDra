package com.hydra.music

import android.app.Activity
import android.content.Context

/**
 * Recuerda qué reproductor (Metrolist o BitChord) usó el usuario por última vez,
 * para enviar los botones multimedia al servicio correcto cuando no hay sesión activa.
 */
object HydraPlayerRouter {
    const val METROLIST_SERVICE = "com.metrolist.android.playback.MusicService"
    const val BITCHORD_SERVICE = "com.music.bitchord.playback.PlaybackService"
    private const val PREFS = "hydra_player_router"
    private const val KEY_LAST = "last_service"

    fun remember(activity: Activity) {
        val name = activity.javaClass.name
        val service =
            when {
                name.startsWith("com.metrolist.") -> METROLIST_SERVICE
                name.startsWith("com.music.bitchord.") -> BITCHORD_SERVICE
                else -> return
            }
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_LAST, null) != service) prefs.edit().putString(KEY_LAST, service).apply()
    }

    fun lastService(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST, null) ?: METROLIST_SERVICE
}
