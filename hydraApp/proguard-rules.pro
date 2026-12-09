# HyDra host. Las reglas de Metrolist y BitChord llegan como consumerProguardFiles.
-keepattributes SourceFile,LineNumberTable
-dontobfuscate

# Puntos de entrada propios (referenciados por nombre desde el manifest y desde Sketchware).
-keep class com.hydra.music.** { *; }

# BitChord arranca como delegado dentro de HydraApplication.
-keep class com.music.bitchord.BitChordApplication { *; }
