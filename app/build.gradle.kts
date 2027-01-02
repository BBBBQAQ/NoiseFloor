import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("kotlin-kapt")
}

// 正式签名：优先读环境变量（CI 用 secrets），其次读项目根目录或 ~/.pocketfm-build/keystore 下的 keystore.properties（本地）
val releaseKeystoreProps: Properties? = run {
    val props = Properties()
    val file = listOf(
        rootProject.file("keystore.properties"),
        File(System.getProperty("user.home"), ".pocketfm-build/keystore/keystore.properties")
    ).firstOrNull { it.isFile }
    if (file != null) {
        file.inputStream().use { props.load(it) }
        props
    } else {
        null
    }
}

fun signingValue(key: String, env: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() }
        ?: releaseKeystoreProps?.getProperty(key)?.takeIf { it.isNotBlank() }

val releaseStoreFile = signingValue("storeFile", "RELEASE_KEYSTORE_FILE")
val releaseStorePassword = signingValue("storePassword", "RELEASE_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingValue("keyAlias", "RELEASE_KEY_ALIAS")
val releaseKeyPassword = signingValue("keyPassword", "RELEASE_KEY_PASSWORD")
val hasReleaseKeystore = releaseStoreFile != null && File(releaseStoreFile).isFile &&
    releaseStorePassword != null && releaseKeyAlias != null && releaseKeyPassword != null

android {
    namespace = "com.bbbbqaq.noisefloor"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.bbbbqaq.noisefloor"
        minSdk = 26
        targetSdk = 34
        versionCode = 7
        versionName = "1.0.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = File(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            // 正式包：同样走 R8 + 资源压缩，使用正式密钥签名（无密钥时退回 debug 签名并在构建日志提示）
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                println("WARNING: 未找到正式签名密钥（keystore.properties 或 RELEASE_KEYSTORE_* 环境变量），release 包将退回 debug 签名")
                signingConfigs.getByName("debug")
            }
        }
        debug {
            // 交付包（debug 签名，直接使用正式包名 com.bbbbqaq.noisefloor）同样走 R8 + 资源压缩：dex 由 ~30MB 压到数 MB 级
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    lint {
        // 离线构建环境没有 lint-gradle 缓存，跳过 release 的 lintVital 检查（不影响编译与打包）
        checkReleaseBuilds = false
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")

    // 任务 2：AndroidX Media3 真实后台播放（本地缓存 1.4.0；okhttp 数据源无离线缓存，暂用默认 HTTP/合成音源）
    implementation("androidx.media3:media3-exoplayer:1.4.0")
    implementation("androidx.media3:media3-session:1.4.0")
    // 调频FM 的国内电台里有大量 HLS（.m3u8）直播流，缺这个模块会在 setMediaItem 时抛
    // ClassNotFoundException，导致切台失败、上一路播客继续出声
    implementation("androidx.media3:media3-exoplayer-hls:1.4.0")

    // 任务 3：Room 持久化（订阅源 / 频点绑定 / 单集进度 / 书签 / 待听队列）与 DataStore 设置存储
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    debugImplementation("androidx.compose.ui:ui-tooling")

    // 纯 Kotlin 逻辑的 JVM 单元测试（解析、缓存、频点与文案映射，无需模拟器）
    // 本机 Gradle 配置的 Maven 代理不可用，junit / hamcrest 以本地 jar 形式提供（app/libs）
    testImplementation(fileTree("libs") { include("junit-4.13.2.jar", "hamcrest-core-1.3.jar", "json-20240303.jar") })
    // 与 Android 运行时同源的 KXmlParser：让 RSS 解析器可以在 JVM 单元测试里直接跑真实订阅源
    testImplementation("net.sf.kxml:kxml2:2.3.0")
}
