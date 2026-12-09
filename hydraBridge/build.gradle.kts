@file:Suppress("UnstableApiUsage")

import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/*
 * ============================================================================
 *  :hydraBridge — puente de datos sin interfaz (Metrolist + BitChord)
 * ============================================================================
 *  Capa de contenido de BitChord (:bitchordShared) sobre la misma innertubex
 *  que usa Metrolist: búsqueda, home, artistas, álbumes, playlists, radio,
 *  URL de stream con PoToken (WebView BotGuard) y letras de 14 proveedores.
 *
 *  Se compila como APLICACIÓN contenedora sin minificar: el APK resultante ya
 *  trae todas las dependencias dexadas, desugarizadas (j$.*) y sin renombrar,
 *  que es exactamente lo que Sketchware-Pro carga como librería local.
 *
 *  ./gradlew :hydraBridge:exportBridge
 *     -> build/outputs/hydra-bridge/hydra-bridge/{classes*.dex, classes.jar, jni/, assets/}
 * ============================================================================
 */
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.hydra.bridge"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.hydra.bridge.host"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86_64") }
    }

    buildTypes {
        release {
            // R8 sin ofuscar: elimina el código que el puente no alcanza y deja
            // intactos los nombres (Sketchware llama a com.hydra.bridge.HydraApi).
            isMinifyEnabled = providers.gradleProperty("hydra.bridge.shrink").getOrElse("true").toBoolean()
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        dex.useLegacyPackaging = true
        jniLibs.useLegacyPackaging = true
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/io.netty.versions.properties"
            excludes += "META-INF/CONTRIBUTORS.md"
            excludes += "META-INF/LICENSE*"
            excludes += "META-INF/NOTICE*"
            excludes += "META-INF/DEPENDENCIES"
            excludes += "META-INF/*.version"
            excludes += "DebugProbesKt.bin"
        }
    }
}

/*
 * NewPipeExtractor v0.26.3 resuelve la firma y el parámetro `n` de YouTube.
 * Su Utils.class se sustituye por la copia parcheada de BitChord
 * (src/main/java/org/schabi/newpipe/extractor/utils/Utils.java): el jar se
 * re-empaqueta sin ella para que D8/R8 no vea la clase dos veces, y sus
 * dependencias transitivas se declaran a mano.
 */
val newPipeExtractorRaw: Configuration by configurations.creating {
    isTransitive = false
    isCanBeConsumed = false
}
dependencies {
    newPipeExtractorRaw("com.github.TeamNewPipe:NewPipeExtractor:v0.26.3")
}
val newPipeExtractorStripped = tasks.register<Jar>("stripNewPipeExtractorUtils") {
    archiveFileName.set("NewPipeExtractor-v0.26.3-noutils.jar")
    destinationDirectory.set(layout.buildDirectory.dir("stripped-libs"))
    from(provider { newPipeExtractorRaw.map { zipTree(it) } }) {
        exclude("org/schabi/newpipe/extractor/utils/Utils.class")
        exclude("org/schabi/newpipe/extractor/utils/Utils\$*.class")
    }
}

dependencies {
    implementation(project(":hydraData"))
    implementation(libs.ktor.client.okhttp)
    implementation(libs.androidx.annotation)

    // Resolución de streams (mismo conjunto que la app BitChord).
    implementation(files(newPipeExtractorStripped))
    implementation("com.github.TeamNewPipe:nanojson:e9d656ddb49a412a5a0a5d5ef20ca7ef09549996")
    implementation("org.jsoup:jsoup:1.22.2")
    implementation("com.google.code.findbugs:jsr305:3.0.2")
    implementation("com.google.protobuf:protobuf-javalite:4.35.0")
    implementation("org.mozilla:rhino:1.8.1")
    implementation("org.mozilla:rhino-engine:1.8.1")
    implementation("io.github.dokar3:quickjs-kt-android:1.0.14")

    coreLibraryDesugaring(libs.desugaring)
}

