@file:Suppress("UnstableApiUsage")

import com.android.build.api.artifact.ScopedArtifact
import com.android.build.api.variant.ScopedArtifacts
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject

/*
 * ============================================================================
 *  :hydraBridge — puente de datos sin interfaz (GuChiDevStudio)
 * ============================================================================
 *  Capa de contenido de Hydra (:hydraData) sobre la misma innertubex
 *  que usa Hydra: búsqueda, home, artistas, álbumes, playlists, radio,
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

// R8 de AGP imprime aquí su configuración completa (reglas propias + consumer
// rules de todas las dependencias); publishBridgeMaven la reutiliza.
val r8PrintedConfig = layout.buildDirectory.file("outputs/hydra/r8-full-config.txt").get().asFile
val r8PrintRules = file("hydra-r8-print.pro")
run {
    val wanted = "-printconfiguration '${r8PrintedConfig.absolutePath.replace('\\', '/')}'\n"
    if (!r8PrintRules.isFile || r8PrintRules.readText() != wanted) r8PrintRules.writeText(wanted)
}

android {
    namespace = "com.guchidevstudio.hydra.bridge"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.guchidevstudio.hydra.bridge.host"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86_64") }
    }

    buildTypes {
        release {
            // R8 sin ofuscar: elimina el código que el puente no alcanza y deja
            // intactos los nombres (Sketchware llama a com.guchidevstudio.hydra.bridge.HydraApi).
            isMinifyEnabled = providers.gradleProperty("hydra.bridge.shrink").getOrElse("true").toBoolean()
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro", r8PrintRules)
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
 * Su Utils.class se sustituye por la copia parcheada de Hydra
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

    // Resolución de streams (mismo conjunto que la app Hydra).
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
                    n.startsWith("META-INF/") || n.startsWith("kotlin/") || n == "DebugProbesKt.bin" ||
                        n.startsWith("google/protobuf/") || n.endsWith(".proto.bin") -> Unit
                    else -> resources[n] = bytes()
                }
            }
        }
        check(dexCount > 0) { "El APK no contiene classes.dex" }

        // Solo la fachada Java: ECJ no necesita (ni debe cargar) Kotlin/ktor/okhttp.
        val api = javacRoot.get().asFile.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".class") }
            .map { it.invariantSeparatorsPath to it }
            .filter { (p, _) -> Regex(".*/(com/guchidevstudio/hydra/bridge/(HydraApi|HydraCallback)[^/]*\\.class)$").matches(p) }
            .associate { (p, f) -> p.substring(p.indexOf("com/guchidevstudio/hydra/bridge/")) to f }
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

/* ============================================================================
 *  publishBridgeMaven: repositorio Maven para el descargador de Sketchware-Pro
 * ============================================================================
 *  Sketchware (DependencyResolver) baja el AAR, lo descomprime en
 *  .sketchware/libs/local_libs/<artifact>-v<ver>-api<minSdk>/ y dexa su
 *  classes.jar con D8 en el dispositivo. Por eso el AAR lleva CLASES Java
 *  (no dex): R8 en modo --classfile recorta todo el grafo con la misma
 *  configuración que usó AGP y deja un único classes.jar sin dependencias.
 *    build/outputs/hydra-maven/com/guchidevstudio/hydra/hydra-bridge/<ver>/hydra-bridge-<ver>.{aar,pom}
 * ============================================================================ */
val hydraR8: Configuration by configurations.creating {
    isTransitive = true
    isCanBeConsumed = false
}
dependencies {
    hydraR8("com.android.tools:r8:8.13.23")
}

abstract class MavenBridgeTask : DefaultTask() {
    @get:InputFiles
    abstract val allJars: ListProperty<RegularFile>

    @get:InputFiles
    abstract val allDirs: ListProperty<Directory>

    @get:InputFile
    abstract val apk: RegularFileProperty

    @get:InputFiles
    abstract val bootClasspath: ConfigurableFileCollection

