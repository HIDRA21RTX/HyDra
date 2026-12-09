@file:Suppress("UnstableApiUsage")

val useLocalInnerTubeX = providers.gradleProperty("useLocalInnerTubeX").isPresent
val useMavenLocalInnerTubeX = providers.gradleProperty("useMavenLocalInnerTubeX").isPresent
if (useLocalInnerTubeX && useMavenLocalInnerTubeX) {
    error("-PuseLocalInnerTubeX and -PuseMavenLocalInnerTubeX are mutually exclusive")
}

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        maven { setUrl("https://maven.aliyun.com/repository/public") }
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("com.gradle.develocity") version "4.6.1"
}

develocity {
    buildScan {
        termsOfUseUrl = "https://gradle.com/terms-of-service"
        termsOfUseAgree = "yes"
        publishing.onlyIf { false }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    repositories {
        if (useMavenLocalInnerTubeX) mavenLocal()
        google()
        mavenCentral()
        maven {
            setUrl("https://jitpack.io")
            content {
                includeGroup("com.github.nyxiereal.glyphmind")
                includeGroup("com.github.MetrolistGroup.innertubex")
                includeGroup("com.github.MetrolistGroup.quackjs")
                // BitChord (fusionado en :bitchord)
                includeGroup("com.github.TeamNewPipe")
                includeGroup("com.github.cosmictaserdev-creator.Jetpack_SF_Symbols")
                includeGroup("com.github.cosmictaserdev-creator")
                // libadb-android arrastra com.github.MuntashirAkon.spake2-java (multi-módulo en JitPack).
                includeGroupByRegex("com\\.github\\.MuntashirAkon(\\..*)?")
            }
        }
        maven { setUrl("https://maven.aliyun.com/repository/public") }
        maven("https://jogamp.org/deployment/maven")
        maven {
            name = "FDD Maven"
            url = uri("https://maven.firstdark.dev/releases")
        }
    }
}

rootProject.name = "HyDra"
if (useLocalInnerTubeX) {
    includeBuild("../innertubex") {
        dependencySubstitution {
            substitute(module("com.github.MetrolistGroup.innertubex:innertubex")).using(project(":"))
        }
    }
}
include(":shared")
include(":listenTogetherProto")
include(":opusDecoder")
include(":androidApp")
// desktopApp fuera del grafo: HyDra solo produce Android/Sketchware.

// BitChord convertido a librerías dentro del build host.
include(":bitchordShared")
project(":bitchordShared").projectDir = file("bitchord/shared")
include(":bitchordSharedUi")
project(":bitchordSharedUi").projectDir = file("bitchord/sharedUi")
include(":bitchord")
project(":bitchord").projectDir = file("bitchord/app")

// Aplicación host: une Metrolist + BitChord y exporta la librería Sketchware.
include(":hydraApp")

// Puente de datos sin interfaz para apps propias de Sketchware (HydraApi).
include(":hydraBridge")
