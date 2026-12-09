# hydra-bridge: R8 solo recorta; no renombra nada.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,Exceptions,*Annotation*

# ---- API pública que llama Sketchware ----
-keep public class com.guchidevstudio.hydra.bridge.HydraApi { public *; }
-keep public interface com.guchidevstudio.hydra.bridge.HydraCallback { *; }
-keep class com.guchidevstudio.hydra.bridge.HydraBridgeConfig { *; }

# ---- Modelos serializados por reflexión (Json.kt): todos los campos ----
-keepclassmembers class com.guchidevstudio.hydra.data.** { <fields>; }
-keep @kotlinx.serialization.Serializable class com.guchidevstudio.hydra.** { *; }

# ---- PoToken: el JavaScript del WebView llama a estos métodos ----
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# ---- Motores de script y extractores (reflexión / JNI) ----
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.** { *; }
-keep class org.schabi.newpipe.** { *; }
-keep class com.grack.nanojson.** { *; }
-keep class org.jsoup.** { *; }
-keep class com.metrolist.** { *; }
-keep class com.dokar.quickjs.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }

# ---- Serialización / red ----
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }
-keep class io.ktor.** { *; }

# ---- APIs solo-JVM referenciadas por Rhino/Ktor/NewPipe ----
-dontwarn java.beans.**
-dontwarn java.lang.management.**
-dontwarn javax.el.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn org.ietf.jgss.**
-dontwarn org.slf4j.**
-dontwarn com.google.re2j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-ignorewarnings
