import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// HyDra :hydraData — capa de contenido (antes BitChord :shared), sin reproducción,
// sin Discord/Spotify/WebDAV/Listen Together/análisis ONNX: solo obtención de datos.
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
