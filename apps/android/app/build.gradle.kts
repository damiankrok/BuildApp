import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// ---------------------------------------------------------------------------
// Preview identity: one signing key, a versionCode that only goes up
// ---------------------------------------------------------------------------

/**
 * Android installs an APK as an UPDATE of the app already on the phone only
 * when both are signed by the same certificate and the new versionCode is not
 * lower. Both used to fail for CI builds: every runner signed with its own
 * freshly generated `~/.android/debug.keystore`, and versionCode was a
 * constant 1. So the owner could never update the installed preview; Android
 * refused each new APK as a signature mismatch.
 *
 * The fix is a stable PREVIEW identity that is deliberately not a secret:
 * `apps/android/keystore/preview.keystore`, committed, password and alias in
 * the README next to it. It signs nothing but this preview app and grants
 * nothing (see that README). Each of the four values can be replaced from the
 * environment, so a private key kept in CI secrets needs no code change:
 *
 *   BUILDPLAN_PREVIEW_KEYSTORE            path to a keystore file (PKCS12 or JKS)
 *   BUILDPLAN_PREVIEW_KEYSTORE_PASSWORD   its store password
 *   BUILDPLAN_PREVIEW_KEY_ALIAS           the key alias inside it
 *   BUILDPLAN_PREVIEW_KEY_PASSWORD        that key's password (defaults to the store password)
 *
 * Blank values count as unset, so a CI job may map secrets that do not exist yet.
 */
fun previewEnv(name: String): String? =
    providers.environmentVariable(name).orNull?.trim()?.takeIf { it.isNotEmpty() }

val previewKeystoreFile: File =
    previewEnv("BUILDPLAN_PREVIEW_KEYSTORE")?.let { rootProject.file(it) }
        ?: rootProject.file("keystore/preview.keystore")
val previewKeystorePassword: String = previewEnv("BUILDPLAN_PREVIEW_KEYSTORE_PASSWORD") ?: "buildplan-preview"
val previewKeyAlias: String = previewEnv("BUILDPLAN_PREVIEW_KEY_ALIAS") ?: "buildplan-preview"
val previewKeyPassword: String = previewEnv("BUILDPLAN_PREVIEW_KEY_PASSWORD") ?: previewKeystorePassword

if (!previewKeystoreFile.isFile) {
    throw GradleException(
        "Preview signing keystore not found: ${previewKeystoreFile.path}\n" +
            "The committed key is apps/android/keystore/preview.keystore. If BUILDPLAN_PREVIEW_KEYSTORE is set " +
            "it must name an existing keystore file.",
    )
}

/** SHA-256 of the DER certificate, formatted the way `apksigner verify --print-certs` prints it. */
fun signerSha256Of(keystore: File, storePassword: String, alias: String): String {
    val store = listOf("PKCS12", "JKS").firstNotNullOfOrNull { type ->
        runCatching {
            KeyStore.getInstance(type).also { ks -> keystore.inputStream().use { ks.load(it, storePassword.toCharArray()) } }
        }.getOrNull()
    } ?: throw GradleException("Cannot open preview keystore ${keystore.path}: wrong password or not a PKCS12/JKS keystore")
    val cert = store.getCertificate(alias)
        ?: throw GradleException("Preview keystore ${keystore.path} has no key with alias '$alias' (it has: ${store.aliases().toList()})")
    return MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }
}

// Opening the keystore here also fails fast, with a readable message, on a
// wrong password or alias — before AGP gets to the packaging step.
val previewSignerSha256: String = signerSha256Of(previewKeystoreFile, previewKeystorePassword, previewKeyAlias)

/**
 * versionCode is DERIVED, never typed in, because it must grow on every build
 * the owner might install:
 *
 *   in CI      GITHUB_RUN_NUMBER          versionCode = 1000 + run,   versionName = 0.<run>.0-preview
 *   locally    git rev-list --count HEAD  versionCode = commit count, versionName = 0.<count>.0-local
 *   no git     (a source tarball)         versionCode = 1,            versionName = 0.0.1-local
 *
 * The workflow run number only ever rises, so consecutive CI APKs always
 * update each other. CI starts at 1001 and gains at least one per push while
 * the commit count gains one per commit, so a CI APK also outranks a local
 * one; the reverse (a local build on top of a CI install) is the one case
 * that needs `adb install -r -d`, which Android allows for a debuggable app.
 *
 * The run number belongs to the workflow FILE (`buildapp-ci.yml`): if that
 * file is ever renamed its counter restarts at 1, and PREVIEW_VERSION_CODE_BASE
 * must then be raised above the last versionCode that was published.
 */
