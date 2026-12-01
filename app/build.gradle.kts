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

/* L1 identity: neutral by default (nothing was ever released under the development
 * name), overridable per build with -PappId=. */
val appId = (findProperty("appId") as String?)?.takeIf(String::isNotBlank) ?: "com.sys.service"

android {
    namespace = "com.yhpl.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = appId
        minSdk = 31
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        /* The androidTest manifest is merged with the *test* applicationId
         * (`<applicationId>.test`), so `${applicationId}` cannot name the process the
         * instrumentation itself runs in. This placeholder can, and stays correct
         * under -PappId= overrides. */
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
    /* Resource locale filtering is an application concern; the library ships every
     * locale it has and the host APK decides which ones reach the device. */
    androidResources {
        localeFilters += listOf("en", "zh", "pt", "es", "ar")
    }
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
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.foundation:foundation:1.12.1")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")

    /* 业务面（drta 业务 UI / 网络 / 数据层，含合并后的 Application 与 ShellInit 桥）。
     * 列在 :ghostlock 之前：两个库都声明了 app_name / ic_launcher，资源优先级由依赖顺序
     * 决定，这里让业务身份（BLACK）胜出，GhostLock 只贡献功能入口。 */
    implementation(project(":drta"))
    implementation(project(":ghostlock"))
    implementation(project(":shell"))

    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    /* The runner class named by testInstrumentationRunner does not come in through
     * androidx.test.ext:junit, so instrumented runs fail without it. */
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.activity:activity-compose:1.13.0")
    androidTestImplementation("androidx.compose.foundation:foundation:1.12.1")
}