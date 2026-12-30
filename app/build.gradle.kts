import java.util.Properties

// ── 应用内更新：公开清单验签公钥与 debug-only 受控测试源 ───────────────
// 公钥可入库；私钥只在本机仓库外，由 tools/release_update.ps1 通过环境变量读取。
// Release 中的测试源字段固定为空，代码还要求 BuildConfig.DEBUG，双重排除。
val updatePublicKeyFile = rootProject.file("docs/updates/upcpocket-update-public-key.b64")
val updatePublicKey = if (updatePublicKeyFile.isFile) {
    updatePublicKeyFile.readText(Charsets.UTF_8).trim()
} else {
    ""
}
require(updatePublicKey.isNotBlank()) {
    "缺少更新清单验签公钥：docs/updates/upcpocket-update-public-key.b64"
}
val updatePqPublicKeyFile = rootProject.file("docs/updates/upcpocket-update-pq-public-key.b64")
val updatePqPublicKey = if (updatePqPublicKeyFile.isFile) {
    updatePqPublicKeyFile.readText(Charsets.UTF_8).trim()
} else {
    ""
}
require(updatePqPublicKey.isNotBlank()) {
    "缺少更新清单抗量子验签公钥：docs/updates/upcpocket-update-pq-public-key.b64"
}

fun buildConfigString(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val updateTestBaseUrl = providers.gradleProperty("updateTestBase").orNull.orEmpty().trim()
val updateTestPublicKey = providers.gradleProperty("updateTestPublicKey").orNull.orEmpty().trim()
val updateTestPqPublicKey = providers.gradleProperty("updateTestPqPublicKey").orNull.orEmpty().trim()

// 仅 Debug 变体输出可覆盖版本；显式压缩用于受控 E2E 的 50 MiB 上限。
val e2eVersionCodeRaw = providers.gradleProperty("e2eVersionCode").orNull
val e2eVersionCode = e2eVersionCodeRaw?.toIntOrNull()
val e2eVersionName = providers.gradleProperty("e2eVersionName").orNull.orEmpty().trim()
val e2eShrink = providers.gradleProperty("e2eShrink").orNull == "true"
if (e2eVersionCodeRaw != null || e2eVersionName.isNotEmpty()) {
    require(e2eVersionCode != null && e2eVersionCode in 1..999_999) { "e2eVersionCode 非法" }
    require(e2eVersionName.matches(Regex("^[0-9]+(\\.[0-9]+){1,3}(-[0-9A-Za-z.-]{1,32})?$"))) { "e2eVersionName 非法" }
}
if (e2eShrink) {
    require(updateTestBaseUrl.isNotBlank() && updateTestPublicKey.isNotBlank()) {
        "e2eShrink 仅用于显式配置测试源的 Debug 验收"
    }
}

// ── 签名 ───────────────────────────────────────────────────────────────
// 凭据在仓库根的 keystore.properties（已 gitignore），keystore 文件本身在仓库之外。
// Debug 使用 AGP 默认开发签名，Release 独立使用长期签名。
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}
val releaseStoreFile = keystoreProps.getProperty("storeFile")?.let { file(it) }
val hasReleaseSigning = releaseStoreFile?.exists() == true

// 新版固定使用仓库外长期签名；即使通过聚合任务构建，也禁止 Release 回退开发签名。
gradle.taskGraph.whenReady {
    if (allTasks.any { it.project.path == ":app" && it.name.contains("Release", ignoreCase = true) }) {
        require(hasReleaseSigning && listOf("storePassword", "keyAlias", "keyPassword").all {
            !keystoreProps.getProperty(it).isNullOrBlank()
        }) {
            "新版 Release 需要有效的仓库外长期 keystore 和本机 keystore.properties；禁止回退 debug 签名"
        }
    }
}

