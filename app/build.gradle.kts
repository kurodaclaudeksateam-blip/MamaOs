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

// Firma de release: keystore/keystore.properties (no se sube a git). Ver README → "Firmar las APKs".
val signProps = Properties().apply {
    val f = rootProject.file("keystore/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.mamaos"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mamaos"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
        // Actualizaciones (tabla mamaos_versions + Storage). Clave pública (publishable), solo lectura.
        buildConfigField("String", "UPDATE_URL", "\"${prop("MAMAOS_RELAY_URL")}\"")
        buildConfigField("String", "UPDATE_KEY", "\"${prop("MAMAOS_PUBLIC_KEY")}\"")
    }

    signingConfigs {
        if (signProps.getProperty("storeFile") != null) create("release") {
            storeFile = rootProject.file(signProps.getProperty("storeFile"))
            storePassword = signProps.getProperty("storePassword")
            keyAlias = signProps.getProperty("keyAlias")
            keyPassword = signProps.getProperty("keyPassword")
        }
    }

    // Dos APKs desde el mismo código:
    //  - pro ("MamaOS Pro"): teléfono de Mamá + Control MamaOS (relay cifrado).
    //  - basic ("MamaOS Basic"): solo launcher + optimizador Shizuku, sin conexión con Control (se instala aparte).
    //  Los applicationId no cambian (com.mamaos / com.mamaos.test) para que se actualicen sobre las versiones ya instaladas.
    flavorDimensions += "mode"
    productFlavors {
        create("pro") {
            dimension = "mode"
            resValue("string", "app_name", "MamaOS Pro")
            buildConfigField("boolean", "STANDALONE", "false")
            buildConfigField("String", "RELAY_URL", "\"${prop("MAMAOS_RELAY_URL")}\"")
            buildConfigField("String", "RELAY_KEY", "\"${prop("MAMAOS_RELAY_KEY")}\"")
        }
        create("basic") {
            dimension = "mode"
            applicationIdSuffix = ".test"
            versionNameSuffix = "-basic"
            resValue("string", "app_name", "MamaOS Basic")
            buildConfigField("boolean", "STANDALONE", "true")
            buildConfigField("String", "RELAY_URL", "\"\"")
            buildConfigField("String", "RELAY_KEY", "\"\"")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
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
