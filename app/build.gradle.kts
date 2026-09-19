plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.google.services)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "com.jpishimwe.syncplayer"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.jpishimwe.syncplayer"
        minSdk = 34
        targetSdk = 36
        versionCode = 3
        versionName = "1.1.0-1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val ks = System.getenv("RELEASE_KEYSTORE_PATH")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            val hasReleaseKey = System.getenv("RELEASE_KEYSTORE_PATH") != null
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    lint {
        abortOnError = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    @Suppress("UnstableApiUsage")
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            it.useJUnitPlatform()
        }
    }

    configurations.all {
        resolutionStrategy {
            force("androidx.test.espresso:espresso-core:3.7.0")
        }
    }
}

baselineProfile {
    // Profile is generated on demand via `:app:generateReleaseBaselineProfile` (needs a device);
    // a plain assembleRelease must never trigger a device run.
    automaticGenerationDuringBuild = false

    // Startup-profile-guided DEX layout makes R8 (AGP 9.0.1) miscompile a Media3
    // MediaCodecRenderer method — VerifyError `copy-cat2` on a long, crashing
    // PlaybackService.onCreate. The profile is still installed at runtime for AOT (the real win);
    // only the class-ordering micro-optimization is given up.
    dexLayoutOptimization = false
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.reorderable)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.room.external.antlr)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.ui.text.google.fonts)
    ksp(libs.androidx.room.compiler)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Coil
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // Firebase (versions managed by BOM)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)

    // Google Sign-In via Credential Manager
    implementation(libs.credentials)
    implementation(libs.credentials.play.services)
    implementation(libs.googleid)

    // Firebase Task → coroutine bridge
    implementation(libs.kotlinx.coroutines.play)

    // Palette
    implementation(libs.palette)

    // Glance (App Widgets)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    // DataStore
    implementation(libs.androidx.datastore.preferences)

    // WorkManager — a version bump: work-runtime 2.7.1 is already on the classpath
    // transitively via Glance (androidx.glance:glance-appwidget:1.1.1). This explicit
    // dependency overrides that transitive version and adds Hilt worker injection.
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Baseline profile — installs the shipped profile at runtime, and the generator module
    implementation(libs.androidx.profileinstaller)
    "baselineProfile"(project(":baselineprofile"))

    // Unit tests
    testImplementation(libs.junit)
    testImplementation(libs.junit5.api)
    testRuntimeOnly(libs.junit5.engine)
    testRuntimeOnly(libs.junit5.launcher)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    // Instrumented tests
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

/**
 * Regenerates the cross-port fingerprint conformance fixture at
 * `shared/fingerprint-vectors.json`. Deletes the existing fixture so that
 * [SongFingerprintFixtureTest] rewrites it from the current [SongFingerprint] implementation.
 * JS (YTM) and C# (MusicBee) ports consume this file and assert against it.
 */
tasks.register("exportFingerprintVectors") {
    group = "verification"
    description =
        "Regenerates shared/fingerprint-vectors.json from the Kotlin SongFingerprint implementation."
    doFirst {
        rootProject.file("shared/fingerprint-vectors.json").delete()
    }
    finalizedBy("testDebugUnitTest")
}

gradle.taskGraph.whenReady {
    if (hasTask(":app:exportFingerprintVectors")) {
        tasks.named("testDebugUnitTest").configure {
            outputs.upToDateWhen { false }
        }
    }
}

tasks.register("checkFirestoreKeepRules") {
    group = "verification"
    description = "Verifies Firestore models and accessors are unrenamed in release R8 mapping."
    dependsOn("assembleRelease")

    val mappingFile = layout.buildDirectory.file("outputs/mapping/release/mapping.txt")
    inputs.file(mappingFile)

    doLast {
        val file = mappingFile.get().asFile
        if (!file.exists()) throw GradleException("Mapping file not found: ${file.absolutePath}")

        val models =
            mapOf(
                "FirestoreSongMetadata" to
                    listOf(
                        "playCount",
                        "rating",
                        "lastPlayed",
                        "lastModified",
                    ),
                "FirestorePlaylistSong" to listOf("fingerprint", "position"),
                "FirestorePlaylist" to
                    listOf(
                        "name",
                        "createdAt",
                        "lastModified",
                        "deletedAt",
                        "songs",
                    ),
                "FirestoreHistoryEvent" to listOf("fingerprint", "playedAt"),
            )

        val sections = mutableMapOf<String, Pair<String, MutableList<String>>>()
        var current: Pair<String, MutableList<String>>? = null

        file.forEachLine { line ->
            val isHeader =
                !line.startsWith(" ") &&
                    !line.startsWith("\t") &&
                    line.contains(" -> ") &&
                    line.endsWith(":")
            if (isHeader) {
                val (orig, target) = line.removeSuffix(":").split(" -> ")
                val list = mutableListOf<String>()
                sections[orig.trim()] = Pair(target.trim(), list)
                current = Pair(target.trim(), list)
            } else {
                current?.second?.add(line.trim())
            }
        }

        val errors = mutableListOf<String>()
        val p = "com.jpishimwe.syncplayer.data.sync."
        for ((shortName, fields) in models) {
            val className = p + shortName
            val section = sections[className]
            if (section == null) {
                errors.add("Missing from mapping: $className")
                continue
            }
            if (section.first != className) {
                errors.add("Renamed class: $className -> ${section.first}")
                continue
            }
            val members = section.second
            for (f in fields) {
                val fLine =
                    members.find {
                        !it.contains("(") && it.substringBefore(" -> ").split(" ").last() == f
                    }
                if (fLine != null) {
                    val right = fLine.substringAfter(" -> ").trim()
                    if (right != f) errors.add("Renamed field in $className: $f -> $right")
                }
                val getter = "get" + f.replaceFirstChar { it.uppercase() }
                val gLine =
                    members.find {
                        it.contains("(") && it.substringBefore("(").split(" ").last() == getter
                    }
                if (gLine == null) {
                    errors.add("Missing getter in $className: $getter()")
                } else if (gLine.substringAfter(" -> ").trim() != getter) {
                    val right = gLine.substringAfter(" -> ").trim()
                    errors.add("Renamed getter in $className: $getter() -> $right")
                }
            }
        }
        if (errors.isNotEmpty()) {
            val message = errors.joinToString("\n") { "  - $it" }
            throw GradleException("Firestore keep rules verification failed:\n$message")
        }
    }
}

