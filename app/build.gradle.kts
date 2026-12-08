// [P3.3 · paso 1] La firma de publicación se lee de claves.properties, en la
// raíz del proyecto y fuera de git. Sin ese fichero el proyecto compila igual,
// pero la release sale sin firmar.
import java.io.FileInputStream
import java.util.Properties

val propsClaves = Properties().apply {
    val fichero = rootProject.file("claves.properties")
    if (fichero.exists()) load(FileInputStream(fichero))
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    id("com.google.devtools.ksp") version "2.2.10-2.0.2"
    kotlin("plugin.serialization") version "2.2.10"
}

android {
    namespace = "es.uma.seguridad.labaccess"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "es.uma.seguridad.labaccess"
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("publicacion") {
            storeFile = rootProject.file(
                propsClaves.getProperty("almacen") ?: "claves-practica.jks"
            )
            storePassword = propsClaves.getProperty("clave_almacen")
            keyAlias = propsClaves.getProperty("alias")
            keyPassword = propsClaves.getProperty("clave_alias")
        }
    }

    buildTypes {
        release {
            // Solo se firma si hay claves.properties y el almacén que nombra.
            // Sin ellos (un clon recién hecho) assembleRelease termina igual y
            // deja app-release-unsigned.apk, que no se puede instalar.
            if (rootProject.file("claves.properties").exists() &&
                signingConfigs.getByName("publicacion").storeFile?.exists() == true
            ) {
                signingConfig = signingConfigs.getByName("publicacion")
            }

            // [P3.3 · paso 6] Reducción y ofuscación para TODA la aplicación, no
            // solo para las librerías. Las reglas de conservación están en
            // src/main/keepRules/reglas.keep, cada una con su motivo.
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        // P3.1: BuildConfig.DEBUG decide el nivel del registro de OkHttp
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.navigation.compose)
    // P3.1 (almacenamiento local seguro): diálogo biométrico y BD cifrada
    implementation(libs.biometric)
    implementation(libs.fragment.ktx)
    implementation(libs.sqlcipher.android)
    // P3.3 (permiso de cámara): CameraX para la vista previa y el análisis de
    // fotogramas, y el núcleo de ZXing para decodificar el QR. Se eligió ZXing
    // y no ML Kit porque es Java puro, sin servicios de Google ni telemetría:
    // no abre ninguna conexión de red propia.
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}