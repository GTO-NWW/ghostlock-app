plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.ghostlock.manager"
    /* compileSdk / minSdk / Java level come from this build's root script, which reads
     * the shared host version catalog (gradle/libs.versions.toml). */
    compileSdk {
        version = release(rootProject.extra["managerCompileSdk"] as Int) {
            minorApiLevel = rootProject.extra["managerCompileSdkMinor"] as Int
        }
    }
    defaultConfig {
        minSdk = rootProject.extra["managerMinSdk"] as Int
        consumerProguardFiles("consumer-rules.pro")
    }
    buildFeatures {
        compose = true
    }
    compileOptions {
        sourceCompatibility = rootProject.extra["managerJavaVersion"] as JavaVersion
        targetCompatibility = rootProject.extra["managerJavaVersion"] as JavaVersion
    }
}

kotlin { jvmToolchain(libs.versions.javaLevel.get().toInt()) }

dependencies {
    /* Compose versions come from the BOM, everything else from the shared catalog. */
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    /* Real org.json for the JVM tests: the android.jar stub throws on every call. */
    testImplementation(libs.json)
}
