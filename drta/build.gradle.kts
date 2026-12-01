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
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        /* :shell 的 minSdk 是 31（NotificationChannel / java.nio.file 等 API 26+ 直接使用、
         * bubbles 走 29/30 面），宿主不得低于它，否则 manifest merger 直接失败。 */
        minSdk = 31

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
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    /* com.mmbox.xbrowser.App 是合并后的 Application，必须继承 GhostlockApplication：
     * GhostLock 的 MainActivity 会 `application as GhostlockApplication`。 */
    implementation(project(":ghostlock"))
    /* 共享壳层：ShellApp / Shiply / GhostInput / 日志 / 悬浮球。 */
    implementation(project(":shell"))

    /* AndroidX 基础：版本统一走 version catalog（原先 1.6.1 字面量与 catalog 里的 1.7.1
     * 重复，解析后只取高版本，留着只会误导）。 */
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)

    /* 业务代码直接 import 了 recyclerview / cardview / viewpager2，但此前只靠 material
     * 的传递依赖拿到；显式声明，避免上游 material 换代时编译断掉。 */
    implementation("androidx.recyclerview:recyclerview:1.2.1")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.viewpager2:viewpager2:1.0.0")
    implementation("androidx.fragment:fragment-ktx:1.6.2")
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)
    /* 下拉刷新 */
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")

    /* Lifecycle */
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-livedata-ktx:2.7.0")

    /* Coroutines：:shell 声明 1.10.2，解析后也是 1.10.2，这里对齐到同一版本，
     * 免得两个模块各拿一份 kotlinx-coroutines 版本约束。 */
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    /* 网络 + 序列化 */
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    /* logging-interceptor 必须与 okhttp 同版本，否则 OkHttp 会在运行期打印版本不一致警告。 */
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.alibaba:fastjson:1.2.76")
    implementation("io.coil-kt:coil:2.7.0")

    /* DataStore */
    implementation("androidx.datastore:datastore-preferences:1.0.0")

    /* 定位 / 扫码 */
    implementation("com.baidu.lbsyun:BaiduMapSDK_Location_All:9.6.4")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    /* 统计：Bugly 用固定版本而不是 latest.release，保证离线/CI 下有确定解
     * （latest.release 必须联网查版本元数据，缓存过期后构建不再可复现）。 */
    implementation("com.tencent.bugly:crashreport:4.1.9.7")
    implementation("com.mixpanel.android:mixpanel-android:7.5.2")
}
