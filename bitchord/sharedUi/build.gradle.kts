import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// HyDra: módulo :bitchordSharedUi (antes BitChord :sharedUi).
// Migrado a com.android.kotlin.multiplatform.library (AGP 9) y alineado con las
// versiones de Compose Multiplatform del host para no duplicar runtimes.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "com.music.bitchord.sharedui"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26
        // Necesario para empaquetar composeResources en assets del APK.
        androidResources.enable = true
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
    }

    applyDefaultHierarchyTemplate()

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        val jvmSharedMain by creating {
            dependsOn(commonMain.get())
        }
        androidMain.get().dependsOn(jvmSharedMain)

        commonMain.dependencies {
            api(project(":bitchordShared"))
            api(libs.runtime)
            api(libs.foundation)
            api("org.jetbrains.compose.animation:animation:${libs.versions.compose.get()}")
            api(libs.ui)
            api(libs.material3)
            api("org.jetbrains.compose.material:material-icons-extended:1.7.3")
            api(libs.components.resources)
            api("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
            api(libs.coil)
            api("dev.chrisbanes.haze:haze:1.3.1")
            api("dev.chrisbanes.haze:haze-materials:1.3.1")
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
        androidMain.dependencies {
            implementation(libs.activity)
            implementation(libs.androidx.core.ktx)
            implementation("androidx.appcompat:appcompat:1.7.0")
            implementation("androidx.palette:palette-ktx:1.0.0")
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "com.music.bitchord.sharedui.resources"
    generateResClass = always
}
