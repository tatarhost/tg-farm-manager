plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "fun.tatarhost.tgfarmmanager"
    compileSdk = 35

    val telegramApiId = providers.environmentVariable("TELEGRAM_API_ID").orElse("0").get()
    val telegramApiHash = providers.environmentVariable("TELEGRAM_API_HASH").orElse("").get()
    defaultConfig {
        applicationId = "fun.tatarhost.tgfarmmanager"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("int", "TELEGRAM_API_ID", telegramApiId.toIntOrNull()?.toString() ?: "0")
        buildConfigField("String", "TELEGRAM_API_HASH", "\"${telegramApiHash}\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    val telegramApiId = providers.environmentVariable("TELEGRAM_API_ID").orElse("0").get()
    val telegramApiHash = providers.environmentVariable("TELEGRAM_API_HASH").orElse("").get()
    defaultConfig {
        buildConfigField("int", "TELEGRAM_API_ID", telegramApiId.toIntOrNull()?.toString() ?: "0")
        buildConfigField("String", "TELEGRAM_API_HASH", "\"\${telegramApiHash}\"")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("com.google.zxing:core:3.5.3")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