val PREVIEW_VERSION_CODE_BASE = 1000

data class PreviewVersion(val code: Int, val name: String, val source: String)

fun gitStdout(vararg args: String): String? = try {
    providers.exec {
        commandLine("git", *args)
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().takeIf { it.isNotEmpty() }
} catch (_: Exception) {
    null // git is not installed
}

/**
 * An owner test build made outside CI has to install over the CI preview the owner already has, whose versionCode
 * (1000 + run) is above any commit count. `-PpreviewVersionCode=<n>` sets it explicitly, and the versionName says so
 * (`-owner`), so the APK never passes for a CI build. Whoever passes it picks n above the last published preview.
 */
val ownerVersionCode: Int? = providers.gradleProperty("previewVersionCode").orNull?.trim()?.toIntOrNull()?.takeIf { it > 0 }

val previewVersion: PreviewVersion = run {
    val runNumber = previewEnv("GITHUB_RUN_NUMBER")?.toIntOrNull()
    val commits = if (runNumber == null) gitStdout("rev-list", "--count", "HEAD")?.toIntOrNull() else null
    when {
        ownerVersionCode != null -> PreviewVersion(ownerVersionCode, "0.$ownerVersionCode.0-owner", "-PpreviewVersionCode=$ownerVersionCode (owner test build)")
        runNumber != null -> PreviewVersion(PREVIEW_VERSION_CODE_BASE + runNumber, "0.$runNumber.0-preview", "GITHUB_RUN_NUMBER=$runNumber")
        commits != null && commits > 0 -> PreviewVersion(commits, "0.$commits.0-local", "git rev-list --count HEAD")
        else -> PreviewVersion(1, "0.0.1-local", "no git history available")
    }
}

/**
 * BUILDPLAN-OWNER-005T: an opt-in side-by-side test app for a visual review. `-PvisualReview=005t` installs as
 * `com.buildplan.preview.visual005t` with the label "BuildPlan 3D – test", beside the owner's installed preview:
 * it neither updates nor replaces it, shares none of its data, and its versionCode does not compete with the
 * preview's. Absent — every normal build — the app's id, label and versionCode are exactly as before.
 */
val visualReview: String? = providers.gradleProperty("visualReview").orNull?.trim()?.takeIf { it.isNotEmpty() }?.also {
    if (!Regex("[a-z0-9]{1,16}").matches(it)) throw GradleException("visualReview must be 1-16 lowercase letters or digits, got '$it'")
}

/**
 * The version for the store (`bundleRelease`) has a name and a key of its own, so it never meets the preview on a phone.
 *
 *   -PstoreApplicationId=<id>              its applicationId; it cannot be changed once it has been published
 *   BUILDPLAN_UPLOAD_KEYSTORE              path to the owner's upload keystore, which stays outside the repository
 *   BUILDPLAN_UPLOAD_KEYSTORE_PASSWORD, BUILDPLAN_UPLOAD_KEY_ALIAS, BUILDPLAN_UPLOAD_KEY_PASSWORD
 */
val storeApplicationId: String = providers.gradleProperty("storeApplicationId").orNull?.trim()?.takeIf { it.isNotEmpty() } ?: "pl.buildplan.app"
val uploadKeystore: String? = previewEnv("BUILDPLAN_UPLOAD_KEYSTORE")

val previewCommit: String = previewEnv("GITHUB_SHA") ?: gitStdout("rev-parse", "HEAD") ?: "unknown"

// ---------------------------------------------------------------------------
// Analyzer service address
// ---------------------------------------------------------------------------

/**
 * Where the Analyzer screen sends project links: the base URL of a deployed
 * `apps/analyzer-api` service (docs/ANALYZER_API.md). It is an ADDRESS, not a
 * secret — the API has no key, token or cookie, and nothing secret is read
 * here. Taken from, in order:
 *
 *   -PanalyzerApiBaseUrl=https://...    Gradle property
 *   ANALYZER_API_BASE_URL=https://...   environment (a CI repository variable)
 *
 * Empty when neither is set: the app then says no analyzer service is
 * configured and lets the owner type an address on the phone. The app accepts
 * https only and refuses anything else at runtime; a non-https value is
 * warned about here rather than silently shipped.
 */
val analyzerApiBaseUrl: String =
    providers.gradleProperty("analyzerApiBaseUrl").orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: previewEnv("ANALYZER_API_BASE_URL")
        ?: ""

if (analyzerApiBaseUrl.isNotEmpty() && !analyzerApiBaseUrl.startsWith("https://")) {
    logger.warn("ANALYZER_API_BASE_URL is not an https:// address; the app will refuse it and report that no analyzer is configured.")
}

/** `value` as a Java string literal for BuildConfig: quotes, backslashes and control characters escaped. */
fun javaStringLiteral(value: String): String = buildString {
    append('"')
    for (c in value) {
        when {
            c == '\\' -> append("\\\\")
            c == '"' -> append("\\\"")
            // Octal rather than \uXXXX: javac turns unicode escapes into characters before it reads a literal.
            c.code < 0x20 || c.code == 0x7f -> append('\\').append(Integer.toOctalString(c.code).padStart(3, '0'))
            c.code > 0x7e -> append("\\u").append(Integer.toHexString(c.code).padStart(4, '0'))
            else -> append(c)
        }
    }
    append('"')
}

// ---------------------------------------------------------------------------
// The analyzer on this phone (BUILDAPP-03Y2)
// ---------------------------------------------------------------------------

/**
 * The APK embeds the PRODUCTION analyzer and a Node runtime to run it:
 *
 *   assets/local-analyzer/   analyzer.mjs (the pipeline, bundled from the same
 *                            TypeScript the analyzer API runs), main.mjs,
 *                            manifest.json — written at build time by
 *                            apps/local-analyzer/build.mjs, never committed;
 *                            and (BUILDPLAN-ANALYZER-005H) the external numeric
 *                            recogniser: ocr-worker.mjs, ONNX Runtime Web's
 *                            ort-wasm-simd-threaded.{wasm,mjs} and
 *                            models/PP-OCRv6_tiny_rec.{onnx,dict.json}, each
 *                            verified against its pin — no .so, no Gradle
 *                            dependency, nothing downloaded at run time
 *   lib/<abi>/libjavet-node-android.*.so   Node 26.14.0, fetched and verified by
 *                            tools/fetch-node-runtime.mjs (arm64-v8a for
 *                            phones, x86_64 for the emulator test)
 *   lib/<abi>/libbuildapp_node_bridge.so   src/main/cpp: node::Start over JNI
 *   lib/<abi>/libc++_shared.so             the bridge's C++ runtime, from the NDK
 *
 * `-PlocalAnalyzer=false` builds the same app without any of it — the size
 * baseline the stage report measures against; the app then offers only the
 * analyzer service. Building the bundle needs Node and `npm ci` at the
 * repository root, as the scene export already does.
 */
val localAnalyzerEmbedded: Boolean = providers.gradleProperty("localAnalyzer").orNull?.trim()?.lowercase() != "false"
val repositoryRoot: File = rootProject.projectDir.parentFile.parentFile
val nodeExecutable: String = previewEnv("NODE") ?: "node"
val nodeRuntimeDir: File = rootProject.file("third_party/node-runtime")

/** Runs apps/local-analyzer/build.mjs into a generated source folder AGP adds to the variant's assets. */
abstract class BundleLocalAnalyzerTask : DefaultTask() {
    @get:Inject abstract val exec: ExecOperations

    @get:Input abstract val node: Property<String>

    @get:Input abstract val script: Property<String>

    /** false: the production bundle (app assets); true: the TEST-ONLY fixture launcher (androidTest assets). */
    @get:Input abstract val fixture: Property<Boolean>

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @get:OutputFile abstract val metaFile: RegularFileProperty

    init {
        // The bundle is made from the whole TypeScript workspace; esbuild takes a second, so it is simply rebuilt.
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun bundle() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        val args = mutableListOf(script.get())
        if (fixture.get()) {
            // the fixture files alone, into the test APK's assets; the production bundle goes to a throwaway folder
            args += listOf("--out", File(temporaryDir, "unused").path, "--fixture-out", File(out, "local-analyzer-fixture").path)
        } else {
            args += listOf("--out", File(out, "local-analyzer").path)
        }
        args += listOf("--meta-out", metaFile.get().asFile.path)
        exec.exec { commandLine(listOf(node.get()) + args) }
    }
}

/**
 * 1418: the house editor's engine (apps/house-editor: editor.mjs, main.mjs, manifest.json) into the app's assets, for the
 * same embedded runtime. Written at build time like the analyzer's bundle, never committed.
 */
abstract class BundleHouseEditorTask : DefaultTask() {
    @get:Inject abstract val exec: ExecOperations

    @get:Input abstract val node: Property<String>

    @get:Input abstract val script: Property<String>

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @get:OutputFile abstract val metaFile: RegularFileProperty

    init {
        // The bundle is made from the TypeScript workspace; esbuild takes a second, so it is simply rebuilt.
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun bundle() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        exec.exec { commandLine(node.get(), script.get(), "--out", File(out, "house-editor").path, "--meta-out", metaFile.get().asFile.path) }
    }
}

val bundleHouseEditor = tasks.register<BundleHouseEditorTask>("bundleHouseEditor") {
    group = "build"
    description = "Bundle the house editor's engine (apps/house-editor) into the app's assets."
    node.set(nodeExecutable)
    script.set(File(repositoryRoot, "apps/house-editor/build.mjs").path)
    outputDir.set(layout.buildDirectory.dir("generated/house-editor/assets"))
    metaFile.set(layout.buildDirectory.file("house-editor/meta.json"))
}

/** Fetches the embedded Node runtime (integrity-checked) into third_party/, once. */
abstract class FetchNodeRuntimeTask : DefaultTask() {
    @get:Inject abstract val exec: ExecOperations

    @get:Input abstract val node: Property<String>

    @get:Input abstract val script: Property<String>

    @get:Internal abstract val outputDir: DirectoryProperty

    @TaskAction
    fun fetch() {
        exec.exec { commandLine(node.get(), script.get(), "--out", outputDir.get().asFile.path) }
    }
}

val bundleLocalAnalyzer = tasks.register<BundleLocalAnalyzerTask>("bundleLocalAnalyzer") {
    group = "build"
    description = "Bundle the production analyzer (apps/local-analyzer) into the app's assets."
    node.set(nodeExecutable)
    script.set(File(repositoryRoot, "apps/local-analyzer/build.mjs").path)
    fixture.set(false)
    outputDir.set(layout.buildDirectory.dir("generated/local-analyzer/assets"))
    metaFile.set(layout.buildDirectory.file("local-analyzer/meta.json"))
}

val bundleLocalAnalyzerFixture = tasks.register<BundleLocalAnalyzerTask>("bundleLocalAnalyzerFixture") {
    group = "build"
    description = "Bundle the TEST-ONLY synthetic publisher launcher into the instrumentation test APK's assets."
    node.set(nodeExecutable)
    script.set(File(repositoryRoot, "apps/local-analyzer/build.mjs").path)
    fixture.set(true)
    outputDir.set(layout.buildDirectory.dir("generated/local-analyzer/test-assets"))
    metaFile.set(layout.buildDirectory.file("local-analyzer/fixture-meta.json"))
}

/** 005H: the recogniser's pinned model and dictionary (SHA-256 refused on mismatch), once; the bundle copies them. */
val fetchRecogniserModel = tasks.register<FetchNodeRuntimeTask>("fetchRecogniserModel") {
    group = "build"
    description = "Fetch and verify the external numeric recogniser's model (PP-OCRv6_tiny_rec, pinned by SHA-256)."
    node.set(nodeExecutable)
    script.set(File(repositoryRoot, "packages/numeric-recogniser-ort/tools/fetch-model.mjs").path)
    outputDir.set(File(repositoryRoot, "packages/numeric-recogniser-ort/models"))
}
/** SOURCE-01: the image-content encoder, built from its pinned upstream weights (no weight is committed). */
val fetchImageRoleEncoder = tasks.register<FetchNodeRuntimeTask>("fetchImageRoleEncoder") {
    group = "build"
    description = "Fetch timm MobileNetV4-conv-small at its pinned revision and build the pinned ONNX encoder (SHA-256 refused on mismatch)."
    node.set(nodeExecutable)
    script.set(File(repositoryRoot, "packages/numeric-recogniser-ort/tools/fetch-image-role.mjs").path)
    outputDir.set(File(repositoryRoot, "packages/numeric-recogniser-ort/models"))
}
bundleLocalAnalyzer.configure { dependsOn(fetchRecogniserModel, fetchImageRoleEncoder) }
bundleLocalAnalyzerFixture.configure { dependsOn(fetchRecogniserModel, fetchImageRoleEncoder) }

val fetchNodeRuntime = tasks.register<FetchNodeRuntimeTask>("fetchNodeRuntime") {
    group = "build"
    description = "Fetch and verify the embedded Node runtime (Node 26.14.0)."
    node.set(nodeExecutable)
    script.set(rootProject.file("tools/fetch-node-runtime.mjs").path)
    outputDir.set(nodeRuntimeDir)
}

if (localAnalyzerEmbedded) {
    // CMake links the bridge against the runtime, so the runtime must be there before any native configure step.
    tasks.matching { it.name.startsWith("configureCMake") || it.name.startsWith("buildCMake") || it.name == "preBuild" }
        .configureEach { dependsOn(fetchNodeRuntime) }
}

logger.lifecycle(
    "BuildPlan Model Preview: versionCode ${previewVersion.code}, versionName ${previewVersion.name} " +
        "(from ${previewVersion.source}); signing with ${previewKeystoreFile.path} alias '$previewKeyAlias' " +
        "(signer SHA-256 $previewSignerSha256); analyzer service: ${analyzerApiBaseUrl.ifEmpty { "not configured" }}; " +
        "local analyzer: ${if (localAnalyzerEmbedded) "embedded (Node 26.14.0)" else "not embedded (-PlocalAnalyzer=false)"}",
)

android {
    namespace = "com.buildplan.preview"
    compileSdk = 36
    // The NDK builds the JNI bridge to the embedded Node runtime and strips the runtime when packaging it.
    ndkVersion = "27.3.13750724"

    defaultConfig {
        // Deliberately NOT com.buildplan.app: the owner keeps the older
        // BuildPlan prototype installed, and a different signing key on the
        // same id would be an update/signature conflict rather than a
        // second app. This preview must be installable alongside it.
        applicationId = "com.buildplan.preview"
        if (visualReview != null) applicationIdSuffix = ".visual$visualReview"
        manifestPlaceholders["appLabel"] = if (visualReview != null) "BuildPlan 3D – test" else "@string/app_name"
        minSdk = 26
        targetSdk = 36
        versionCode = previewVersion.code
        versionName = previewVersion.name
        // One permission, INTERNET, for the Analyzer screen; the bundled scenes need none.
        buildConfigField("String", "ANALYZER_API_BASE_URL", javaStringLiteral(analyzerApiBaseUrl))
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        if (localAnalyzerEmbedded) {
            externalNativeBuild {
                cmake {
                    // The bridge links against the fetched runtime; 16 KB pages: CMakeLists.txt.
                    arguments += listOf("-DANDROID_STL=c++_shared", "-DLIBNODE_DIR=${nodeRuntimeDir.path}")
                }
            }
        }
    }

    if (localAnalyzerEmbedded) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            // arm64 is the phone artifact; the universal APK is the fallback
            // for an owner who does not know their device's ABI.
            isUniversalApk = true
        }
    }

    signingConfigs {
        // The stable preview identity described at the top of this file.
        create("preview") {
            storeFile = previewKeystoreFile
            storePassword = previewKeystorePassword
            keyAlias = previewKeyAlias
            keyPassword = previewKeyPassword
        }
        if (uploadKeystore != null) create("upload") {
            storeFile = rootProject.file(uploadKeystore)
            storePassword = previewEnv("BUILDPLAN_UPLOAD_KEYSTORE_PASSWORD") ?: throw GradleException("BUILDPLAN_UPLOAD_KEYSTORE_PASSWORD is not set")
            keyAlias = previewEnv("BUILDPLAN_UPLOAD_KEY_ALIAS") ?: throw GradleException("BUILDPLAN_UPLOAD_KEY_ALIAS is not set")
            keyPassword = previewEnv("BUILDPLAN_UPLOAD_KEY_PASSWORD") ?: storePassword
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            // This is the APK the owner uses. Android never compiles a debuggable app ahead of time and Compose runs
            // several times slower in one, so it is debuggable only on request (-PpreviewDebuggable=true).
            isDebuggable = providers.gradleProperty("previewDebuggable").orNull == "true"
            // Not the machine's ~/.android/debug.keystore: the same key on
            // every machine and every CI run, so each assembleDebug APK
            // installs as an update over the previous one.
            signingConfig = signingConfigs.getByName("preview")
            buildConfigField("boolean", "DEV_TOOLS", "true")
        }
        release {
            isMinifyEnabled = false
            // Signed only with the owner's own key, given from outside; without one the bundle stays unsigned.
            signingConfig = signingConfigs.findByName("upload")
            buildConfigField("boolean", "DEV_TOOLS", "false")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.all { it.useJUnit() }
    }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
        // Native libraries are stored COMPRESSED in the APK and extracted at
        // install (the pre-AGP-3.6 default): the embedded runtime is ~61 MB
        // stripped and ~21 MB compressed, and the owner downloads the APK
        // itself. Both variants of the build use it, so the size report's
        // with/without difference is the runtime alone.
        jniLibs { useLegacyPackaging = true }
    }
}