/*
 * exportBridge: abre el APK release y separa lo que Sketchware necesita.
 *   classes*.dex   -> todo el código (bridge + kotlin + ktor + okhttp + innertubex + j$)
 *   classes.jar    -> SOLO la fachada Java (HydraApi, HydraCallback) para el
 *                     classpath de ECJ + recursos Java de las dependencias
 *                     (META-INF/services, *.kotlin_builtins, publicsuffix...),
 *                     que Sketchware copia al APK final.
 *   jni/<abi>/     -> .so de dependencias, si existen
 *   assets/        -> assets de dependencias, si existen
 */
abstract class ExportBridgeTask : DefaultTask() {
    @get:InputFile
    abstract val apk: RegularFileProperty

    /** Salida de javac del variant release (la ruta exacta cambia entre versiones de AGP). */
    @get:InputDirectory
    abstract val javacRoot: DirectoryProperty

    @get:OutputDirectory
    abstract val outDir: DirectoryProperty

    @TaskAction
    fun export() {
        val root = outDir.get().asFile
        root.deleteRecursively()
        val lib = File(root, "hydra-bridge").apply { mkdirs() }
        val resources = linkedMapOf<String, ByteArray>()
        var dexCount = 0
        ZipFile(apk.get().asFile).use { zip ->
            for (e in zip.entries()) {
                if (e.isDirectory) continue
                val n = e.name
                val bytes = { zip.getInputStream(e).use { it.readBytes() } }
                when {
                    Regex("classes\\d*\\.dex").matches(n) -> { File(lib, n).writeBytes(bytes()); dexCount++ }
                    n.startsWith("lib/") && n.endsWith(".so") ->
                        File(lib, "jni/" + n.removePrefix("lib/")).apply { parentFile.mkdirs() }.writeBytes(bytes())
                    n.startsWith("assets/") ->
                        File(lib, n).apply { parentFile.mkdirs() }.writeBytes(bytes())
                    n == "AndroidManifest.xml" || n == "resources.arsc" || n.startsWith("res/") -> Unit
                    n.startsWith("META-INF/") && (n.endsWith(".SF") || n.endsWith(".RSA") || n.endsWith(".MF") || n.endsWith(".EC")) -> Unit
                    n.startsWith("META-INF/com/android/build/") -> Unit
                    else -> resources[n] = bytes()
                }
            }
        }
        check(dexCount > 0) { "El APK no contiene classes.dex" }

        // Solo la fachada Java: ECJ no necesita (ni debe cargar) Kotlin/ktor/okhttp.
        val api = javacRoot.get().asFile.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".class") }
            .map { it.invariantSeparatorsPath to it }
            .filter { (p, _) -> Regex(".*/(com/hydra/bridge/(HydraApi|HydraCallback)[^/]*\\.class)$").matches(p) }
            .associate { (p, f) -> p.substring(p.indexOf("com/hydra/bridge/")) to f }
        check(api.keys.any { it.endsWith("/HydraApi.class") }) { "No se encontró HydraApi.class bajo ${javacRoot.get().asFile}" }
        ZipOutputStream(File(lib, "classes.jar").outputStream().buffered()).use { out ->
            api.toSortedMap().forEach { (n, f) -> out.putNextEntry(ZipEntry(n)); out.write(f.readBytes()); out.closeEntry() }
            resources.forEach { (n, b) -> out.putNextEntry(ZipEntry(n)); out.write(b); out.closeEntry() }
        }

        File(root, "README.txt").writeText(
            """
            hydra-bridge para Sketchware-Pro
            Copiar la carpeta hydra-bridge/ completa a:
              /storage/emulated/0/.sketchware/libs/local_libs/hydra-bridge/
            Archivos DEX: $dexCount  |  Recursos Java en classes.jar: ${resources.size}
            """.trimIndent() + "\n"
        )
        logger.lifecycle("hydra-bridge exportado en ${lib.absolutePath} ($dexCount dex)")
    }
}

val exportBridge by tasks.registering(ExportBridgeTask::class) {
    group = "hydra"
    description = "Genera la librería local hydra-bridge para Sketchware-Pro."
    dependsOn("assembleRelease")
    apk.set(layout.buildDirectory.file("outputs/apk/release/hydraBridge-release.apk"))
    javacRoot.set(layout.buildDirectory.dir("intermediates/javac/release"))
    outDir.set(layout.buildDirectory.dir("outputs/hydra-bridge"))
}
