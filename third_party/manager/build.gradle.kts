/* Plugin and dependency versions come from the host version catalog
 * (see settings.gradle.kts: dependencyResolutionManagement.versionCatalogs). */
plugins {
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

/* Same Android build surface as the host modules, sourced from the shared catalog. */
extra["managerCompileSdk"] = libs.versions.android.compileSdk.get().toInt()
extra["managerCompileSdkMinor"] = libs.versions.android.compileSdkMinor.get().toInt()
extra["managerMinSdk"] = libs.versions.android.minSdk.get().toInt()
extra["managerJavaVersion"] = JavaVersion.valueOf("VERSION_" + libs.versions.javaLevel.get())
