// HyDra: solo capa de datos (:hydraData) + puente para Sketchware (:hydraBridge).
plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
}

tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}

// Una sola versión de ktor e innertubex en todo el grafo.
val hydraCatalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
val hydraPins =
    mapOf(
        "io.ktor" to hydraCatalog.findVersion("ktor").get().requiredVersion,
        "com.github.MetrolistGroup.innertubex" to providers.gradleProperty("innerTubeXVersion").get(),
    )

subprojects {
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            hydraPins[requested.group]?.let { pinned ->
                if (requested.version != pinned) {
                    useVersion(pinned)
                    because("HyDra: versión única en el grafo")
                }
            }
        }
    }
}
