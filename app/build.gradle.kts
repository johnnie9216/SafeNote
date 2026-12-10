plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 在 GitHub Actions 上：推送 tag v1.2.3 → versionName = 1.2.3，versionCode = 第幾次建置
// 版本號：取自版本標籤（v1.2.3 或 V1.2.3 → 1.2.3）
val ciTag = System.getenv("RELEASE_TAG")?.takeIf { it.isNotBlank() } ?: System.getenv("GITHUB_REF_NAME")
val ciVersionName = ciTag?.takeIf { it.startsWith("v", ignoreCase = true) }?.drop(1)
val ciVersionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()

android {
    namespace = "io.github.safenote"
    compileSdk = 34

    defaultConfig {
        applicationId = "io.github.safenote"
        minSdk = 26
        targetSdk = 34
        versionCode = ciVersionCode ?: 1
        versionName = ciVersionName ?: "0.1.0-dev"
    }

    signingConfigs {
        val storePath = System.getenv("SIGNING_STORE_FILE")
        if (storePath != null) {
            create("release") {
                storeFile = file(storePath)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")?.trim()
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")?.trim()
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")?.trim()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 沒設定正式金鑰時退回 debug 金鑰（可安裝，但每次建置金鑰不同，無法覆蓋更新）
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.02"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.core:core-ktx:1.13.1")
}
