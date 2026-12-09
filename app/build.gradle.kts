import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Credenciales del relay (Supabase). Se leen de local.properties (no se suben a git).
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun prop(name: String) = (localProps.getProperty(name) ?: System.getenv(name) ?: "").trim()

android {
    namespace = "com.mamaos"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mamaos"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    // Dos APKs desde el mismo código:
    //  - full: teléfono de Mamá + Control MamaOS (relay cifrado).
    //  - prueba ("MamaOS Test"): solo launcher + optimizador Shizuku, sin conexión con Control (se instala aparte).
    flavorDimensions += "mode"
    productFlavors {
        create("full") {
            dimension = "mode"
            resValue("string", "app_name", "MamaOS")
            buildConfigField("boolean", "STANDALONE", "false")
            buildConfigField("String", "RELAY_URL", "\"${prop("MAMAOS_RELAY_URL")}\"")
            buildConfigField("String", "RELAY_KEY", "\"${prop("MAMAOS_RELAY_KEY")}\"")
        }
        create("prueba") {
            dimension = "mode"
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
            resValue("string", "app_name", "MamaOS Test")
            buildConfigField("boolean", "STANDALONE", "true")
            buildConfigField("String", "RELAY_URL", "\"\"")
            buildConfigField("String", "RELAY_KEY", "\"\"")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.09.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    // Shizuku: ejecutar comandos con permisos de ADB desde el propio teléfono (sin PC)
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
