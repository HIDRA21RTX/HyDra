package com.hydra.bridge

/** Sustituye a BuildConfig.DEBUG de BitChord dentro del puente. */
object HydraBridgeConfig {
    @JvmStatic
    @Volatile
    var debug: Boolean = false
}
