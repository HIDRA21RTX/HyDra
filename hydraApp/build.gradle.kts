@file:Suppress("UnstableApiUsage")

import com.android.build.api.artifact.ScopedArtifact
import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.FramesComputationMode
import com.android.build.api.instrumentation.InstrumentationParameters
import com.android.build.api.instrumentation.InstrumentationScope
import com.android.build.api.variant.ScopedArtifacts
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/*
 * ============================================================================
 *  :hydraApp — aplicación host de HyDra
 * ============================================================================
 *  - Une :androidApp (Metrolist, librería) y :bitchord (BitChord, librería).
 *  - assembleRelease produce un APK instalable (validación en Android Studio).
 *  - exportSketchware produce la librería local para Sketchware-Pro:
 *        build/outputs/sketchware/
 *  Ver SKETCHWARE.md en la raíz del proyecto.
 * ============================================================================
 */

// navigation3-ui 1.3.0-alpha06 (Metrolist): NavDisplay lee zIndices[key] de escenas ya retiradas.
// Movido desde :androidApp porque la instrumentación de dependencias (scope ALL) solo existe en aplicaciones.
abstract class NavDisplayZIndexFallback : AsmClassVisitorFactory<InstrumentationParameters.None> {
    override fun createClassVisitor(
        classContext: ClassContext,
        nextClassVisitor: ClassVisitor,
    ): ClassVisitor = NavDisplayZIndexVisitor(nextClassVisitor)

    override fun isInstrumentable(classData: ClassData): Boolean =
        classData.className.startsWith(NavDisplayZIndexVisitor.CLASS_PREFIX)
}

class NavDisplayZIndexVisitor(next: ClassVisitor) : ClassVisitor(Opcodes.ASM9, next) {
    companion object {
        const val CLASS_PREFIX = "androidx.navigation3.ui.NavDisplayKt__NavDisplayKt"
    }

    override fun visitMethod(
        access: Int,
        name: String?,
        descriptor: String?,
        signature: String?,
        exceptions: Array<out String>?,
    ): MethodVisitor =
        object : MethodVisitor(Opcodes.ASM9, super.visitMethod(access, name, descriptor, signature, exceptions)) {
            override fun visitMethodInsn(
                opcode: Int,
                owner: String,
                name: String,
                descriptor: String,
                isInterface: Boolean,
            ) {
                if (owner == "androidx/collection/MutableObjectFloatMap" && name == "get" && descriptor == "(Ljava/lang/Object;)F") {
                    super.visitInsn(Opcodes.FCONST_0)
                    super.visitMethodInsn(opcode, owner, "getOrDefault", "(Ljava/lang/Object;F)F", isInterface)
                } else {
                    super.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
                }
            }
        }
}

plugins {
    alias(libs.plugins.android.application)
}

// Fichero ProGuard con ruta absoluta para que R8 de AGP imprima su configuración completa
// (reglas propias + consumer rules de todas las AAR + reglas aapt). exportSketchware la reutiliza.
val r8PrintedConfig = layout.buildDirectory.file("outputs/hydra/r8-full-config.txt").get().asFile
val r8PrintRules = file("hydra-r8-print.pro")
run {
    val wanted = "-printconfiguration '${r8PrintedConfig.absolutePath.replace('\\', '/')}'\n"
    if (!r8PrintRules.isFile || r8PrintRules.readText() != wanted) r8PrintRules.writeText(wanted)
}

android {
    namespace = "com.hydra.music"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    ndkVersion = libs.versions.androidNdk.get()

    defaultConfig {
        applicationId = "com.hydra.music"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86_64") }
        manifestPlaceholders["appLabel"] = "HyDra"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            // Sin shrink de recursos: la exportación a Sketchware necesita el conjunto completo.
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
                r8PrintRules,
            )
            // Firmado con la clave debug para poder instalar el APK de validación directamente.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    androidResources {
        // De BitChord: los modelos .onnx no viajan en assets.
        ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~:!*.onnx"
    }

    packaging {
        dex.useLegacyPackaging = true
        resources {
            // Metrolist
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/io.netty.versions.properties"
            excludes += "META-INF/CONTRIBUTORS.md"
            excludes += "lib/**"
            excludes += "google/protobuf/*.proto"
            // BitChord
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            excludes +=
                setOf(
                    "org/bouncycastle/pqc/**",
                    "org/bouncycastle/x509/CertPathReviewerMessages*.properties",
                    "org/bouncycastle/pkix/CertPathReviewerMessages*.properties",
                )
            pickFirsts += setOf("META-INF/LICENSE.md", "META-INF/LICENSE.txt", "META-INF/NOTICE.md")
        }
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols +=
                setOf(
                    "**/libandroidx.graphics.path.so",
                    "**/libdatastore_shared_counter.so",
                    "**/libopusV2JNI.so",
                    "**/libsentry-android.so",
                    "**/libsentry.so",
                )
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

configurations
    .matching { it.name == "debugRuntimeClasspath" || it.name == "releaseRuntimeClasspath" }
    .configureEach { exclude(group = "org.jetbrains.kotlin", module = "kotlin-reflect") }

// Configuración JSON de desugaring para L8 (la misma versión que coreLibraryDesugaring).
val hydraDesugarConfig: Configuration by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

// R8 de respaldo para la exportación si el de AGP no es visible desde el script.
val hydraR8: Configuration by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    implementation(project(":androidApp"))
    implementation(project(":bitchord"))

    // Supertipos visibles para HydraApplication (App y BitChordApplication los usan como implementation).
    implementation(libs.coil)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.core.ktx)

    coreLibraryDesugaring(libs.desugaring)
    hydraDesugarConfig("com.android.tools:desugar_jdk_libs_configuration_nio:${libs.versions.desugaring.get()}")

    hydraR8("com.android.tools:r8:${providers.gradleProperty("hydra.r8.fallbackVersion").getOrElse("8.13.23")}")
}