/** Copies the shipped scenes (the showcase, then the houses delivered through the link) and their index into a generated folder AGP adds to the variant's assets. */
abstract class ShipShowcaseScenesTask : DefaultTask() {
    @get:InputDirectory abstract val scenes: DirectoryProperty

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun ship() {
        val source = scenes.get().asFile
        val out = File(outputDir.get().asFile, "scenes")
        out.deleteRecursively()
        out.mkdirs()
        val parsed = groovy.json.JsonSlurper().parse(File(source, "index.json"))
        val entries = (parsed as? List<*>)?.filterIsInstance<Map<*, *>>() ?: throw GradleException("app/scenes/index.json is not a list of scenes")
        val shipped = entries.filter { it["showcase"] != null }
        // v3.60.2: the showcase first, then each house delivered through the link (the registry marks them all)
        if (shipped.isEmpty()) throw GradleException("no exported scene is marked as shipped (showcase)")
        for (e in shipped) {
            val asset = e["asset"] as? String ?: throw GradleException("the showcase entry names no asset")
            File(source, asset).copyTo(File(out, asset), overwrite = true)
            // 1418: the accepted model the scene was compiled from, which the house editor starts from.
            val model = "${e["key"]}.model.json"
            val from = File(source, model)
            if (!from.isFile) throw GradleException("app/scenes/$model is missing: without it the house cannot be edited (npm run mobile:export-scenes)")
            from.copyTo(File(out, model), overwrite = true)
        }
        File(out, "index.json").writeText(groovy.json.JsonOutput.toJson(shipped))
    }
}

