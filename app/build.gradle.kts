import java.util.Properties

/* The host APK. All GhostLock code, resources, assets and native payloads live in
 * :ghostlock (com.android.library); this module owns only what an application must
 * own: identity (applicationId), signing, ABI splits and R8 packaging. */
plugins {
    alias(libs.plugins.android.application)
    /* Needed by the androidTest harness activity (@Composable), same as :ghostlock. */
    id("org.jetbrains.kotlin.plugin.compose")
}

// Keep this module's output under the repository-root build/ directory, so one
// root `clean` resets the whole tree (declared before android {} so AGP's default
// proguard files land in the same tree).
layout.buildDirectory.set(rootProject.layout.buildDirectory.dir("app"))

val appVersionName = rootProject.extra["ghostlockVersionName"] as String
val appVersionCode = rootProject.extra["ghostlockVersionCode"] as Int

val appName = "GhostLock"

/* L1 identity: the released applicationId is com.kmxs.reader (the business package the
 * merged APK ships as), overridable per build with -PappId=. */
val appId = (findProperty("appId") as String?)?.takeIf(String::isNotBlank) ?: "com.kmxs.reader"

android {
    /* The namespace is NOT the applicationId on purpose. applicationId = com.kmxs.reader is
     * shared with the merged APK's business code, but a namespace must stay unique per
     * module: :shell already declares com.kmxs.reader, and the manifest merger fails with
     * "Namespace 'com.kmxs.reader' is used in multiple modules and/or libraries" (and both
     * modules would emit the same com/kmxs/reader/R.class). Keeping the host's own code in
     * com.yhpl.app keeps the two class paths apart while the APK installs as
     * com.kmxs.reader. */
    namespace = "com.yhpl.app"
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
        applicationId = appId
        minSdk = rootProject.extra["ghostlockMinSdk"] as Int
        targetSdk = rootProject.extra["ghostlockCompileSdk"] as Int
        versionCode = appVersionCode
        versionName = appVersionName
        manifestPlaceholders["targetApplicationId"] = appId
    }

    val properties = Properties()
    runCatching { properties.load(project.rootProject.file("local.properties").inputStream()) }
    val keystorePath = (properties.getProperty("KEYSTORE_PATH") ?: System.getenv("KEYSTORE_PATH"))?.trim()?.takeIf { it.isNotEmpty() }
    val keystorePwd = properties.getProperty("KEYSTORE_PASS") ?: System.getenv("KEYSTORE_PASS")
    val alias = properties.getProperty("KEY_ALIAS") ?: System.getenv("KEY_ALIAS")
    val pwd = properties.getProperty("KEY_PASSWORD") ?: System.getenv("KEY_PASSWORD")
    val keystoreFile = keystorePath?.let(::file)?.takeIf { it.isFile && it.length() > 0L }
    if (keystoreFile != null) {
        signingConfigs {
            create("release") {
                storeFile = keystoreFile
                storePassword = keystorePwd
                keyAlias = alias
                keyPassword = pwd
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }
    buildTypes {
        release {
            optimization {
                enable = true
            }
            vcsInfo.include = false
            // Consumer rules travel with the :ghostlock AAR.
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName(if (keystoreFile != null) "release" else "debug")
        }
        debug {
            signingConfig = signingConfigs.getByName(if (keystoreFile != null) "release" else "debug")
        }
    }
    buildFeatures {
        buildConfig = true
    }
//    /* Resource locale filtering is an application concern; the library ships every
//     * locale it has and the host APK decides which ones reach the device. */
//    androidResources {
//        localeFilters += listOf("en", "zh", "pt", "es", "ar")
//    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    // The native exploit runtime is deliberately shipped only for arm64.
    lint {
        disable += "ChromeOsAbiSupport"
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
            excludes += "lib/*/libandroidx.graphics.path.so"
        }
        dex {
            useLegacyPackaging = true
        }
    }
    splits {
        abi {
            isEnable = true
            isUniversalApk = false
            reset()
            include("arm64-v8a")
        }
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) {
        it.packaging.resources.excludes
            .add("**")
    }
}

base {
    archivesName.set("$appName-v$appVersionName($appVersionCode)")
}

/* The arm64 payloads are generated under the root build/ directory and consumed by
 * :ghostlock's jniLibs source dirs; the Sync tasks that fill those directories are
 * root-project tasks, so the packaging tasks are wired to them explicitly. */
tasks.matching { task ->
    (task.name.startsWith("merge") && task.name.endsWith("JniLibFolders")) ||
        (task.name.startsWith("merge") && task.name.endsWith("NativeLibs"))
}.configureEach {
    dependsOn(rootProject.tasks.named("prepareGhostlockJniLibs"))
    dependsOn(rootProject.tasks.named("prepareGhostlockExtractJniLibs"))
    dependsOn(rootProject.tasks.named("prepareKernelsuLibs"))
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(project(":drta"))
    implementation(project(":ghostlock"))
    implementation(project(":shell"))

}