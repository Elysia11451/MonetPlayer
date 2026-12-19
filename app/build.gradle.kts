plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    // AGP 9 内置 Kotlin 支持，不再需要 org.jetbrains.kotlin.android
    namespace = "top.yg.monetplayer"
    compileSdk = 37
    // Compose BOM 2026.12.00 把 foundation/ui 抬到 1.13.1，其 aar-metadata 要求 37.1+
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "top.yg.monetplayer"
        // 按用户要求：最低 Android 10；上限跟最新系统，不为兼容性降级
        minSdk = 29
        // Android 17（API 37）：大屏方向/尺寸调整限制已不能退出，
        // 本地网络、CT、后台音频等目标 37 的行为一起适配。
        targetSdk = 37
        versionCode = 99
        versionName = "0.9.3"
    }

    androidResources {
        // AGP 9 移除了 resourceConfigurations，语言过滤走这里
        localeFilters += listOf("zh", "en")
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.splashscreen)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.reorderable)
    implementation(libs.kyant.shapes)
    implementation(libs.kyant.capsule)
    implementation(libs.haze)
    implementation(libs.haze.blur)

    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.animation)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.graphics.shapes)
    implementation(libs.material.kolor)
    implementation(libs.lyrics.ui)
    implementation(libs.lyrics.core)

    implementation(libs.media3.session)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.datasource)
    implementation(libs.media3.common)
    implementation(libs.media3.ui)

    testImplementation("junit:junit:4.13.2")
}
