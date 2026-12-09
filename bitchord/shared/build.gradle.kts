import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// HyDra: módulo :bitchordShared (antes BitChord :shared).
// Migrado de com.android.library + androidTarget() (no soportado en AGP 9) a
// com.android.kotlin.multiplatform.library, igual que :shared de Metrolist.
// El target jvm de escritorio se elimina: HyDra solo produce Android.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

val innerTubeXVersion = providers.gradleProperty("innerTubeXVersion").get()

kotlin {
    android {
        namespace = "com.music.bitchord.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        val jvmSharedMain by creating {
            dependsOn(commonMain.get())
            dependencies {
                compileOnly("com.microsoft.onnxruntime:onnxruntime:1.20.0")
                api(libs.ktor.client.core)
                api(libs.ktor.client.okhttp)
                api(libs.ktor.client.websockets)
                api(libs.ktor.client.content.negotiation)
                api(libs.ktor.serialization.json)
                api(libs.kotlinx.serialization.json)
                api(libs.kotlinx.coroutines.core)
                api("org.jsoup:jsoup:1.22.2")
                // Misma innertubex que Metrolist: una sola copia de las clases en el DEX.
                api("com.github.MetrolistGroup.innertubex:innertubex:$innerTubeXVersion")
                compileOnly("com.github.TeamNewPipe:NewPipeExtractor:v0.26.3")
            }
        }
        androidMain.get().dependsOn(jvmSharedMain)

        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
    }
}
