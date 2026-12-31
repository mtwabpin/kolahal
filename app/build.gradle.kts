// REVIEWED: no
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.baselineprofile)
}

// Signing keys, from keystore.properties (git-ignored) or the environment (GitHub Actions):
// - the release key signs the APKs on GitHub: storeFile, storePassword, keyAlias, keyPassword, or
//   KOLAHAL_RELEASE_STORE_FILE, _STORE_PASSWORD, _KEY_ALIAS, _KEY_PASSWORD;
// - the upload key signs the bundle for Google Play: uploadStoreFile… or KOLAHAL_UPLOAD_….
// tools/make-keys.sh makes both.
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

/** File, store password, alias and key password of a key, or null when any is missing. */
fun signingKey(prefix: String, env: String): List<String>? {
    val values = listOf("storeFile", "storePassword", "keyAlias", "keyPassword").map { name ->
        val prop = if (prefix.isEmpty()) name else prefix + name.replaceFirstChar(Char::uppercase)
        val variable = "KOLAHAL_${env}_" + name.replace(Regex("([A-Z])"), "_$1").uppercase()
        keystoreProps.getProperty(prop) ?: System.getenv(variable)?.takeIf { it.isNotEmpty() }
    }
    return if (values.all { it != null }) values.map { it!! } else null
}
val releaseKey = signingKey("", "RELEASE")
val uploadKey = signingKey("upload", "UPLOAD")