/**
 * Verifies that every Glance `ActionCallback` still carries its no-arg constructor after R8.
 *
 * Glance instantiates a callback reflectively through `Class.getDeclaredConstructor()`, so a keep
 * rule naming only the class lets R8 keep the name and strip the constructor. Every widget
 * transport then dies at tap time with `NoSuchMethodException: ...SkipNextCallback.<init> []`
 * while the widget still renders, updates and re-samples its ground normally. That is how
 * v1.1.0-1 shipped with three dead buttons past four gates and five COMPARE passes -- only a
 * minified build can show it. See W13, and [checkFirestoreKeepRules] above for the same class of
 * bug in #127: R8's own output is the only evidence about what R8 did.
 */
tasks.register("checkWidgetCallbackKeepRules") {
    group = "verification"
    description = "Verifies Glance ActionCallback subclasses keep their reflective constructor."
    dependsOn("assembleRelease")

    val mappingFile = layout.buildDirectory.file("outputs/mapping/release/mapping.txt")
    val sourceDir = layout.projectDirectory.dir("src/main/java")
    inputs.file(mappingFile)
    inputs.dir(sourceDir)

    doLast {
        val file = mappingFile.get().asFile
        if (!file.exists()) throw GradleException("Mapping file not found: ${file.absolutePath}")

        // Discovered from source rather than hardcoded, so a fourth callback is gated the day it
        // is written. The scan reads the text between a class name and its opening brace, which
        // covers a declaration ktlint has wrapped.
        val declaration = Regex("""\bclass\s+(\w+)\b([^{]{0,200}?)\{""")
        val packageName = Regex("""^package\s+([\w.]+)""", RegexOption.MULTILINE)
        val callbacks = mutableSetOf<String>()
        sourceDir.asFile.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { src ->
            val text = src.readText()
            if (!text.contains("ActionCallback")) return@forEach
            val pkg = packageName.find(text)?.groupValues?.get(1) ?: return@forEach
            declaration.findAll(text).forEach { match ->
                if (match.groupValues[2].contains("ActionCallback")) {
                    callbacks.add("$pkg.${match.groupValues[1]}")
                }
            }
        }
        // An empty result means the scan rotted, not that the app is clean. A gate that silently
        // measures zero classes is the same shape of bug this task exists to catch.
        if (callbacks.isEmpty()) {
            throw GradleException(
                "Found no ActionCallback subclasses under ${sourceDir.asFile}. They moved, or " +
                    "this scan needs updating; either way the gate is verifying nothing.",
            )
        }

        // One pass over the mapping: remember which callback's section we are inside, and note
        // whether a no-arg constructor survived within it. Constructors are never renamed, so
        // presence is the whole question.
        val renamedTo = mutableMapOf<String, String>()
        val keptConstructor = mutableMapOf<String, Boolean>()
        var current: String? = null
        file.forEachLine { line ->
            val isHeader =
                !line.startsWith(" ") &&
                    !line.startsWith("\t") &&
                    line.contains(" -> ") &&
                    line.endsWith(":")
            if (isHeader) {
                val body = line.removeSuffix(":")
                val orig = body.substringBefore(" -> ").trim()
                current = if (orig in callbacks) orig else null
                if (current != null) {
                    renamedTo[orig] = body.substringAfter(" -> ").trim()
                    keptConstructor[orig] = false
                }
            } else {
                val inside = current
                if (inside != null && line.contains("<init>()")) keptConstructor[inside] = true
            }
        }

        val errors = mutableListOf<String>()
        for (className in callbacks.sorted()) {
            val target = renamedTo[className]
            when {
                target == null -> errors.add("Missing from mapping: $className")
                // Glance addresses the callback by name, so a rename breaks a tap as surely as a
                // stripped constructor does.
                target != className -> errors.add("Renamed class: $className -> $target")
                keptConstructor[className] != true ->
                    errors.add(
                        "Stripped no-arg constructor: $className.<init>() is absent, so Glance " +
                            "cannot instantiate it and its widget button will do nothing",
                    )
            }
        }
        if (errors.isNotEmpty()) {
            val message = errors.joinToString("\n") { "  - $it" }
            throw GradleException(
                "Glance ActionCallback keep rules verification failed " +
                    "(checked ${callbacks.size}):\n$message",
            )
        }
    }
}
