/* Drta 业务库（原为独立 application 模块，现在只出 AAR，由宿主 :app 打进同一个 APK）。
 * 业务 UI / 网络 / 数据层在这里，共享壳层（ShellApp、Shiply、GhostInput、日志）在 :shell；
 * 宿主身份（applicationId、签名、versionCode/Name、splits）全部归 :app。 */
plugins {
    alias(libs.plugins.android.library)
}

/* 库的 BuildConfig 没有 VERSION_NAME / VERSION_CODE，而业务代码要用（版本号展示、上报）。
 * 值与 :app 的 versionName/versionCode 同源，避免库和宿主各报一个版本。 */
val hostVersionName = rootProject.extra["ghostlockVersionName"] as String
val hostVersionCode = rootProject.extra["ghostlockVersionCode"] as Int

android {
    namespace = "com.mmbox.xbrowser"
    /* compileSdk / minSdk / Java 版本由根 build（version catalog）统一给出；
     * 与 :app / :ghostlock / :shell 同一份声明。 */
    compileSdk {
        version = release(rootProject.extra["ghostlockCompileSdk"] as Int) {
            minorApiLevel = rootProject.extra["ghostlockCompileSdkMinor"] as Int
        }
    }

    defaultConfig {
        /* :shell 的 minSdk 是 31（NotificationChannel / java.nio.file 等 API 26+ 直接使用、
         * bubbles 走 29/30 面），宿主不得低于它，否则 manifest merger 直接失败。 */
        minSdk = rootProject.extra["ghostlockMinSdk"] as Int

        //TEST
//        buildConfigField("String", "API", "\"https://testwin.drta.ai\"")
//        buildConfigField("String", "API_WS", "\"https://testwin.drta.ai\"")

        buildConfigField("String", "API", "\"https://dev.nitonnt.com\"")
        buildConfigField("String", "API_WS", "\"https://dev.nitonnt.com\"")
        //PRODUCT
//        buildConfigField("String", "API", "\"http://47.239.80.141:8088\"")
//        buildConfigField("String", "API_WS", "\"http://47.239.80.141:8088\"")

        buildConfigField("String", "VERSION_NAME", "\"$hostVersionName\"")
        buildConfigField("int", "VERSION_CODE", "$hostVersionCode")
    }
    compileOptions {
        sourceCompatibility = rootProject.extra["ghostlockJavaVersion"] as JavaVersion
        targetCompatibility = rootProject.extra["ghostlockJavaVersion"] as JavaVersion
    }
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    /* 共享壳层：ShellApp / Shiply / GhostInput / 日志 / 悬浮球。 */
    implementation(project(":shell"))

    /* 依赖版本一律来自 gradle/libs.versions.toml（不再写版本字面量）。 */
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)

    /* 业务代码直接 import 了 recyclerview / cardview / viewpager2，但此前只靠 material
     * 的传递依赖拿到；显式声明，避免上游 material 换代时编译断掉。 */
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.cardview)
    implementation(libs.androidx.viewpager2)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)
    /* 下拉刷新 */
    implementation(libs.androidx.swiperefreshlayout)

    /* Lifecycle */
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)

    /* Coroutines：与 :shell / :manager 同一版本条目。 */
    implementation(libs.kotlinx.coroutines.android)

    /* 网络 + 序列化 */
    implementation(libs.okhttp)
    /* logging-interceptor 与 okhttp 共用一个版本 ref，运行期不会出现版本不一致告警。 */
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.fastjson)
    implementation(libs.coil)

    /* DataStore */
    implementation(libs.androidx.datastore.preferences)

    /* 定位 / 扫码 */
    implementation(libs.baidu.location)
    implementation(libs.zxing.android.embedded)

    /* 统计：Bugly 用固定版本而不是 latest.release，保证离线/CI 下有确定解
     * （latest.release 必须联网查版本元数据，缓存过期后构建不再可复现）。 */
    implementation(libs.bugly.crashreport)
    implementation(libs.mixpanel)

    /* 纯 JVM 单测（DeviceEnvChecker 的宿主注入点；不碰 Android API，不引 Robolectric）。 */
    testImplementation(libs.junit)
}