android {
    namespace = "com.mtwabpin.kolahal"
    // Compose 1.13 asks for 37.1 or newer. targetSdk, what the app runs as, stays 37.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    // The NDK strips the native libraries (Lua, QuickJS) and keeps their symbols for Play: the
    // workflows install this version, as runner images don't always carry it.
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.mtwabpin.kolahal"
        minSdk = 28
        targetSdk = 37
        versionCode = 97
        versionName = "1.27.0-dev"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The call log, READ_CONTACTS and REQUEST_INSTALL_PACKAGES (`update`) are in the manifest; the play build
        // leaves them out. The accessibility service (double-tap / `lock`) and SYSTEM_ALERT_WINDOW (a one-off shader
        // over other apps) are in both builds: see LOCK_SERVICE and SHADER_OVER_APPS under play.
        buildConfigField("boolean", "LOCK_SERVICE", "true")
        buildConfigField("boolean", "CALL_LOG", "true")
        buildConfigField("boolean", "CONTACTS", "true")
        buildConfigField("boolean", "SELF_UPDATE", "true")
        buildConfigField("boolean", "SHADER_OVER_APPS", "true")
        // The Assistant (`assistant.page`, its settings page, its keys): full build only.
        buildConfigField("boolean", "ASSISTANT", "true")
        // The debug and fast builds: the developer's checks (Singleton, SharedSettings) and the Assistant's
        // hand-written answers (a question starting with `[`).
        buildConfigField("boolean", "DEV_BUILD", "false")
    }

    signingConfigs {
        releaseKey?.let { (file, storePass, alias, keyPass) ->
            create("release") {
                storeFile = rootProject.file(file)
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
        uploadKey?.let { (file, storePass, alias, keyPass) ->
            create("upload") {
                storeFile = rootProject.file(file)
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Without keystore.properties, sign with the debug key so the optimized build is still installable.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The native libraries' symbol tables go into the bundle (BUNDLE-METADATA), so Play
            // Console can read native crashes; the APKs carry the stripped libraries.
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
        }
        debug {
            applicationIdSuffix = ".debug"
            // -Pcoverage: JaCoCo for the test runs (tools/coverage.pl reads the reports). Off by
            // default: it instruments the debug build and slows it down.
            val coverage = providers.gradleProperty("coverage").isPresent
            enableUnitTestCoverage = coverage
            enableAndroidTestCoverage = coverage
            buildConfigField("boolean", "DEV_BUILD", "true")
        }
        // The debug app at release speed (`assembleFast`, then `adb install -r` over the debug build): R8 and the
        // release baseline profile as release, with the debug app's package (.debug), name (src/debug/res) and key,
        // so it replaces the debug build and keeps its data. DEV_BUILD as debug; no `update`, as a release APK can't
        // replace the debug app. Not debuggable, and its stack traces are obfuscated:
        // app/build/outputs/mapping/fast/mapping.txt reads them back (retrace). Device tests stay on debug.
        create("fast") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
            buildConfigField("boolean", "SELF_UPDATE", "false")
            buildConfigField("boolean", "DEV_BUILD", "true")
        }
        // Google Play (`bundlePlay`): the release build without the call log (src/play removes it), which Play's
        // policy keeps for phone, SMS and assistant apps: no calls in the log. The screen lock stays, with Play's
        // accessibility declaration (see LOCK_SERVICE below). No READ_CONTACTS either (Play's
        // Contacts policy): call, sms and contacts use Android's contact picker. No `update`: an app on Play updates
        // only through Play (src/play removes what it declares, R8 its code). Notification access stays: `notifs
        // enable` says what it reads and asks first, as Play's User Data policy wants. The bundle is signed with the
        // upload key; without one it stays unsigned, never debug-signed (Play refuses those).
        // `-PplayApk` signs with the release key instead, as the full build: the Play build's APK on
        // GitHub (`assemblePlay -PplayApk`), for phones where Play Protect blocks the full one.
        // The bundle must stay on the upload key: one run can't build it and the release-signed APK.
        if (providers.gradleProperty("playApk").isPresent && gradle.startParameter.taskNames.any { "bundle" in it.lowercase() }) {
            throw GradleException("-PplayApk signs the Play build with the release key: build the bundle in a run of its own")
        }
        create("play") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            if (!providers.gradleProperty("playApk").isPresent) signingConfig = signingConfigs.findByName("upload")
            buildConfigField("boolean", "CALL_LOG", "false")
            buildConfigField("boolean", "CONTACTS", "false")
            buildConfigField("boolean", "SELF_UPDATE", "false")
            buildConfigField("boolean", "ASSISTANT", "false")
            // A one-off shader over other apps (SYSTEM_ALERT_WINDOW) is in the Play build too. The switch
            // stays so it can be taken out again if Google refuses it: set this to "false" and add to
            // src/play/AndroidManifest.xml <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW"
            // tools:node="remove" />. Nothing else: every place that reads the switch hides the setting, `allow
            // overlay` and the window, and R8 drops the window's code.
            buildConfigField("boolean", "SHADER_OVER_APPS", "true")
            // The screen lock (LockService, an accessibility service that only locks the screen) is in the Play build
            // too, with Play's accessibility declaration and the disclosure `allow lock` shows first. The switch stays
            // so it can be taken out again if Google refuses it: set this to "false" and add to
            // src/play/AndroidManifest.xml <service android:name=".gesture.LockService" tools:node="remove" /> inside
            // <application>. Nothing else: every place that reads the switch hides `lock`, the double-tap choice, the
            // quick action, the setup row and `allow lock`, and R8 drops the service's code.
            buildConfigField("boolean", "LOCK_SERVICE", "true")
        }
    }

    // The same startup profile as release.
    sourceSets.getByName("play").baselineProfiles.directories.add("src/release/generated/baselineProfiles")
    sourceSets.getByName("fast") {
        baselineProfiles.directories.add("src/release/generated/baselineProfiles")
        res.directories.add("src/debug/res")
    }
    // The stored cards of the unit tests, drawn on a device too (OddCardsTest).
    sourceSets.getByName("androidTest").assets.directories.add("src/test/resources/widgets")
    // The plugins and shaders of kolahal-scripts, copied by tools/copy-shared.mjs: scripts/<name>.lua or .js and
    // shaders/<name>.agsl. The tests check each against this version. For the tests only, never in the app.
    sourceSets.getByName("test").resources.directories.add("src/shared")
    sourceSets.getByName("androidTest").assets.directories.add("src/shared")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // -PnewApiOnly: `lintRelease` looks for one thing, a call that minSdk's Android doesn't have with no check of the
    // version around it. The Build workflow runs it so on every push. Without it, lint by hand looks at everything.
    if (providers.gradleProperty("newApiOnly").isPresent) lint { checkOnly += "NewApi" }

    // Files that the libraries bring and nothing in the app reads.
    packaging {
        resources {
            excludes += setOf(
                // What kotlin-reflect reads: the app doesn't have it.
                "kotlin/**.kotlin_builtins",
                // The coroutines debugger's.
                "DebugProbesKt.bin",
                // The same Apache License five times more: the copy of androidx.collection stays.
                "META-INF/androidx/annotation/annotation/LICENSE.txt",
                "META-INF/androidx/collection/collection-ktx/LICENSE.txt",
                "META-INF/androidx/lifecycle/lifecycle-common/LICENSE.txt",
                "META-INF/androidx/lifecycle/lifecycle-common-java8/LICENSE.txt",
                "META-INF/androidx/room/room-common/LICENSE.txt",
            )
        }
    }

    // Device tests run without window animations (am instrument --no-window-animation): each UI test
    // starts an activity, and its transition no longer slows the test down. tools/device-tests.sh
    // does the same.
    testOptions {
        animationsDisabled = true
    }
}

kotlin {
    compilerOptions {
        // "Unused return value": a runCatching whose failure doesn't matter, hundreds of times. The few warnings
        // that mean something would be lost among them.
        freeCompilerArgs.add("-Xwarning-level=RETURN_VALUE_NOT_USED:disabled")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.work.multiprocess)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    // Scripting engines: native Lua 5.4 (LuaJava) and QuickJS (quickjs-kt)
    implementation(libs.luajava)
    implementation(libs.luajava.lua54)
    runtimeOnly(variantOf(libs.luajava.android) { classifier("lua54"); artifactType("aar") })
    implementation(libs.quickjs)

    // The Assistant draws rich answers with A2UI: full build only (BuildConfig.ASSISTANT); R8 drops it from Play.
    implementation(libs.androidx.a2ui.compose.ui)
    implementation(libs.androidx.material3.a2ui)

    testImplementation(libs.junit)
    // The real org.json for JVM tests: android.jar has only stubs of it.
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    // Android's own screens in device tests: the file picker.
    androidTestImplementation(libs.androidx.uiautomator)
    // Compose UI tests of the home screen (the test activity comes with ui-test-manifest, debug only).
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
