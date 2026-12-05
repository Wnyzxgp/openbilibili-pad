import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// 正式包签名：密钥与密码放在 tools/.secrets（不进仓库）
val releaseProps = Properties().apply {
    val file = rootProject.file("tools/.secrets/release.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val hasReleaseSigning = releaseProps.isNotEmpty()
// -PreleaseTestDebugSign=true 时用 debug 签名构建 release，便于覆盖安装验证
val releaseTestDebugSign = providers.gradleProperty("releaseTestDebugSign")
    .map { it.toBoolean() }
    .getOrElse(false)

android {
    lint {
        // media3 的 UnstableApi 用 Kotlin `@file:OptIn` 标注；lint 的 UnsafeOptInUsageError
        // 只认 androidx.annotation.OptIn，会对每个调用点报警（85+ 条）。这里关闭该检查，
        // 其它 lint 项仍保持开启。
        disable += "UnsafeOptInUsageError"
        // 以下为风格/升级建议，非缺陷，暂不处理（避免无谓 churn）：
        // UseKtx：项目统一用显式 SharedPreferences.apply() 等写法，不引入 KTX 语法糖
        // GradleDependency / NewerVersionAvailable / UseTomlInstead：依赖版本有意固定，
        //   media3/coil/compileSdk 升级需整体回归，不在本轮范围
        // OldTargetApi：targetSdk 已升到 36（>= 35），保留关闭以免每次 compileSdk 更新都提示升级
        disable += listOf(
            "UseKtx",
            "GradleDependency",
            "NewerVersionAvailable",
            "UseTomlInstead",
            "OldTargetApi",
            // IconLauncherShape：自适应图标背景需要满铺（官方设计），不适用该检查
            "IconLauncherShape",
        )
    }
    namespace = "com.openbili.pad"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.openbili.pad"
        minSdk = 26
        targetSdk = 36
        // 每次构建自动涨版本号，避免 vivo 安装器弹「已安装相同版本」
        // 直接用 epoch 秒（< 2^31），不再取模回绕；跨周期构建不会降级
        versionCode = (System.currentTimeMillis() / 1000).toInt()
        versionName = "0.2.0"
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = rootProject.file(releaseProps.getProperty("storeFile"))
                storePassword = releaseProps.getProperty("storePassword")
                keyAlias = releaseProps.getProperty("keyAlias")
                keyPassword = releaseProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (hasReleaseSigning) {
                signingConfig = if (releaseTestDebugSign) {
                    signingConfigs.getByName("debug")
                } else {
                    signingConfigs.getByName("release")
                }
            }
            isDebuggable = false
            // 关闭 release 优化/混淆：当前 AGP 9 的 optimization 会破坏 kotlin 扩展类
            // （实测 IllegalAccessError: kotlin.text.g ...），正式包先保持不混淆
            optimization {
                enable = false
            }
        }
    }

    buildFeatures {
        compose = true
        // debug 注入钩子用 BuildConfig.DEBUG 门控；release 里钩子无入口且直接返回
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-core")
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.database)
    implementation(libs.androidx.media3.datasource)

    implementation(libs.okhttp)
    implementation(libs.gson)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
}
