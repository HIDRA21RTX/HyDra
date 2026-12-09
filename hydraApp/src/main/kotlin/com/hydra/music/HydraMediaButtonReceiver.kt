package com.hydra.music

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Sustituye a androidx.media3.session.MediaButtonReceiver.
 *
 * El de media3 exige exactamente un MediaSessionService/MediaLibraryService en el
 * paquete y lanza IllegalStateException con dos (MusicService de Metrolist y
 * PlaybackService de BitChord). Este receptor reenvía el evento al servicio del
 * último reproductor usado; MediaSessionService.onStartCommand procesa ACTION_MEDIA_BUTTON.
 */
class HydraMediaButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MEDIA_BUTTON) return
        val service = Intent(intent).setComponent(ComponentName(context.packageName, HydraPlayerRouter.lastService(context)))
        try {
            ContextCompat.startForegroundService(context, service)
        } catch (e: RuntimeException) {
            Log.w("HydraMediaButton", "No se pudo iniciar ${service.component}", e)
        }
    }
}