val shipShowcaseScenes = tasks.register<ShipShowcaseScenesTask>("shipShowcaseScenes") {
    group = "build"
    description = "Put the showcase scene alone into the app's assets."
    scenes.set(layout.projectDirectory.dir("scenes"))
    outputDir.set(layout.buildDirectory.dir("generated/scenes/assets"))
}

androidComponents {
    onVariants(selector().withBuildType("release")) { it.applicationId.set(storeApplicationId) }
    onVariants { variant ->
        // The app ships the showcase house alone (OWNER, 2026-12-01): every other exported scene stays in
        // app/scenes for the tests and the developer tools, and never reaches the APK.
        variant.sources.assets?.addGeneratedSourceDirectory(shipShowcaseScenes, ShipShowcaseScenesTask::outputDir)
        if (localAnalyzerEmbedded) {
            variant.sources.assets?.addGeneratedSourceDirectory(bundleLocalAnalyzer, BundleLocalAnalyzerTask::outputDir)
            variant.sources.assets?.addGeneratedSourceDirectory(bundleHouseEditor, BundleHouseEditorTask::outputDir)
            variant.androidTest?.sources?.assets?.addGeneratedSourceDirectory(bundleLocalAnalyzerFixture, BundleLocalAnalyzerTask::outputDir)
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.serialization.json)

    // Filament renders the scene. Only the core artifact: the materials are
    // this app's own .filamat packages and the camera maths is plain Kotlin,
    // so neither gltfio nor filament-utils is pulled in — nothing here can
    // load a mesh file, because the building comes from the compiler.
    implementation(libs.filament.android)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)

    // The on-device tests (src/androidTest), run on an emulator in CI: the local
    // analyzer, and the 3D place reached through the real navigation (INTEGRATION-003C),
    // which drives Compose by its semantics and presses the system back key.
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.espresso.core)
}

