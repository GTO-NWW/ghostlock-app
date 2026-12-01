@file:Suppress("UnstableApiUsage")

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Keep this module's output under the repository-root build/ directory.
layout.buildDirectory.set(rootProject.layout.buildDirectory.dir("ghostlock"))

val appVersionName = rootProject.extra["ghostlockVersionName"] as String
val appVersionCode = rootProject.extra["ghostlockVersionCode"] as Int

/* L1 identity: the packaged ELF name is neutral by default, overridable per build
 * with -PnativeLibName=. The value reaches Kotlin as BuildConfig.NATIVE_LIB_NAME and
 * the root build renames the payload with the same property, so the exec path has
 * one source. `appId` belongs to the host APK (:app), not to this library. */
val nativeLibName = (findProperty("nativeLibName") as String?)?.takeIf(String::isNotBlank) ?: "libsys.so"

val buildInfoSrc = layout.buildDirectory.dir("generated/source/buildInfo")
val generateBuildInfo = tasks.register("generateBuildInfo") {
    description = "generateBuildInfo"
    val outputDirectory = buildInfoSrc
    outputs.dir(outputDirectory)
    // Always rewrite so the debug UI shows the timestamp of the installed build.
    outputs.upToDateWhen { false }
    doLast {
        val directory = outputDirectory.get().asFile.resolve("com/ghostlock/app")
        directory.mkdirs()
        // CPP-BUILD-02: this task is the only writer of the directory, so any
        // other file is a stale duplicate that must not reach the Kotlin build.
        directory.listFiles()?.forEach { stale -> if (stale.isFile) stale.delete() }
        val timeMillis = System.currentTimeMillis()
        val label = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
            .format(Date(timeMillis))
        directory.resolve("BuildInfo.kt").writeText(
            buildString {
                appendLine("package com.ghostlock.app")
                appendLine()
                appendLine("/** Generated per build; shown only by debug builds. */")
                appendLine("object BuildInfo {")
                appendLine("    const val BUILD_TIME_EPOCH_MILLIS: Long = ${timeMillis}L")
                appendLine("    const val BUILD_TIME_LABEL: String = \"$label\"")
                appendLine("}")
            },
        )
    }
}

android {
    namespace = "com.ghostlock.app"
    /* compileSdk / minSdk / Java level come from the root build (version catalog). */
    compileSdk {
        version = release(rootProject.extra["ghostlockCompileSdk"] as Int) {
            minorApiLevel = rootProject.extra["ghostlockCompileSdkMinor"] as Int
        }
    }
    compileOptions {
        sourceCompatibility = rootProject.extra["ghostlockJavaVersion"] as JavaVersion
        targetCompatibility = rootProject.extra["ghostlockJavaVersion"] as JavaVersion
    }
    defaultConfig {
        /* The host APK must not declare a lower floor; the native payload, the
         * Shizuku service and :shell all assume API 31+ surface. */
        minSdk = rootProject.extra["ghostlockMinSdk"] as Int
        /* An Android library has no versionCode/versionName, but the GhostLock UI and
         * the Shizuku binder report the host version, so it is injected as fields. */
        buildConfigField("String", "VERSION_NAME", "\"$appVersionName\"")
        buildConfigField("int", "VERSION_CODE", "$appVersionCode")
        buildConfigField("String", "NATIVE_LIB_NAME", "\"$nativeLibName\"")
        /* R8 runs in :app, so the Shizuku keeps must travel with the AAR. */
        consumerProguardFiles("consumer-rules.pro")
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    sourceSets {
        named("main") {
            kotlin.directories.add(buildInfoSrc.get().asFile.absolutePath)
            /* Our own kernelsu.ko builds (build/, not source) ship next to the bundled
             * profiles: the library owns every runtime asset the host APK needs. */
            assets.directories.add(
                rootProject.layout.buildDirectory.dir("assets/ksu_ko_root").get().asFile.absolutePath,
            )
            /* Replace the default src/main/jniLibs: every payload is generated under
             * build/jniLibs, one directory per producer, so a renamed native library
             * cannot leave a stale copy in the AAR. */
            jniLibs.directories.clear()
            jniLibs.directories.addAll(
                listOf("exploit", "extract", "kernelsu").map { producer ->
                    rootProject.layout.buildDirectory.dir("jniLibs/$producer").get().asFile.absolutePath
                },
            )
        }
    }
    buildFeatures {
        buildConfig = true
        aidl = true
    }
}

kotlin {
    /* Java/bytecode level: one catalog entry for every module. */
    jvmToolchain(libs.versions.javaLevel.get().toInt())
}

// The exporter-agreement test compares against the freshly exported .bin set.
tasks.withType<Test>().configureEach {
    dependsOn(":profile-core:exportKernelProfiles")
}

tasks.named("preBuild") {
    dependsOn(generateBuildInfo)
}

/* Every consumer of the generated asset root (mergeAssets, lint models, …) hangs
 * off preBuild, so one dependency here covers all of them. The Sync is a plain
 * file copy, so this does not pull the NDK/Rust toolchains into unit tests. */
tasks.named("preBuild") {
    dependsOn(rootProject.tasks.named("prepareKsuKernelModules"))
}

/* The arm64 native payloads are only needed by the tasks that merge/package the
 * AAR (and, through it, the host APK). Keeping them off preBuild means pure JVM
 * unit tests (:ghostlock:testDebugUnitTest) no longer build the native binaries, so
 * a developer machine without the NDK / aarch64 Rust target can still run them. */
tasks.matching { task ->
    (task.name.startsWith("merge") && task.name.endsWith("JniLibFolders")) ||
        (task.name.startsWith("merge") && task.name.endsWith("NativeLibs"))
}.configureEach {
    dependsOn(rootProject.tasks.named("prepareGhostlockJniLibs"))
    dependsOn(rootProject.tasks.named("prepareGhostlockExtractJniLibs"))
    dependsOn(rootProject.tasks.named("prepareKernelsuLibs"))
}

dependencies {
    /* Versions: gradle/libs.versions.toml; Compose via the BOM. */
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.typesafe.config)
    implementation(libs.commons.compress)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.miuix.ui)
    implementation(libs.miuix.nav)
    implementation(libs.miuix.icons)
    implementation(libs.miuix.preference)
    implementation(project(":profile-core"))
    /* Management surface (GPL-3.0) comes from its own build; see third_party/manager. */
    implementation("com.ghostlock:manager")

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
