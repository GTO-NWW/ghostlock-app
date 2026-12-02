import java.util.Properties

/* Plugin versions live in gradle/libs.versions.toml (shared with the included
 * build), so AGP/Kotlin are never restated per build script. */
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
}

/* Android build surface: one declaration for every module (:app, :drta, :ghostlock,
 * :shell, :profile-core) instead of five copies of compileSdk/minSdk/Java level.
 * The numbers come from the version catalog; modules read them from here. */
extra["ghostlockCompileSdk"] = libs.versions.android.compileSdk.get().toInt()
extra["ghostlockCompileSdkMinor"] = libs.versions.android.compileSdkMinor.get().toInt()
extra["ghostlockMinSdk"] = libs.versions.android.minSdk.get().toInt()
extra["ghostlockJavaVersion"] = JavaVersion.valueOf("VERSION_" + libs.versions.javaLevel.get())

private fun localProperties(): Properties = Properties().also { properties ->
    val propertiesFile = rootProject.file("local.properties")
    if (propertiesFile.isFile) {
        propertiesFile.inputStream().use(properties::load)
    }
}

private fun ondkHome(): String? =
    System.getenv("ONDK_HOME")?.takeIf(String::isNotBlank)
        ?: localProperties().getProperty("ondk.dir")?.takeIf(String::isNotBlank)

private fun useOndk(): Boolean = !ondkHome().isNullOrBlank()

private fun resolveNdkDir(): String {
    val ondk = ondkHome()
    if (ondk != null) return ondk

    val properties = localProperties()
    val ndkEnvironment = System.getenv("ANDROID_NDK_HOME")
        ?: System.getenv("ANDROID_NDK_ROOT")
    if (!ndkEnvironment.isNullOrBlank()) return ndkEnvironment

    properties.getProperty("ndk.dir")?.takeIf(String::isNotBlank)?.let { return it }

    val sdkDir = properties.getProperty("sdk.dir") ?: System.getenv("ANDROID_HOME")
    if (!sdkDir.isNullOrBlank()) {
        val ndkRoot = File(sdkDir, "ndk")
        val versions = ndkRoot.listFiles()
            ?.filter(File::isDirectory)
            ?.map(File::getName)
            ?.sorted()
            .orEmpty()
        if (versions.isNotEmpty()) return File(ndkRoot, versions.last()).absolutePath
    }

    throw GradleException("NDK not found; set ANDROID_NDK_HOME or ndk.dir in local.properties")
}

/* `-PnativeLibName=` overrides the packaged ELF name per build; the default is the
 * neutral name (this app was never released under the development name). */
private fun neutralNativeLibName(): String =
    (findProperty("nativeLibName") as String?)?.takeIf(String::isNotBlank) ?: "libsys.so"

/* Single source of truth for the version: :ghostlock is an Android library, so it has
 * no versionCode/versionName of its own and generates BuildConfig fields from these
 * values instead, while :app uses them for the manifest-visible version. */
val sharedVersionName = "8.8.1"
val sharedVersionCode = 26120201
//val sharedVersionCode = runCatching {
//    providers.exec {
//        commandLine("git", "rev-list", "--count", "HEAD")
//    }.standardOutput.asText.get().trim().toInt()
//}.getOrElse {
//    logger.warn("git rev-list failed (${it.message}); versionCode falls back to 1")
//    1
//}
extra["ghostlockVersionName"] = sharedVersionName
extra["ghostlockVersionCode"] = sharedVersionCode

private data class NdkTools(val clang: String, val ar: String)

private fun resolveCargoExecutable(): String {
    val cargoOnPath = System.getenv("PATH")
        .orEmpty()
        .split(File.pathSeparator)
        .asSequence()
        .map { File(it, "cargo") }
        .firstOrNull { it.isFile && it.canExecute() }
    if (cargoOnPath != null) return cargoOnPath.absolutePath

    val cargoInRustupHome = File(System.getProperty("user.home"), ".cargo/bin/cargo")
    return if (cargoInRustupHome.isFile && cargoInRustupHome.canExecute()) {
        cargoInRustupHome.absolutePath
    } else {
        "cargo"
    }
}

private fun extractNdkTools(): NdkTools {
    val ndk = resolveNdkDir()
    val osName = System.getProperty("os.name").lowercase()
    val isWindows = osName.contains("windows")
    val prebuilt = when {
        isWindows -> "windows-x86_64"
        osName.contains("mac") -> "darwin-x86_64"
        else -> "linux-x86_64"
    }
    val binDir = File(ndk, "toolchains/llvm/prebuilt/$prebuilt/bin")
    return NdkTools(
        clang = File(
            binDir,
            if (isWindows) "aarch64-linux-android34-clang.cmd" else "aarch64-linux-android34-clang",
        ).absolutePath,
        ar = File(binDir, if (isWindows) "llvm-ar.exe" else "llvm-ar").absolutePath,
    )
}

// Every module's output lives under the root build/ directory (native,
// host-test, extract, kernel-profiles, app). Delete the whole tree here so a
// single root `clean` resets all of them.
tasks.register<Delete>("clean") {
    description = "Delete the root build/ directory (all module outputs)."
    delete(layout.buildDirectory)
}