// ---------------------------------------------------------------------------
// Scene assets
// ---------------------------------------------------------------------------

/**
 * The scene bundles are DERIVED data written by `npm run mobile:export-scenes`
 * from the CanonicalBuildingModel into `app/scenes` (every exported scene: the
 * tests read them all). Gradle never generates geometry; it ships into the APK
 * only the scene the registry marks as the showcase, under an index of that one
 * entry, and refuses to build an APK that would ship with no model in it.
 */
val sceneAssetsDir: File = layout.projectDirectory.dir("scenes").asFile


val checkSceneAssets = tasks.register("checkSceneAssets") {
    group = "verification"
    description = "Fail early if the exported mobile scene bundles are missing."
    val dir = sceneAssetsDir
    doLast {
        val index = File(dir, "index.json")
        if (!index.isFile) {
            throw GradleException(
                "No mobile scene bundles in ${dir.path}.\n" +
                    "They are derived from the CanonicalBuildingModel — generate them from the repo root with:\n" +
                    "    npm run mobile:export-scenes",
            )
        }
        val scenes = dir.listFiles { f: File -> f.name.endsWith(".scene.json") }?.size ?: 0
        if (scenes == 0) throw GradleException("index.json is present in ${dir.path} but no *.scene.json bundle is")
    }
}

