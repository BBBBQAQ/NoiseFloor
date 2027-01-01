plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("kotlin-kapt")
}

android {
    namespace = "com.bbbbqaq.noisefloor"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.bbbbqaq.noisefloor"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    testImplementation(fileTree("libs") { include("junit-4.13.2.jar", "hamcrest-core-1.3.jar") })
}
