import java.util.Properties

plugins {
    id("com.android.library")
}

/* The JNI helper (src/main/cpp/system_props.c -> libsysprops.so) needs an NDK. It is
 * resolved the same way the root build does: environment first, then the SDK's `ndk/`
 * directory. When neither exists the module still configures and AGP falls back to its
 * own default version. */
private fun sdkNdkHome(): String? {
    val propertiesFile = rootProject.file("local.properties")
    if (!propertiesFile.isFile) return null
    val properties = Properties()
    propertiesFile.inputStream().use(properties::load)
    val sdkDir = properties.getProperty("sdk.dir") ?: return null
    return File(sdkDir, "ndk").listFiles()
        ?.filter(File::isDirectory)
        ?.maxByOrNull(File::getName)
        ?.absolutePath
}

val ndkHome: String? =
    System.getenv("ANDROID_NDK_HOME")?.takeIf(String::isNotBlank)
        ?: System.getenv("ANDROID_NDK_ROOT")?.takeIf(String::isNotBlank)
        ?: sdkNdkHome()

android {
    namespace = "com.kmxs.reader"
    /* compileSdk / minSdk / Java 版本由根 build（version catalog）统一给出。 */
    compileSdk {
        version = release(rootProject.extra["ghostlockCompileSdk"] as Int) {
            minorApiLevel = rootProject.extra["ghostlockCompileSdkMinor"] as Int
        }
    }
    if (ndkHome != null) {
        ndkPath = ndkHome
        /* AGP requires the declared version to match the directory it points at. */
        ndkVersion = File(ndkHome).name
    }

    defaultConfig {
        /* The sources use API 26+ surface unconditionally (NotificationChannel, java.time,
         * java.nio.file, Process.isAlive) and 29/30 surface on their main paths (bubbles,
         * NotificationCompat.BubbleMetadata). 31 is also the host app's minSdk, so the
         * declared floor matches what both sides actually support. */
        minSdk = rootProject.extra["ghostlockMinSdk"] as Int
        /* Every packaged native payload in this repository is arm64-v8a only. */
        ndk {
            abiFilters += "arm64-v8a"
        }
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }
    compileOptions {
        sourceCompatibility = rootProject.extra["ghostlockJavaVersion"] as JavaVersion
        targetCompatibility = rootProject.extra["ghostlockJavaVersion"] as JavaVersion
    }

}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.fastjson)
    /* Shiply.setupAsync / ShellApp use coroutines directly; appcompat only brings them in
     * transitively today, so they are declared here as well. */
    implementation(libs.kotlinx.coroutines.android)

    // ShiplyPro SDK,统一接入时必须依赖
    implementation(libs.shiply.integration)
    // Shiply 配置开关 SDK,使用配置开关时必须依赖
    implementation(libs.shiply.rdelivery)

    implementation(libs.shiply.upgrade)
    implementation(libs.shiply.upgrade.ui) // 弹框ui相关，业务方如果自己自定义弹框，可以不依赖这个库
}