// 新包名与长期签名需单独注册微信 AppID；不复用旧包的 wechatAppId。未配置时只显示
// 复制/分享兜底，不发送 SDK 请求，也不伪造“直达成功”。可写在 gitignore 的
// keystore.properties 或本机 ~/.gradle/gradle.properties（wechatNextAppId=wx...）。
val wechatAppId = (keystoreProps.getProperty("wechatNextAppId")
    ?: providers.gradleProperty("wechatNextAppId").orNull)
    ?.trim()
    ?.takeIf { it.matches(Regex("wx[0-9a-f]{16}")) }
    .orEmpty()

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    // Kotlin/资源命名空间保持不变；新版 applicationId 独立，可与旧版并存。
    // 两包各自保存账号、数据库、组件及更新状态，不读取或迁移旧包数据。
    namespace = "com.upcpocket.app"

    defaultConfig {
        applicationId = "com.upcpocket.next"
        // 独立应用标识的版本号从 1 开始（与上游的 97 无关，两者互不覆盖）。
        // 轻量版在 0.1.10（code 11）之上递增，保证覆盖安装不会触发降级。
        // 第二步在 0.2.0（code 12）之上继续递增；第三步 0.2.2 / code 14；
        // 第四步 0.2.4 / code 16；第五步 0.2.5 / code 17；本轮大字号/时间修复 0.2.6 / code 18。
        // 2.0.7 本地候选：校园卡入口连接恢复；基于已发布 2.0.6（27）。
        // 仅本机受控安装验收可显式传 e2eVersionCode/e2eVersionName，且构建脚本拒绝 Release。
        // 2.1.2-preview.10 已使用 versionCode 55，2.2.0 使用 56；2.2.1-preview.10 已使用
        // versionCode 66，2.2.1 正式版为 67。
        // 2.2.2 公开预览 preview.5 为 72，私有预览 preview.12 为 79；
        // 2.2.3 私有预览 preview.1 为 81，preview.2 为 82，preview.3 为 83，preview.4 为 84，
        // preview.5 为 85，preview.6 为 86，preview.7 为 87，preview.8 为 88。
        // 2.2.3 正式版为 89；2.2.4 私有预览 preview.1 为 90，preview.2 为 91，preview.3 为 92，
        // preview.4 为 93，preview.5 为 94，preview.6 为 95，preview.7 为 96，preview.8 为 97，
        // preview.9 为 98，preview.10 为 99，preview.11 为 100，preview.12 为 101，preview.13 为 102，preview.14 为 103。
        versionCode = 89
        versionName = "2.2.3"
        buildConfigField("String", "UPDATE_PUBLIC_KEY", buildConfigString(updatePublicKey))
        buildConfigField("String", "UPDATE_PQ_PUBLIC_KEY", buildConfigString(updatePqPublicKey))
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    productFlavors {
        getByName("privateFull") {
            versionCode = 103
            versionName = "2.2.4-preview.14"
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("upcpocket") {
                storeFile = releaseStoreFile
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
            buildConfigField("String", "WECHAT_APP_ID", "\"\"")
            isMinifyEnabled = e2eShrink
            isShrinkResources = e2eShrink
            if (e2eShrink) proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // 只有命令行显式提供时才注入；不写死本机地址，发布包也拿不到这两个字段。
            buildConfigField("String", "UPDATE_TEST_BASE_URL", buildConfigString(updateTestBaseUrl))
            buildConfigField("String", "UPDATE_TEST_PUBLIC_KEY", buildConfigString(updateTestPublicKey))
            buildConfigField("String", "UPDATE_TEST_PQ_PUBLIC_KEY", buildConfigString(updateTestPqPublicKey))
        }
        release {
            buildConfigField("String", "WECHAT_APP_ID", "\"$wechatAppId\"")
            buildConfigField("String", "UPDATE_TEST_BASE_URL", "\"\"")
            buildConfigField("String", "UPDATE_TEST_PUBLIC_KEY", "\"\"")
            buildConfigField("String", "UPDATE_TEST_PQ_PUBLIC_KEY", "\"\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("upcpocket")
            }
        }
        create("benchmark") {
            initWith(getByName("release"))
            applicationIdSuffix = ".benchmark"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    androidResources {
        localeFilters += setOf("zh", "zh-rCN", "en")
    }

    packaging {
        dex {
            useLegacyPackaging = true
        }
        // Core campus/schedule 0.4.1 embed byte-identical AGPL and upstream MIT texts.
        // Keep one complete copy of each; assets/third-party/upcpocket-core also ships both.
        resources.pickFirsts += setOf(
            "META-INF/LICENSE",
            "META-INF/UPCPocket-Android-MIT.txt",
        )
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
            "/META-INF/*.version",
            "/DebugProbesKt.bin",
            "/kotlin-tooling-metadata.json",
            "/kotlin/**",
        )
    }
}

androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        if (e2eVersionCode != null) {
            variant.outputs.forEach { output ->
                output.versionCode.set(e2eVersionCode)
                output.versionName.set(e2eVersionName)
            }
        }
    }
}

// Room schema 现由 :feature:focus 导出；app 只保留宿主偏好与系统组件。

dependencies {
    implementation(libs.upcpocket.core.campus)
    implementation(project(":core:designsystem"))
    implementation(project(":core:account"))
    implementation(project(":core:account-api"))
    implementation(project(":core:upc-auth"))
    implementation(project(":core:platform"))
    implementation(project(":core:community-auth"))
    implementation(project(":core:mcp-mobile"))
    implementation(libs.kotlinx.serialization.json)
    implementation(project(":core:plugin-api"))
    implementation(project(":core:plugin-runtime"))
    implementation(project(":core:plugin-ui"))
    implementation(project(":feature:card"))
    implementation(project(":feature:campus-assistant"))
    implementation(project(":feature:power"))
    implementation(project(":feature:classroom"))
    implementation(project(":feature:library"))
    implementation(project(":feature:focus"))
    implementation(project(":feature:timetable"))
    implementation(project(":feature:grades"))
    implementation(project(":feature:todo"))
    implementation(project(":feature:shiguang"))
    implementation(project(":feature:service-portal"))
    implementation(project(":feature:campusmap"))
    implementation(project(":feature:directory"))
    implementation(project(":feature:floorplan"))
    implementation(project(":feature:jwxt"))
    implementation(project(":feature:curriculum"))
    implementation(project(":feature:weizhen"))
    implementation(project(":feature:learning-platforms"))
    implementation(project(":feature:lost-found"))
    implementation(project(":feature:dining"))
    implementation(project(":feature:course-eval"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kyant.backdrop)
    implementation(libs.kyant.shapes)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Material You 配色生成（由种子色算出整套 M3 浅/深配色，见 ui/theme/MaterialYouScheme.kt）
    implementation(libs.material.color.utilities)

    // 本地偏好；专注的 DataStore 与 Room 数据库已随插件迁入 :feature:focus。
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.wechat.sdk)
    implementation(libs.okhttp)

    // 桌面组件：校园卡只读周期更新、课表本地时刻重绘，以及电量手动刷新。
    implementation(libs.androidx.work.runtime.ktx)

    // 已移除的上游依赖，当前功能不需要：
    //  · androidx.security.crypto（当前凭据/会话使用自有 Keystore + AtomicFile 格式，不依赖 Tink）
    //  · okhttp-logging（不引入请求日志）

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(project(":core:account"))
    androidTestImplementation(project(":core:account-api"))

    // 真实 Room（内存 SQLite）+ Android 运行时。
    // 为什么需要：日程换类型、作息改动这类缺陷只在**真的读写数据库**时才暴露 ——
    // "旧行有没有被清掉"用纯函数测不出来（见 ScheduleRepositoryPlanKindTest）。
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