/* ============================================================================
 *  Exportación a Sketchware-Pro
 * ============================================================================ */

@DisableCachingByDefault(because = "Empaquetado pesado y local; siempre se regenera")
abstract class ExportSketchwareTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val allJars: ListProperty<RegularFile>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val allDirs: ListProperty<Directory>

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val apkDirectory: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val mergedManifest: RegularFileProperty

    /** Directorios res por orden de prioridad (el primero gana). */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val resDirectories: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val desugarJars: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val bootClasspath: ConfigurableFileCollection

    @get:Internal
    abstract val fallbackR8: ConfigurableFileCollection

    @get:Internal
    abstract val r8Config: RegularFileProperty

    @get:Input
    abstract val sdkDirectory: Property<String>

    @get:Input
    abstract val buildToolsVersion: Property<String>

    @get:Input
    abstract val swPackage: Property<String>

    @get:Input
    abstract val minSdk: Property<Int>

    @get:Input
    abstract val targetSdk: Property<Int>

    @get:Input
    abstract val androidJarApi: Property<Int>

    @get:Input
    abstract val shrink: Property<Boolean>

    @get:Input
    abstract val dexHeap: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    private val rTypes =
        setOf(
            "anim", "animator", "array", "attr", "bool", "color", "dimen", "drawable", "font", "fraction", "id",
            "integer", "interpolator", "layout", "menu", "mipmap", "navigation", "plurals", "raw", "string",
            "style", "styleable", "transition", "xml", "macro", "overlayable",
        )

    private fun isRClass(internalName: String): Boolean {
        val simple = internalName.substringAfterLast('/')
        if (simple == "R") return true
        if (!simple.startsWith("R$")) return false
        return simple.removePrefix("R$") in rTypes
    }

    /** package -> type -> (field -> isArray) */
    private val rModel = sortedMapOf<String, java.util.SortedMap<String, java.util.SortedMap<String, Boolean>>>()

    private fun recordRField(owner: String, field: String, descriptor: String) {
        val simple = owner.substringAfterLast('/')
        if (simple == "R") return
        val pkg = owner.substringBeforeLast('/').replace('/', '.')
        val type = simple.removePrefix("R$")
        rModel.getOrPut(pkg) { sortedMapOf() }.getOrPut(type) { sortedMapOf() }[field] = descriptor.startsWith("[")
    }

    @TaskAction
    fun export() {
        val out = outputDirectory.get().asFile
        out.deleteRecursively()
        val work = File(out, "work").apply { mkdirs() }
        val lib = File(out, "hydra-core").apply { mkdirs() }
        val sw = File(out, "sketchware-config").apply { mkdirs() }
        val master = swPackage.get()
        val masterInternal = master.replace('.', '/')

        // 1) Clases: programa sin R, recursos Java aparte, modelo de campos R.
        val programJar = File(work, "program.jar")
        val javaResJar = File(lib, "classes.jar")
        val seen = HashSet<String>()
        var classCount = 0
        ZipOutputStream(programJar.outputStream().buffered()).use { prog ->
            ZipOutputStream(javaResJar.outputStream().buffered()).use { res ->
                res.putNextEntry(ZipEntry("META-INF/hydra-core.txt"))
                res.write("HyDra core: recursos Java de Metrolist + BitChord\n".toByteArray())
                res.closeEntry()
                fun accept(name: String, bytes: () -> ByteArray) {
                    if (name.endsWith("/") || !seen.add(name)) return
                    if (name.startsWith("META-INF/versions/") || name == "module-info.class") return
                    if (name.endsWith(".class")) {
                        val internal = name.removeSuffix(".class")
                        val data = bytes()
                        if (isRClass(internal)) {
                            ClassReader(data).accept(
                                object : ClassVisitor(Opcodes.ASM9) {
                                    override fun visitField(
                                        access: Int,
                                        fname: String,
                                        descriptor: String,
                                        signature: String?,
                                        value: Any?,
                                    ): FieldVisitor? {
                                        recordRField(internal, fname, descriptor)
                                        return null
                                    }
                                },
                                ClassReader.SKIP_CODE,
                            )
                            return
                        }
                        val reader = ClassReader(data)
                        var finalBytes = data
                        if (internal.replace('/', '.').startsWith(NavDisplayZIndexVisitor.CLASS_PREFIX)) {
                            val writer = ClassWriter(reader, ClassWriter.COMPUTE_MAXS)
                            reader.accept(NavDisplayZIndexVisitor(writer), 0)
                            finalBytes = writer.toByteArray()
                        }
                        // Referencias a campos R desde el código (incluye los que no tienen clase R presente).
                        reader.accept(
                            object : ClassVisitor(Opcodes.ASM9) {
                                override fun visitMethod(
                                    access: Int,
                                    mname: String?,
                                    descriptor: String?,
                                    signature: String?,
                                    exceptions: Array<out String>?,
                                ): MethodVisitor =
                                    object : MethodVisitor(Opcodes.ASM9) {
                                        override fun visitFieldInsn(opcode: Int, owner: String, fname: String, fdesc: String) {
                                            if (isRClass(owner)) recordRField(owner, fname, fdesc)
                                        }
                                    }
                            },
                            ClassReader.SKIP_FRAMES,
                        )
                        prog.putNextEntry(ZipEntry(name))
                        prog.write(finalBytes)
                        prog.closeEntry()
                        classCount++
                    } else {
                        val upper = name.uppercase()
                        if (upper == "META-INF/MANIFEST.MF" || upper.endsWith(".SF") || upper.endsWith(".RSA") ||
                            upper.endsWith(".DSA") || upper.endsWith(".EC")
                        ) {
                            return
                        }
                        res.putNextEntry(ZipEntry(name))
                        res.write(bytes())
                        res.closeEntry()
                    }
                }
                allDirs.get().forEach { dir ->
                    val root = dir.asFile
                    root.walkTopDown().filter { it.isFile }.sortedBy { it.path }.forEach { f ->
                        accept(f.relativeTo(root).invariantSeparatorsPath) { f.readBytes() }
                    }
                }
                allJars.get().forEach { jar ->
                    ZipFile(jar.asFile).use { zip ->
                        zip.entries().asSequence().forEach { e -> accept(e.name) { zip.getInputStream(e).use { it.readBytes() } } }
                    }
                }
            }
        }
        rModel.remove(master)
        logger.lifecycle("exportSketchware: $classCount clases de programa, ${rModel.size} paquetes R a sustituir por stubs")

        // 2) android.jar para Sketchware y para validar.
        val androidJar = pickAndroidJar()
        androidJar.copyTo(File(sw, "android.jar"), overwrite = true)

        // 3) Recursos fusionados (prioridad: el primero gana).
        val resOut = File(lib, "res")
        mergeResources(resDirectories.files.toList(), resOut)

        // 4) Validación AAPT2 con los mismos flags que Sketchware-Pro + R maestro no final.
        val gen = File(work, "gen").apply { mkdirs() }
        val masterFields = linkAndReadMasterR(resOut, androidJar, work, gen)

        // 5) Stubs R: cada R de librería lee su valor del R maestro de la app Sketchware.
        val stubsSrc = File(work, "stubs-src")
        var missing = 0
        rModel.forEach { (pkg, types) ->
            val sb = StringBuilder("package $pkg;\n\n/** Generado por HyDra exportSketchware. */\npublic final class R {\n    private R() {}\n")
            types.forEach { (type, fields) ->
                sb.append("    public static final class $type {\n        private $type() {}\n")
                val known = masterFields[type].orEmpty()
                fields.forEach { (field, isArray) ->
                    val jt = if (isArray) "int[]" else "int"
                    if (field in known) {
                        sb.append("        public static $jt $field = $master.R.$type.$field;\n")
                    } else {
                        missing++
                        sb.append("        public static $jt $field = ${if (isArray) "new int[0]" else "0"};\n")
                    }
                }
                sb.append("    }\n")
            }
            sb.append("}\n")
            File(stubsSrc, pkg.replace('.', '/') + "/R.java").apply { parentFile.mkdirs() }.writeText(sb.toString())
        }
        if (missing > 0) logger.warn("exportSketchware: $missing campos R sin recurso en el R maestro (valor 0)")
        val stubsJar = File(work, "stubs.jar")
        val masterRJar = File(work, "master-r.jar")
        compileStubs(stubsSrc, gen, androidJar, work, stubsJar, masterRJar, masterInternal)

        // 6) DEX.
        val dexOut = File(work, "dex").apply { mkdirs() }
        val l8Out = File(work, "l8").apply { mkdirs() }
        val (desugarConfig, desugarLib) = desugarInputs(work)
        if (shrink.get()) {
            val pg = sanitizeR8Config(File(work, "r8-config.pro"))
            val extra =
                File(work, "hydra-export.pro").apply {
                    writeText(
                        """
                        -keep class **.R { *; }
                        -keep class **.R${'$'}* { *; }
                        -keep class $master.** { *; }
                        -dontwarn $master.R
                        -dontwarn $master.R${'$'}*
                        """.trimIndent() + "\n",
                    )
                }
            val l8Rules = File(work, "l8-keep.pro")
            runR8Tool(
                "com.android.tools.r8.R8",
                listOf(
                    "--release", "--min-api", "${minSdk.get()}",
                    "--lib", androidJar.path,
                    "--classpath", masterRJar.path,
                    "--pg-conf", pg.path,
                    "--pg-conf", extra.path,
                    "--pg-map-output", File(out, "mapping.txt").path,
                    "--desugared-lib", desugarConfig.path,
                    "--desugared-lib-pg-conf-output", l8Rules.path,
                    "--output", dexOut.path,
                    programJar.path, stubsJar.path,
                ),
                work,
            )
            runR8Tool(
                "com.android.tools.r8.L8",
                listOf(
                    "--release", "--min-api", "${minSdk.get()}",
                    "--lib", androidJar.path,
                    "--desugared-lib", desugarConfig.path,
                    "--pg-conf", l8Rules.path,
                    "--output", l8Out.path,
                ) + desugarLib.map { it.path },
                work,
            )
        } else {
            runR8Tool(
                "com.android.tools.r8.D8",
                listOf(
                    "--release", "--min-api", "${minSdk.get()}",
                    "--lib", androidJar.path,
                    "--classpath", masterRJar.path,
                    "--desugared-lib", desugarConfig.path,
                    "--output", dexOut.path,
                    programJar.path, stubsJar.path,
                ),
                work,
            )
            runR8Tool(
                "com.android.tools.r8.L8",
                listOf(
                    "--release", "--min-api", "${minSdk.get()}",
                    "--lib", androidJar.path,
                    "--desugared-lib", desugarConfig.path,
                    "--output", l8Out.path,
                ) + desugarLib.map { it.path },
                work,
            )
        }
        fun dexIndex(f: File) = f.name.removePrefix("classes").removeSuffix(".dex").ifEmpty { "1" }.toInt()
        val dexes =
            dexOut.listFiles { f -> f.name.matches(Regex("classes\\d*\\.dex")) }.orEmpty().sortedBy(::dexIndex) +
                l8Out.listFiles { f -> f.name.matches(Regex("classes\\d*\\.dex")) }.orEmpty().sortedBy(::dexIndex)
        check(dexes.isNotEmpty()) { "R8/D8 no produjo DEX" }
        dexes.forEachIndexed { i, f -> f.copyTo(File(lib, if (i == 0) "classes.dex" else "classes${i + 1}.dex"), overwrite = true) }

        // 7) assets/ y jni/ desde el APK validado.
        val apk =
            apkDirectory.get().asFile.walkTopDown().firstOrNull { it.isFile && it.extension == "apk" }
                ?: error("No hay APK en ${apkDirectory.get().asFile}")
        ZipFile(apk).use { zip ->
            zip.entries().asSequence().filter { !it.isDirectory }.forEach { e ->
                val target =
                    when {
                        e.name.startsWith("assets/dexopt/") -> null
                        e.name.startsWith("assets/") -> File(lib, e.name)
                        e.name.startsWith("lib/") && e.name.endsWith(".so") -> File(lib, "jni/" + e.name.removePrefix("lib/"))
                        else -> null
                    } ?: return@forEach
                target.parentFile.mkdirs()
                zip.getInputStream(e).use { input -> target.outputStream().use { input.copyTo(it) } }
            }
        }

        // 8) Manifest: componentes y permisos para el AndroidManifest Manager de Sketchware.
        val manifestFile = mergedManifest.get().asFile
        manifestFile.copyTo(File(lib, "AndroidManifest.xml"), overwrite = true)
        exportManifest(manifestFile, sw)

        File(sw, "MainActivity_onCreate.java").writeText(
            """
            // Bloque "add source directly" en onCreate de MainActivity (Sketchware):
            startActivity(new android.content.Intent().setClassName(this, "$master.HubActivity"));
            finish();
            """.trimIndent() + "\n",
        )
        File(sw, "project-settings.txt").writeText(
            """
            package name            = $master
            minSdkVersion           = ${minSdk.get()}
            targetSdkVersion        = ${targetSdk.get()}
            Application class       = $master.HydraApplication
            custom android.jar      = /storage/emulated/0/.sketchware/libs/hydra-android.jar  (copia de sketchware-config/android.jar)
            AppCompat and Design    = OFF
            Local library           = hydra-core (marcada)
            """.trimIndent() + "\n",
        )
        val dexBytes = lib.listFiles { f -> f.extension == "dex" }.orEmpty().sumOf { it.length() }
        logger.lifecycle(
            "exportSketchware: ${dexes.size} DEX (${dexBytes / 1024 / 1024} MB) -> ${lib.path}\n" +
                "exportSketchware: configuración de manifest -> ${sw.path}",
        )
        work.deleteRecursively()
    }

    private fun pickAndroidJar(): File {
        val wanted = File(sdkDirectory.get(), "platforms/android-${androidJarApi.get()}/android.jar")
        if (wanted.isFile) return wanted
        val boot = bootClasspath.files.firstOrNull { it.name == "android.jar" } ?: error("android.jar no encontrado")
        logger.warn("exportSketchware: platforms/android-${androidJarApi.get()} no instalado, se usa $boot")
        return boot
    }

    private fun aapt2(): File {
        val exe = if (System.getProperty("os.name").startsWith("Windows")) "aapt2.exe" else "aapt2"
        val preferred = File(sdkDirectory.get(), "build-tools/${buildToolsVersion.get()}/$exe")
        if (preferred.isFile) return preferred
        return File(sdkDirectory.get(), "build-tools").listFiles().orEmpty()
            .map { File(it, exe) }
            .filter { it.isFile }
            .maxByOrNull { it.parentFile.name }
            ?: error("aapt2 no encontrado en ${sdkDirectory.get()}/build-tools (instala Build-Tools con el SDK Manager)")
    }

    private fun exec(cmd: List<String>, dir: File, what: String) {
        val log = File(dir, "${what.replace(' ', '_')}.log")
        val p = ProcessBuilder(cmd).directory(dir).redirectErrorStream(true).redirectOutput(log).start()
        val code = p.waitFor()
        if (code != 0) error("$what falló (código $code). Log: ${log.path}\n" + log.readText().takeLast(6000))
    }

    private fun linkAndReadMasterR(res: File, androidJar: File, work: File, gen: File): Map<String, Set<String>> {
        val aapt2 = aapt2().path
        val compiled = File(work, "res.zip")
        exec(listOf(aapt2, "compile", "--dir", res.path, "-o", compiled.path), work, "aapt2 compile")
        val manifest =
            File(work, "LinkManifest.xml").apply {
                writeText(
                    """<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="${swPackage.get()}">
    <application android:icon="@mipmap/ic_launcher" android:label="HyDra" android:theme="@style/Theme.Metrolist.Starting" />
</manifest>
""",
                )
            }
        exec(
            listOf(
                aapt2, "link", "--allow-reserved-package-id", "--auto-add-overlay", "--no-version-vectors",
                "--no-version-transitions", "--non-final-ids",
                "--min-sdk-version", "${minSdk.get()}", "--target-sdk-version", "${targetSdk.get()}",
                "-I", androidJar.path, "-R", compiled.path, "--manifest", manifest.path,
                "--java", gen.path, "-o", File(work, "link-check.apk").path,
            ),
            work,
            "aapt2 link",
        )
        val rJava = File(gen, swPackage.get().replace('.', '/') + "/R.java")
        val fields = HashMap<String, MutableSet<String>>()
        var type: String? = null
        val classRe = Regex("""public static (?:final )?class (\w+)""")
        val fieldRe = Regex("""public static (?:final )?int(?:\[\])? (\w+)""")
        rJava.forEachLine { line ->
            classRe.find(line)?.let { type = it.groupValues[1]; return@forEachLine }
            fieldRe.find(line)?.let { m -> type?.let { fields.getOrPut(it) { HashSet() } += m.groupValues[1] } }
        }
        return fields
    }

    private fun compileStubs(
        stubsSrc: File,
        gen: File,
        androidJar: File,
        work: File,
        stubsJar: File,
        masterRJar: File,
        masterInternal: String,
    ) {
        val classes = File(work, "stubs-classes").apply { mkdirs() }
        val sources = (stubsSrc.walkTopDown() + gen.walkTopDown()).filter { it.isFile && it.extension == "java" }.toList()
        val javac = javax.tools.ToolProvider.getSystemJavaCompiler() ?: error("Se necesita un JDK (javac) para compilar los stubs R")
        val argFile =
            File(work, "javac.args").apply {
                writeText(
                    (listOf("--release", "11", "-nowarn", "-encoding", "UTF-8", "-classpath", androidJar.path, "-d", classes.path) +
                        sources.map { it.path })
                        .joinToString("\n") { "\"" + it.replace('\\', '/') + "\"" },
                )
            }
        val code = javac.run(null, System.out, System.err, "@" + argFile.path)
        check(code == 0) { "javac de stubs R falló" }
        fun jar(target: File, filter: (String) -> Boolean) =
            ZipOutputStream(target.outputStream().buffered()).use { z ->
                classes.walkTopDown().filter { it.isFile }.forEach { f ->
                    val name = f.relativeTo(classes).invariantSeparatorsPath
                    if (filter(name)) {
                        z.putNextEntry(ZipEntry(name))
                        z.write(f.readBytes())
                        z.closeEntry()
                    }
                }
            }
        val masterPrefix = "$masterInternal/R"
        jar(masterRJar) { it == "$masterPrefix.class" || it.startsWith("$masterPrefix$") }
        jar(stubsJar) { !(it == "$masterPrefix.class" || it.startsWith("$masterPrefix$")) }
    }

    private fun desugarInputs(work: File): Pair<File, List<File>> {
        var config: File? = null
        val libs = ArrayList<File>()
        desugarJars.files.forEach { jar ->
            ZipFile(jar).use { zip ->
                val entry = zip.getEntry("META-INF/desugar/d8/desugar.json")
                if (entry != null) {
                    config = File(work, "desugar.json").apply { zip.getInputStream(entry).use { i -> outputStream().use { i.copyTo(it) } } }
                } else {
                    libs += jar
                }
            }
        }
        return (config ?: error("desugar.json no encontrado en coreLibraryDesugaring: ${desugarJars.files}")) to libs
    }

    private fun sanitizeR8Config(target: File): File {
        val src = r8Config.get().asFile
        check(src.isFile) { "Falta ${src.path}: ejecuta antes :hydraApp:assembleRelease (R8 de AGP la imprime)" }
        val dropped = listOf("-printconfiguration", "-printmapping", "-printseeds", "-printusage", "-dump", "-injars", "-outjars", "-libraryjars", "-applymapping")
        target.writeText(src.readLines().filterNot { l -> dropped.any { l.trimStart().startsWith(it) } }.joinToString("\n"))
        return target
    }

    private fun r8Classpath(): String {
        val fromAgp =
            runCatching {
                File(Class.forName("com.android.tools.r8.R8", false, javaClass.classLoader).protectionDomain.codeSource.location.toURI())
            }.getOrNull()
        if (fromAgp != null && fromAgp.isFile) return fromAgp.path
        logger.warn("exportSketchware: R8 de AGP no visible, se usa ${fallbackR8.files}")
        return fallbackR8.files.joinToString(File.pathSeparator)
    }

    private fun runR8Tool(mainClass: String, args: List<String>, work: File) {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val argFile =
            File(work, mainClass.substringAfterLast('.') + ".args").apply {
                writeText(
                    (listOf("-Xmx${dexHeap.get()}", "-cp", r8Classpath(), mainClass) + args)
                        .joinToString("\n") { "\"" + it.replace('\\', '/') + "\"" },
                )
            }
        exec(listOf(java, "@" + argFile.path), work, mainClass.substringAfterLast('.'))
    }

    // ---------------------------------------------------------------- recursos

    private fun mergeResources(dirs: List<File>, out: File) {
        val dbf = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val values = LinkedHashMap<String, LinkedHashMap<String, Element>>() // qualifierDir -> key -> elemento
        val namespaces = LinkedHashMap<String, String>()
        val outDocs = HashMap<String, Document>()
        val takenFiles = HashSet<String>()
        val skip = setOf("public", "public-group", "staging-public-group", "staging-public-group-final", "java-symbol", "eat-comment", "skip", "add-resource")
        dirs.filter { it.isDirectory }.forEach { resRoot ->
            resRoot.listFiles().orEmpty().filter { it.isDirectory }.sortedBy { it.name }.forEach { typeDir ->
                val qualifier = typeDir.name
                if (qualifier.startsWith("values")) {
                    val doc = outDocs.getOrPut(qualifier) { dbf.newDocumentBuilder().newDocument().also { it.appendChild(it.createElement("resources")) } }
                    val bucket = values.getOrPut(qualifier) { LinkedHashMap() }
                    typeDir.listFiles().orEmpty().filter { it.isFile && it.extension == "xml" }.sortedBy { it.name }.forEach { xml ->
                        val root = runCatching { dbf.newDocumentBuilder().parse(xml).documentElement }.getOrNull() ?: return@forEach
                        val attrs = root.attributes
                        for (i in 0 until attrs.length) {
                            val a = attrs.item(i)
                            if (a.nodeName.startsWith("xmlns:")) namespaces.putIfAbsent(a.nodeName, a.nodeValue)
                        }
                        val children = root.childNodes
                        for (i in 0 until children.length) {
                            val e = children.item(i) as? Element ?: continue
                            val tag = e.localName ?: e.tagName
                            if (tag in skip) continue
                            val name = e.getAttribute("name")
                            if (name.isEmpty()) continue
                            val type =
                                when (tag) {
                                    "item" -> e.getAttribute("type").ifEmpty { "item" }
                                    "string-array", "integer-array", "array" -> "array"
                                    "declare-styleable" -> "styleable"
                                    else -> tag
                                }
                            val key = "$type/$name"
                            val existing = bucket[key]
                            if (existing == null) {
                                bucket[key] = doc.importNode(e, true) as Element
                            } else if (type == "styleable") {
                                val have = HashSet<String>()
                                val ec = existing.childNodes
                                for (j in 0 until ec.length) (ec.item(j) as? Element)?.let { have += it.getAttribute("name") }
                                val nc = e.childNodes
                                for (j in 0 until nc.length) {
                                    val c = nc.item(j) as? Element ?: continue
                                    if (have.add(c.getAttribute("name"))) existing.appendChild(doc.importNode(c, true))
                                }
                            }
                        }
                    }
                } else {
                    typeDir.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name }.forEach { f ->
                        val key = qualifier + "/" + f.name.substringBefore('.')
                        if (takenFiles.add(key)) f.copyTo(File(out, "$qualifier/${f.name}"), overwrite = true)
                    }
                }
            }
        }
        val transformer =
            TransformerFactory.newInstance().newTransformer().apply {
                setOutputProperty(OutputKeys.INDENT, "no")
                setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            }
        values.forEach { (qualifier, bucket) ->
            if (bucket.isEmpty()) return@forEach
            val doc = outDocs.getValue(qualifier)
            val root = doc.documentElement
            namespaces.forEach { (k, v) -> root.setAttributeNS("http://www.w3.org/2000/xmlns/", k, v) }
            bucket.values.forEach { root.appendChild(it) }
            // Corrige prefijos de espacios de nombres repetidos con URIs distintas entre AARs.
            doc.normalizeDocument()
            val target = File(out, "$qualifier/hydra_values.xml").apply { parentFile.mkdirs() }
            target.outputStream().use { transformer.transform(DOMSource(doc), StreamResult(it)) }
        }
        logger.lifecycle("exportSketchware: recursos fusionados de ${dirs.size} directorios -> ${out.path}")
    }

    // ---------------------------------------------------------------- manifest

    private val androidNs = "http://schemas.android.com/apk/res/android"
    private val toolsNs = "http://schemas.android.com/tools"

    private fun xmlOf(node: Node, indent: String, sb: StringBuilder) {
        when (node) {
            is Element -> {
                sb.append(indent).append('<').append(node.tagName)
                val attrs = node.attributes
                for (i in 0 until attrs.length) {
                    val a = attrs.item(i)
                    if (a.namespaceURI == toolsNs || a.nodeName.startsWith("xmlns")) continue
                    val qn = if (a.namespaceURI == androidNs) "android:" + a.localName else a.nodeName
                    sb.append(' ').append(qn).append("=\"").append(escape(a.nodeValue)).append('"')
                }
                val kids = (0 until node.childNodes.length).map { node.childNodes.item(it) }.filterIsInstance<Element>()
                if (kids.isEmpty()) {
                    sb.append(" />\n")
                } else {
                    sb.append(">\n")
                    kids.forEach { xmlOf(it, "$indent    ", sb) }
                    sb.append(indent).append("</").append(node.tagName).append(">\n")
                }
            }
        }
    }

    private fun escape(v: String) = v.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

    private fun json(v: String) = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "") + "\""

    private fun exportManifest(manifest: File, sw: File) {
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(manifest)
        val root = doc.documentElement
        val app = root.getElementsByTagName("application").item(0) as Element
        val hubName = swPackage.get() + ".HubActivity"

        // <application> hijos -> app_components.txt
        val comps = StringBuilder()
        (0 until app.childNodes.length).map { app.childNodes.item(it) }.filterIsInstance<Element>().forEach { c ->
            if (c.getAttributeNS(androidNs, "name") == hubName) {
                // En Sketchware el lanzador es MainActivity: HubActivity pierde MAIN/LAUNCHER.
                val filters = c.getElementsByTagName("intent-filter")
                (0 until filters.length).map { filters.item(it) }.forEach { c.removeChild(it) }
            }
            xmlOf(c, "        ", comps)
        }
        File(sw, "app_components.txt").writeText(comps.toString())

        // atributos de <application> que Sketchware no escribe por sí mismo
        val reserved = setOf("name", "icon", "label", "allowBackup", "usesCleartextTraffic", "requestLegacyExternalStorage")
        val entries = ArrayList<Pair<String, String>>()
        val appAttrs = app.attributes
        for (i in 0 until appAttrs.length) {
            val a = appAttrs.item(i)
            if (a.namespaceURI != androidNs || a.localName in reserved) continue
            entries += "_application_attrs" to "android:${a.localName}=\"${escape(a.nodeValue)}\""
        }

        // permisos + elementos de nivel manifest (permission, uses-feature, queries...)
        val permissions = ArrayList<String>()
        val extras = StringBuilder()
        (0 until root.childNodes.length).map { root.childNodes.item(it) }.filterIsInstance<Element>().forEach { e ->
            when (e.tagName) {
                "application", "uses-sdk" -> Unit
                "uses-permission" -> {
                    val sb = StringBuilder("android:name=\"${e.getAttributeNS(androidNs, "name")}\"")
                    e.getAttributeNS(androidNs, "maxSdkVersion").takeIf { it.isNotEmpty() }?.let { sb.append(" android:maxSdkVersion=\"$it\"") }
                    permissions += sb.toString()
                }
                else -> xmlOf(e, "    ", extras)
            }
        }
        check(permissions.size >= 2) { "Se esperaban al menos 2 permisos en el manifest fusionado" }
        // Sketchware escribe "<uses-permission " + valor + " />": el primer valor abre/cierra un
        // permiso, inyecta los elementos extra y deja abierto el segundo permiso para su " />".
        val carrierOpen = permissions[0]
        val carrierClose = permissions[1]
        entries += "_application_permissions" to "$carrierOpen />\n$extras    <uses-permission $carrierClose"
        permissions.drop(2).forEach { entries += "_application_permissions" to it }

        File(sw, "attributes.json").writeText(
            entries.joinToString(",\n", "[\n", "\n]\n") { (n, v) -> "  {\"name\": ${json(n)}, \"value\": ${json(v)}}" },
        )
    }
}