tasks.named("preBuild") { dependsOn(checkSceneAssets) }

// ---------------------------------------------------------------------------
// Delivery: the APKs under their download names, plus VERSION.txt
// ---------------------------------------------------------------------------

/**
 * VERSION.txt travels next to the APKs so a downloaded artifact says which
 * versionCode it carries and which key signed it, without unpacking an APK.
 * CI compares the signer written here with what `apksigner` reads back from
 * the APK (tools/verify-preview-signature.sh). Only plain values are captured
 * below: the configuration cache cannot serialize references to this script.
 */
val previewVersionFile = tasks.register("previewVersionFile") {
    group = "build"
    description = "Write VERSION.txt: the preview APKs' versionCode, versionName, commit and signing key."
    val out = layout.buildDirectory.file("preview-version/VERSION.txt")
    val applicationId: String = (android.defaultConfig.applicationId ?: android.namespace ?: "com.buildplan.preview") + (android.defaultConfig.applicationIdSuffix ?: "")
    val versionCode: Int = previewVersion.code
    val versionName: String = previewVersion.name
    val versionSource: String = previewVersion.source
    val commit: String = previewCommit
    val keystorePath: String = previewKeystoreFile.path
    val alias: String = previewKeyAlias
    val signer: String = previewSignerSha256
    inputs.property("applicationId", applicationId)
    inputs.property("versionCode", versionCode)
    inputs.property("versionName", versionName)
    inputs.property("versionSource", versionSource)
    inputs.property("commit", commit)
    inputs.property("keyAlias", alias)
    inputs.property("signer", signer)
    inputs.file(previewKeystoreFile)
    outputs.file(out)
    doLast {
        out.get().asFile.writeText(
            """
            applicationId=$applicationId
            versionCode=$versionCode
            versionName=$versionName
            versionSource=$versionSource
            commit=$commit
            signingKeystore=$keystorePath
            signingKeyAlias=$alias
            signerCertSha256=$signer
            """.trimIndent() + "\n",
        )
    }
}

/**
 * Collect the split APKs under the names the owner is told to download.
 * `app-arm64-v8a-debug.apk` means nothing on a phone's download list;
 * `BuildPlan-Model-Preview-arm64-v8a-debug.apk` does.
 */
tasks.register<Copy>("previewApks") {
    group = "build"
    description = "Assemble the debug APKs and collect them, with VERSION.txt, under their delivery names."
    dependsOn("assembleDebug")
    from(layout.buildDirectory.dir("outputs/apk/debug")) { include("*.apk") }
    from(previewVersionFile)
    into(layout.buildDirectory.dir("preview-apks"))
    rename("""^app-(.+)-debug\.apk$""", "BuildPlan-Model-Preview-$1-debug.apk")
}
