plugins {
    kotlin("multiplatform") version "2.2.21"
    kotlin("plugin.serialization") version "2.2.21"
    kotlin("plugin.compose") version "2.2.21"
    id("org.jetbrains.compose") version "1.9.3"
}

// The app lives in apps/android and stays there: the same files are compiled for the iPhone. What Android and the JVM give
// them stands in src/iosMain under the names they ask for, and the few files that are Android through and through (a
// service, a receiver, the Filament view) have an iPhone file of their own in src/iosMain instead.
val android = rootDir.resolve("../android/app/src/main")
val ownFiles = rootDir.resolve("android-only.txt")
val sharedSources = layout.buildDirectory.dir("generated/app")

/** Copies the app's sources, with the JVM's default imports written beside the package, so that line numbers stay. */
abstract class AppSources : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val from: DirectoryProperty
    @get:InputFile abstract val skipped: RegularFileProperty
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val strings: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val fonts: ConfigurableFileCollection
    @get:OutputDirectory abstract val into: DirectoryProperty

    @TaskAction
    fun copy() {
        val root = from.get().asFile
        val out = into.get().asFile.apply { deleteRecursively(); mkdirs() }
        val skip = skipped.get().asFile.readLines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toSet()
        skip.forEach { require(root.resolve(it).isFile) { "android-only.txt names $it, which the app does not have" } }
        root.walkTopDown().filter { it.extension == "kt" }.forEach { file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            if (path in skip) return@forEach
            val text = file.readText().let { t -> PACKAGE.find(t)?.let { t.replaceRange(it.range, "${it.value}; import java.lang.Math; import java.lang.System; import java.lang.InterruptedException; import java.lang.SecurityException; import java.lang.Runnable; import java.lang.Thread; import java.lang.synchronized; import java.lang.format; import java.lang.lowercase; import java.lang.uppercase; import java.lang.titlecase; import java.lang.Integer; import java.lang.javaClass; import java.lang.java; import java.lang.name; import java.lang.Runtime; import java.util.merge; import java.util.binarySearch; import java.util.putIfAbsent; import java.util.sortedMapOf; import java.util.sortedSetOf; import java.util.toSortedMap; import java.util.toSortedSet; import java.io.toByteArray; import java.io.toString; import java.io.String; import java.lang.StackOverflowError; import kotlinx.coroutines.IO; import kotlin.jvm.*; import java.io.Charsets; import java.io.inputStream; import com.buildplan.ios.*") } ?: t }
            out.resolve(path).apply { parentFile.mkdirs(); writeText(text) }
        }
        out.resolve("R.kt").writeText(resources())
    }

    /** The app's words, as the numbers the code knows them by and the table behind them. */
    private fun resources(): String {
        val docs = strings.files.sorted().map { javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it) }
        fun all(tag: String) = docs.flatMap { d -> d.getElementsByTagName(tag).let { l -> (0 until l.length).map { l.item(it) as org.w3c.dom.Element } } }
        fun items(e: org.w3c.dom.Element) = e.getElementsByTagName("item").let { l -> (0 until l.length).map { l.item(it) as org.w3c.dom.Element } }
        val s = all("string"); val p = all("plurals"); val a = all("string-array")
        return buildString {
            appendLine("package com.buildplan.preview\n\nobject R {")
            fun names(kind: String, list: List<org.w3c.dom.Element>) {
                appendLine("    object $kind {")
                list.forEachIndexed { i, e -> appendLine("        const val ${e.getAttribute("name")} = $i") }
                appendLine("    }")
            }
            names("string", s); names("plurals", p); names("array", a)
            val f = fonts.files.map { it.nameWithoutExtension }.sorted()
            appendLine("    object font {"); f.forEachIndexed { i, n -> appendLine("        const val $n = $i") }; appendLine("    }")
            appendLine("}\n\ninternal object Words {\n    val font = listOf(${f.joinToString { "\"$it\"" }})")
            appendLine("    val string: Array<String> = arrayOf(")
            s.forEach { appendLine("        ${quote(it.textContent)},") }
            appendLine("    )\n    val plurals: Array<Map<String, String>> = arrayOf(")
            p.forEach { e -> appendLine("        mapOf(${items(e).joinToString { "\"${it.getAttribute("quantity")}\" to ${quote(it.textContent)}" }}),") }
            appendLine("    )\n    val array: Array<Array<String>> = arrayOf(")
            a.forEach { e -> appendLine("        arrayOf(${items(e).joinToString { quote(it.textContent) }}),") }
            appendLine("    )\n}")
        }
    }

    /** Android's own rules for a string in a resource: white space folds outside quotes, a backslash escapes. */
    private fun quote(raw: String): String {
        val out = StringBuilder(); var quoted = false; var i = 0; var space = false
        val t = raw.trim()
        while (i < t.length) {
            val c = t[i]
            when {
                c == '"' -> quoted = !quoted
                c == '\\' && i + 1 < t.length -> {
                    if (space) { out.append(' '); space = false }
                    i += 1
                    when (t[i]) {
                        'n' -> out.append('\n'); 't' -> out.append('\t')
                        'u' -> { out.append(t.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                        else -> out.append(t[i])
                    }
                }
                c.isWhitespace() && !quoted -> space = true
                else -> { if (space) { out.append(' '); space = false }; out.append(c) }
            }
            i += 1
        }
        return "\"" + out.toString().replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("\n", "\\n").replace("\t", "\\t") + "\""
    }

    companion object { private val PACKAGE = Regex("^package [\\w.]+", RegexOption.MULTILINE) }
}

val appSources = tasks.register<AppSources>("appSources") {
    from.set(android.resolve("java"))
    skipped.set(ownFiles)
    strings.from(fileTree(android.resolve("res/values")) { include("*.xml") })
    fonts.from(fileTree(android.resolve("res/font")))
    into.set(sharedSources)
}

kotlin {
    for (phone in listOf(iosArm64(), iosSimulatorArm64())) phone.binaries.framework { baseName = "Shared"; binaryOption("bundleId", "pl.buildplan.shared") }
    compilerOptions { optIn.addAll("kotlinx.cinterop.ExperimentalForeignApi", "kotlinx.cinterop.BetaInteropApi", "kotlin.experimental.ExperimentalNativeApi", "kotlin.native.runtime.NativeRuntimeApi", "androidx.compose.ui.ExperimentalComposeUiApi") }
    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation(compose.runtime); implementation(compose.foundation); implementation(compose.ui); implementation(compose.material3)
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            }
        }
        val iosMain by creating { dependsOn(commonMain); kotlin.srcDir(appSources) }
        val iosArm64Main by getting { dependsOn(iosMain) }
        val iosSimulatorArm64Main by getting { dependsOn(iosMain) }
    }
}