    /** Respaldo si el R8 que trae AGP no es visible desde el classpath del script. */
    @get:Internal
    abstract val r8Jars: ConfigurableFileCollection

    @get:InputFile
    abstract val r8Config: RegularFileProperty

    @get:InputFile
    abstract val keepRules: RegularFileProperty

    @get:Input
    abstract val version: Property<String>

    @get:OutputDirectory
    abstract val outDir: DirectoryProperty

    @get:Inject
    abstract val execOps: org.gradle.process.ExecOperations

    @TaskAction
    fun publish() {
        val group = "com.guchidevstudio.hydra"
        val artifact = "hydra-bridge"
        val ver = version.get()
        val root = outDir.get().asFile.apply { deleteRecursively(); mkdirs() }
        val work = File(temporaryDir, "work").apply { deleteRecursively(); mkdirs() }

        // 1) Entradas de programa: jars + directorios de clases (empaquetados).
        val inputs = ArrayList<File>()
        allDirs.get().forEachIndexed { i, d ->
            val jar = File(work, "dir$i.jar")
            ZipOutputStream(jar.outputStream().buffered()).use { out ->
                d.asFile.walkTopDown().filter { it.isFile && it.name.endsWith(".class") }.forEach { f ->
                    out.putNextEntry(ZipEntry(f.relativeTo(d.asFile).invariantSeparatorsPath)); out.write(f.readBytes()); out.closeEntry()
                }
            }
            inputs += jar
        }
        allJars.get().forEach { inputs += it.asFile }

        // 2) Configuración de AGP sin directivas de salida.
        val dropped = listOf("-printconfiguration", "-printmapping", "-printseeds", "-printusage", "-dump", "-injars", "-outjars", "-libraryjars", "-applymapping")
        val src = r8Config.get().asFile
        check(src.isFile) { "Falta ${src.path}: assembleRelease debe correr con R8 (hydra.bridge.shrink=true)" }
        val cfg = File(work, "r8.pro")
        cfg.writeText(src.readLines().filterNot { l -> dropped.any { l.trimStart().startsWith(it) } }.joinToString("\n") + "\n-dontobfuscate\n-ignorewarnings\n")

        val androidJar = bootClasspath.files.firstOrNull { it.name == "android.jar" } ?: error("android.jar no encontrado")
        val r8Out = File(work, "r8-classes.jar")
        val r8Cp = runCatching {
            File(Class.forName("com.android.tools.r8.R8", false, javaClass.classLoader).protectionDomain.codeSource.location.toURI())
        }.getOrNull()?.takeIf { it.isFile }?.path ?: r8Jars.files.joinToString(File.pathSeparator)
        val args = listOf("-Xmx4g", "-cp", r8Cp, "com.android.tools.r8.R8",
            "--release", "--classfile", "--lib", androidJar.path,
            "--pg-conf", cfg.path, "--output", r8Out.path) + inputs.map { it.path }
        val argFile = File(work, "r8.args").apply { writeText(args.joinToString("\n") { "\"" + it.replace('\\', '/') + "\"" }) }
        execOps.exec {
            commandLine(File(System.getProperty("java.home"), "bin/java").path, "@" + argFile.path)
        }.assertNormalExitValue()

        // 2b) Reubicación de paquete en bytecode: com.metrolist.innertubex (dependencia
        // externa) -> com.guchidevstudio.hydra.innertubex. ASM remapea nombres de clase,
        // descriptores, firmas, anotaciones (incluido @kotlin.Metadata) y constantes String
        // que contienen el paquete (Class.forName, nombres seriales).
        run {
            val relocated = File(work, "r8-relocated.jar")
            val pairs = listOf(
                "com/metrolist/innertubex/" to "com/guchidevstudio/hydra/innertubex/",
                "com.metrolist.innertubex." to "com.guchidevstudio.hydra.innertubex.",
            )
            fun reloc(v: String): String = pairs.fold(v) { acc, (a, b) -> acc.replace(a, b) }
            val remapper = object : org.objectweb.asm.commons.Remapper() {
                override fun map(internalName: String): String = reloc(internalName)
                override fun mapValue(value: Any?): Any? = if (value is String) reloc(value) else super.mapValue(value)
            }
            var moved = 0
            ZipOutputStream(relocated.outputStream().buffered()).use { out ->
                ZipFile(r8Out).use { z ->
                    for (e in z.entries()) {
                        if (e.isDirectory) continue
                        val data = z.getInputStream(e).use { it.readBytes() }
                        if (e.name.endsWith(".class")) {
                            val reader = org.objectweb.asm.ClassReader(data)
                            val writer = org.objectweb.asm.ClassWriter(0)
                            reader.accept(org.objectweb.asm.commons.ClassRemapper(writer, remapper), 0)
                            val name = reloc(e.name)
                            if (name != e.name) moved++
                            out.putNextEntry(ZipEntry(name)); out.write(writer.toByteArray()); out.closeEntry()
                        } else {
                            out.putNextEntry(ZipEntry(reloc(e.name))); out.write(data); out.closeEntry()
                        }
                    }
                }
            }
            check(moved > 0) { "Reubicación: no se encontró com/metrolist/innertubex" }
            relocated.copyTo(r8Out, overwrite = true)
            logger.lifecycle("Reubicadas $moved clases a com.guchidevstudio.hydra.innertubex")
        }

        // 3) classes.jar = clases recortadas + recursos Java del APK (services, builtins...).
        val classesJar = File(work, "classes.jar")
        val implJar = File(work, "impl.jar")
        val seen = HashSet<String>()
        val jni = LinkedHashMap<String, ByteArray>()
        val assets = LinkedHashMap<String, ByteArray>()
        ZipOutputStream(classesJar.outputStream().buffered()).use { out ->
            // classes.jar del AAR = SOLO la fachada (HydraApi, HydraCallback): es lo que
            // ECJ necesita y lo que Sketchware dexa en el teléfono. El resto del código
            // va ya dexado (classes_hydraN.dex), porque ApkBuilder.addResourcesFromJar
            // en el dispositivo falla con el jar completo ("Failed to add classes.jar").
            val apiRegex = Regex("com/guchidevstudio/hydra/bridge/(HydraApi|HydraCallback)(\\$.*)?\\.class")
            ZipOutputStream(implJar.outputStream().buffered()).use { impl ->
                ZipFile(r8Out).use { z ->
                    for (e in z.entries()) if (!e.isDirectory && e.name.endsWith(".class") && !e.name.startsWith("META-INF/") && !e.name.endsWith("module-info.class") && seen.add(e.name)) {
                        val target = if (apiRegex.matches(e.name)) out else impl
                        target.putNextEntry(ZipEntry(e.name)); target.write(z.getInputStream(e).use { it.readBytes() }); target.closeEntry()
                    }
                }
            }
            ZipFile(apk.get().asFile).use { z ->
                for (e in z.entries()) {
                    val n = e.name
                    if (e.isDirectory) continue
                    val bytes = { z.getInputStream(e).use { it.readBytes() } }
                    when {
                        n.startsWith("lib/") && n.endsWith(".so") -> jni["jni/" + n.removePrefix("lib/")] = bytes()
                        n.startsWith("assets/") && !n.startsWith("assets/dexopt/") -> assets[n] = bytes()
                        n.endsWith(".dex") || n == "AndroidManifest.xml" || n == "resources.arsc" || n.startsWith("res/") -> Unit
                        n.startsWith("META-INF/") && (n.endsWith(".SF") || n.endsWith(".RSA") || n.endsWith(".MF") || n.endsWith(".EC")) -> Unit
                        n.startsWith("META-INF/com/android/build/") -> Unit
                        // Ya presentes en las librerías integradas de Sketchware (kotlin-stdlib,
                        // coroutines, protobuf): ApkBuilder aborta con "Failed to add classes.jar"
                        // si dos jars aportan el mismo recurso. META-INF no se copia nunca al APK.
                        n.startsWith("META-INF/") || n.startsWith("kotlin/") || n == "DebugProbesKt.bin" ||
                            n.startsWith("google/protobuf/") || n.endsWith(".proto.bin") -> Unit
                        // classes.jar SOLO con .class: el ApkBuilder de Sketchware copia al APK
                        // todo lo que no es clase de cada jar local y aborta con "Failed to add
                        // classes.jar" ante cualquier entrada que no acepta.
                        else -> Unit
                    }
                }
            }
        }

        // 3b) D8: implementación -> dex (min-api 26), con la fachada como classpath.
        val dexOut = File(work, "dex").apply { deleteRecursively(); mkdirs() }
        val d8Args = listOf("-Xmx4g", "-cp", r8Cp, "com.android.tools.r8.D8",
            "--release", "--min-api", "26", "--lib", androidJar.path,
            "--classpath", classesJar.path, "--output", dexOut.path, implJar.path)
        val d8File = File(work, "d8.args").apply { writeText(d8Args.joinToString("\n") { "\"" + it.replace('\\', '/') + "\"" }) }
        execOps.exec {
            commandLine(File(System.getProperty("java.home"), "bin/java").path, "@" + d8File.path)
        }.assertNormalExitValue()
        // Nombres que Sketchware recoge (empiezan por "classes", acaban en ".dex") y que
        // el D8 del teléfono no pisa al dexar classes.jar en la misma carpeta.
        val dexFiles = dexOut.listFiles().orEmpty().filter { it.name.endsWith(".dex") }
            .sortedWith(compareBy({ it.name.length }, { it.name }))
            .mapIndexed { i, f -> "classes_hydra${i + 1}.dex" to f }
        check(dexFiles.isNotEmpty()) { "D8 no produjo dex" }

        // 3c) D8: fachada -> classes.dex (lo que el descargador de Sketchware genera en el
        // teléfono). Con esto la carpeta de librería local queda completa sin descargar nada.
        val facadeOut = File(work, "dex-facade").apply { deleteRecursively(); mkdirs() }
        val d8FacadeArgs = listOf("-Xmx2g", "-cp", r8Cp, "com.android.tools.r8.D8",
            "--release", "--min-api", "26", "--lib", androidJar.path,
            "--classpath", implJar.path, "--output", facadeOut.path, classesJar.path)
        val d8FacadeFile = File(work, "d8-facade.args").apply { writeText(d8FacadeArgs.joinToString("\n") { "\"" + it.replace('\\', '/') + "\"" }) }
        execOps.exec {
            commandLine(File(System.getProperty("java.home"), "bin/java").path, "@" + d8FacadeFile.path)
        }.assertNormalExitValue()
        val facadeDex = File(facadeOut, "classes.dex").also { check(it.isFile) { "D8 no produjo classes.dex de la fachada" } }

        // 4) AAR.
        val dir = File(root, "${group.replace('.', '/')}/$artifact/$ver").apply { mkdirs() }
        val aar = File(dir, "$artifact-$ver.aar")
        ZipOutputStream(aar.outputStream().buffered()).use { out ->
            fun put(name: String, data: ByteArray) { out.putNextEntry(ZipEntry(name)); out.write(data); out.closeEntry() }
            put("AndroidManifest.xml", """
                <?xml version="1.0" encoding="utf-8"?>
                <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.guchidevstudio.hydra.bridge">
                    <uses-sdk android:minSdkVersion="26" />
                    <uses-permission android:name="android.permission.INTERNET" />
                    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
                </manifest>
            """.trimIndent().toByteArray())
            put("classes.jar", classesJar.readBytes())
            dexFiles.forEach { (n, f) -> put(n, f.readBytes()) }
            put("R.txt", ByteArray(0))
            put("proguard.txt", keepRules.get().asFile.readBytes())
            jni.forEach { (n, b) -> put(n, b) }
            assets.forEach { (n, b) -> put(n, b) }
        }
        val pom = File(dir, "$artifact-$ver.pom")
        pom.writeText("""
            <?xml version="1.0" encoding="UTF-8"?>
            <project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
              <modelVersion>4.0.0</modelVersion>
              <groupId>$group</groupId>
              <artifactId>$artifact</artifactId>
              <version>$ver</version>
              <packaging>aar</packaging>
              <name>HyDra Bridge</name>
              <description>GuChiDevStudio Hydra: datos (YouTube Music) para Sketchware-Pro. Sin dependencias: todo va en el AAR.</description>
            </project>
        """.trimIndent() + "\n")
        listOf(aar, pom).forEach { f ->
            for ((alg, ext) in listOf("MD5" to "md5", "SHA-1" to "sha1")) {
                val hex = MessageDigest.getInstance(alg).digest(f.readBytes()).joinToString("") { "%02x".format(it) }
                File(f.path + "." + ext).writeText(hex)
            }
        }
        // 5) Carpeta de librería local de Sketchware lista para meter en el .swb
        // (local_libs/<nombre>/ se restaura tal cual en /.sketchware/libs/local_libs/).
        val sw = File(root.parentFile, "hydra-sketchware/lib").apply { deleteRecursively(); mkdirs() }
        File(sw, "classes.jar").writeBytes(classesJar.readBytes())
        File(sw, "classes.dex").writeBytes(facadeDex.readBytes())
        dexFiles.forEach { (n, f) -> File(sw, n).writeBytes(f.readBytes()) }
        File(sw, "config").writeText("com.guchidevstudio.hydra.bridge")
        File(sw, "AndroidManifest.xml").writeText("""
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.guchidevstudio.hydra.bridge">
                <uses-permission android:name="android.permission.INTERNET" />
                <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
            </manifest>
        """.trimIndent())
        File(sw, "proguard.txt").writeBytes(keepRules.get().asFile.readBytes())
        (jni + assets).forEach { (n, b) -> File(sw, n).apply { parentFile.mkdirs() }.writeBytes(b) }
        File(sw, "VERSION").writeText(ver)

        logger.lifecycle("hydra-bridge $ver: AAR ${aar.length() / 1024} KB, classes.jar ${classesJar.length() / 1024} KB, ${dexFiles.size} dex, ${jni.size} .so")
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val task = tasks.register<MavenBridgeTask>("publishBridgeMaven") {
            group = "hydra"
            description = "Publica hydra-bridge como AAR en un repositorio Maven local (build/outputs/hydra-maven)."
            apk.set(layout.buildDirectory.file("outputs/apk/release/hydraBridge-release.apk"))
            dependsOn("assembleRelease")
            bootClasspath.from(androidComponents.sdkComponents.bootClasspath)
            r8Jars.from(hydraR8)
            r8Config.set(r8PrintedConfig)
            keepRules.set(layout.projectDirectory.file("consumer-rules.pro"))
            version.set(providers.gradleProperty("hydra.bridge.version").orElse("1.0.0"))
            outDir.set(layout.buildDirectory.dir("outputs/hydra-maven"))
        }
        variant.artifacts
            .forScope(ScopedArtifacts.Scope.ALL)
            .use(task)
            .toGet(ScopedArtifact.CLASSES, MavenBridgeTask::allJars, MavenBridgeTask::allDirs)
    }
}

// La configuración impresa por R8 es una salida más de minifyReleaseWithR8: así
// la caché de Gradle la guarda y la restaura junto con el resto (sin esto, un
// R8 FROM-CACHE no la escribe y publishBridgeMaven no la encuentra).
tasks.matching { it.name == "minifyReleaseWithR8" }.configureEach {
    outputs.file(r8PrintedConfig).withPropertyName("hydraR8PrintedConfig")
}