tasks.register<Exec>("buildGhostlockNative") {
    description = "buildGhostlockNative"
    workingDir(file("src"))
    commandLine("make", "ghostlock")
    val ndk = resolveNdkDir()
    environment("ANDROID_NDK_HOME", ndk)
    environment("NDK_ROOT", ndk)
    inputs.files(
        fileTree("src") { include("**/*.c", "**/*.h", "**/*.cpp", "**/*.hpp") },
        file("src/Makefile"),
    )
    outputs.file(file("build/native/ghostlock"))
}



/* JNI payloads are produced under build/jniLibs, one directory per producer, so no
 * generated file lives in the source tree and a renamed library cannot leave a stale
 * copy behind (Sync drops anything the source does not own). app/build.gradle.kts
 * registers these directories as jniLibs source dirs. */
tasks.register<Sync>("prepareGhostlockJniLibs") {
    description = "prepareGhostlockJniLibs"
    dependsOn("buildGhostlockNative")
    /* Resolved here so the rename lambda captures a String instead of the build
     * script object, which the configuration cache cannot serialize. */
    val packagedLibName = neutralNativeLibName()
    inputs.property("packagedLibName", packagedLibName)
    from("build/native/ghostlock")
    into(layout.buildDirectory.dir("jniLibs/exploit/arm64-v8a"))
    rename { packagedLibName }
    /* Strip only the packaged copy: static libc++ carries its DWARF into the
     * binary, while the top-level ghostlock keeps its symbols for the
     * disassembly comparisons. Paths are captured as plain strings so the
     * configuration cache can serialize this task. */
    val stripPath = File(extractNdkTools().clang)
        .resolveSibling("llvm-strip").absolutePath
    val packagedPath = layout.buildDirectory
        .file("jniLibs/exploit/arm64-v8a/$packagedLibName").get().asFile.absolutePath
    doLast {
        val code = ProcessBuilder(stripPath, "--strip-all", packagedPath)
            .inheritIO()
            .start()
            .waitFor()
        check(code == 0) { "llvm-strip failed with $code" }
    }
}

/* Our own kernelsu.ko builds (CONFIG_KSU_DEBUG, one per KMI, see
 * third_party/kernelsu/ko/README.md). Packaged as assets under ksu_ko/ so the app
 * can hand the matching KMI to `ksud insmod`; the root script then writes
 * /sys/module/kernelsu/parameters/ksu_debug_manager_appid with the app's uid. */
tasks.register<Sync>("prepareKsuKernelModules") {
    description = "prepareKsuKernelModules"
    from("third_party/kernelsu/ko") { include("*.ko") }
    into(layout.buildDirectory.dir("assets/ksu_ko_root/ksu_ko"))
}

/* Vendored KernelSU userspace (third_party/kernelsu/<version>). `libksud.so` is the
 * executable that late-loads the module, `libkernelsu.so` is the JNI bridge used by
 * the management surface; both must reach the APK's nativeLibraryDir unchanged. */
tasks.register<Sync>("prepareKernelsuLibs") {
    description = "prepareKernelsuLibs"
    from("third_party/kernelsu/v3.3.1/arm64-v8a") { include("*.so") }
    into(layout.buildDirectory.dir("jniLibs/kernelsu/arm64-v8a"))
}

tasks.register<Exec>("buildGhostlockExtract") {
    description = "buildGhostlockExtract"
    val tools = extractNdkTools()
    val isOndk = useOndk()
    val command = mutableListOf(resolveCargoExecutable())
    if (isOndk) command += "+ondk"
    command += listOf("build", "--release", "--target", "aarch64-linux-android")
    if (isOndk) {
        command += listOf("-Z", "build-std=std,panic_abort")
        command += listOf("-Z", "build-std-features=optimize_for_size")
    }
    workingDir(rootProject.file("tools/extract_rs"))
    commandLine(command)
    environment("CC_aarch64_linux_android", tools.clang)
    environment("AR_aarch64_linux_android", tools.ar)
    environment("CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER", tools.clang)
    environment("RUSTFLAGS", "-C force-unwind-tables=no -C link-arg=-Wl,--icf=all")
    if (isOndk) environment("RUSTC_BOOTSTRAP", "1")
    inputs.files(
        fileTree("tools/extract_rs/src") { include("**/*.rs") },
        file("tools/extract_rs/Cargo.toml"),
        file("tools/extract_rs/Cargo.lock"),
    )
    inputs.property("useOndk", isOndk)
    outputs.file(file("build/extract/aarch64-linux-android/release/ghostlock-extract"))
}

tasks.register<Sync>("prepareGhostlockExtractJniLibs") {
    description = "prepareGhostlockExtractJniLibs"
    dependsOn("buildGhostlockExtract")
    from("build/extract/aarch64-linux-android/release/ghostlock-extract")
    into(layout.buildDirectory.dir("jniLibs/extract/arm64-v8a"))
    rename { "libextract.so" }
}