androidComponents {
    onVariants { variant ->
        variant.instrumentation.transformClassesWith(NavDisplayZIndexFallback::class.java, InstrumentationScope.ALL) {}
        variant.instrumentation.setAsmFramesComputationMode(FramesComputationMode.COMPUTE_FRAMES_FOR_INSTRUMENTED_METHODS)
    }

    onVariants(selector().withBuildType("release")) { variant ->
        val runtimeClasspath = configurations.getByName("${variant.name}RuntimeClasspath")
        val dependencyRes =
            runtimeClasspath.incoming
                .artifactView {
                    attributes { attribute(Attribute.of("artifactType", String::class.java), "android-res") }
                    lenient(true)
                }.files
        val exportTask =
            tasks.register<ExportSketchwareTask>("exportSketchware") {
                group = "hydra"
                description = "Genera la librería local hydra-core y la configuración de manifest para Sketchware-Pro"
                apkDirectory.set(variant.artifacts.get(SingleArtifact.APK))
                mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
                // Prioridad AGP: módulo propio > dependencias en orden de classpath.
                resDirectories.from(project.file("src/main/res"))
                resDirectories.from(dependencyRes)
                desugarJars.from(configurations.getByName("coreLibraryDesugaring"))
                desugarJars.from(hydraDesugarConfig)
                bootClasspath.from(androidComponents.sdkComponents.bootClasspath)
                fallbackR8.from(hydraR8)
                r8Config.set(r8PrintedConfig)
                sdkDirectory.set(androidComponents.sdkComponents.sdkDirectory.map { it.asFile.absolutePath })
                buildToolsVersion.set(android.buildToolsVersion)
                swPackage.set("com.hydra.music")
                minSdk.set(26)
                targetSdk.set(providers.gradleProperty("hydra.sw.targetSdk").map(String::toInt).orElse(36))
                androidJarApi.set(providers.gradleProperty("hydra.sw.androidJarApi").map(String::toInt).orElse(36))
                shrink.set(providers.gradleProperty("hydra.sw.shrink").map(String::toBoolean).orElse(true))
                dexHeap.set(providers.gradleProperty("hydra.sw.dexHeap").orElse("6g"))
                outputDirectory.set(layout.buildDirectory.dir("outputs/sketchware"))
            }
        variant.artifacts
            .forScope(ScopedArtifacts.Scope.ALL)
            .use(exportTask)
            .toGet(ScopedArtifact.CLASSES, ExportSketchwareTask::allJars, ExportSketchwareTask::allDirs)
    }
}
