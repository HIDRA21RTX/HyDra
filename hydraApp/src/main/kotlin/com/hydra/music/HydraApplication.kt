package com.hydra.music

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import com.metrolist.android.App
import com.music.bitchord.BitChordApplication
import java.io.File

/**
 * Application único de HyDra.
 *
 * - Extiende App de Metrolist: su código hace `application as App` en servicios y actividades.
 * - Arranca BitChordApplication como delegado en el proceso principal.
 * - Implementa Configuration.Provider: BitChord retira el inicializador automático de
 *   WorkManager en su manifest, y ambas apps usan WorkManager.
 * - Une los componentes Coil de ambas apps en el ImageLoader único del proceso.
 *
 * Sin referencias a R: este módulo se compila contra R final y la exportación a
 * Sketchware sustituye los R por stubs.
 */
class HydraApplication :
    App(),
    Configuration.Provider {
    private val bitChord = BitChordApplication()

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        if (!isMainProcess()) return
        registerActivityLifecycleCallbacks(PlayerRouterCallbacks)
        bitChord.bootInside(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val base = super.newImageLoader(context)
        val components =
            base.components
                .newBuilder()
                .apply { BitChordApplication.addImageComponents(this) }
                .build()
        return base.newBuilder().components(components).build()
    }

    private fun isMainProcess(): Boolean {
        val process =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Application.getProcessName()
            } else {
                File("/proc/self/cmdline").readText().substringBefore('\u0000')
            }
        return process == packageName
    }

    private object PlayerRouterCallbacks : ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: Activity) = HydraPlayerRouter.remember(activity)

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

        override fun onActivityStarted(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivityStopped(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}
