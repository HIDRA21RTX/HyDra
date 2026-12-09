package com.guchidevstudio.hydra.bridge

/** Sustituye a BuildConfig.DEBUG de Hydra dentro del puente. */
object HydraBridgeConfig {
    @JvmStatic
    @Volatile
    var debug: Boolean = false
}
