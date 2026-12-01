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
    compileSdk {
        version = release(37)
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
        minSdk = 31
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
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation("com.alibaba:fastjson:1.2.76")
    /* Shiply.setupAsync / ShellApp use coroutines directly; appcompat only brings them in
     * transitively today, so they are declared here as well. */
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // ShiplyPro SDK,统一接入时必须依赖
    implementation("com.tencent.shiply:shiplyintegration:1.0.0")
    // Shiply 配置开关 SDK,使用配置开关时必须依赖
    implementation("com.tencent.shiply:rdelivery:1.3.38-RC01")

    implementation("com.tencent.shiply:upgrade:2.2.0")
    implementation("com.tencent.shiply:upgrade-ui:2.2.0") // 弹框ui相关，业务方如果自己自定义弹框，可以不依赖这个库
}