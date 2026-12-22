import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseKeystoreBase64: String? = System.getenv("RELEASE_KEYSTORE_BASE64")

android {
    namespace = "dev.auralink"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.auralink"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("APP_VERSION_CODE") ?: "14").toInt()
        versionName = (System.getenv("APP_VERSION_NAME") ?: "0.11.1")
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        if (!releaseKeystoreBase64.isNullOrBlank()) {
            create("release") {
                val keystoreFile = layout.buildDirectory.file("signing/release.keystore").get().asFile
                keystoreFile.parentFile.mkdirs()
                keystoreFile.writeBytes(Base64.getDecoder().decode(releaseKeystoreBase64))
                storeFile = keystoreFile
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            // P1：release 必须经 R8 —— 关闭时类名、字符串常量与接口路径可被 apktool/jadx 直读。
            // 若 release 出现反射/序列化相关崩溃，先补 keep 规则（app/proguard-rules.pro），
            // 临时回退只需把下面两行改回 false；不要改用 debug 签名出包。
            isMinifyEnabled = true
            isShrinkResources = true
            // P0：不再回退 debug 签名。debug keystore 的口令是公开的，任何人可签出同
            // applicationId 的"更新包"覆盖安装。缺少签名 Secrets 时保持未签名产物
            // （无法安装 = 明确失败），内测请用 assembleDebug（applicationId 带 .debug）。
            signingConfig = signingConfigs.findByName("release")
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
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.json:json:20240303")
}
