import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("kotlin-android")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

// Llave de firma propia (android/key.properties). Nunca se sube a GitHub: está en .gitignore.
// Sin ese archivo, release se firma con la llave de pruebas (sirve para probar, no para publicar).
val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("key.properties")
val tieneLlave = keystorePropertiesFile.exists()
if (tieneLlave) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

android {
    namespace = "mx.com.checador.kiosco"
    // Google Play exige apuntar a Android 16 (API 36) o superior.
    compileSdk = 36
    ndkVersion = "27.0.12077973"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = JavaVersion.VERSION_11.toString()
    }

    defaultConfig {
        // No cambiar: las tablets ya instaladas se actualizan por este identificador.
        applicationId = "mx.com.checador.kiosco"
        minSdk = 26
        targetSdk = 36
        versionCode = flutter.versionCode
        versionName = flutter.versionName

        // Símbolos del código nativo (TensorFlow Lite, ML Kit) para que Play muestre fallos legibles.
        ndk {
            debugSymbolLevel = "SYMBOL_TABLE"
        }
    }

    // Dos variantes de la misma app:
    //   tablet: APK directo para tablets de sucursal (kiosco, arranque al encender, autoactualización).
    //   tienda: Google Play, celulares de empleados (sin permisos de kiosco ni de instalar APK).
    flavorDimensions += "canal"
    productFlavors {
        create("tablet") {
            dimension = "canal"
        }
        create("tienda") {
            dimension = "canal"
            // En Google Play la app se llama mx.presentechecador.app (el identificador viejo quedó apartado
            // en Play). Solo cambia el identificador de la tienda: el código, los canales y las tablets
            // (variante tablet, mx.com.checador.kiosco) siguen igual.
            applicationId = "mx.presentechecador.app"
        }
    }

    signingConfigs {
        if (tieneLlave) {
            create("release") {
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
                storeFile = file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
            }
        }
    }

    buildTypes {
        release {
            // Reglas para el optimizador (R8): TensorFlow Lite y ML Kit.
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (tieneLlave) {
                signingConfigs.getByName("release")
            } else {
                logger.warn("AVISO: falta android/key.properties; release se firma con la llave de pruebas.")
                signingConfigs.getByName("debug")
            }
        }
    }
}

flutter {
    source = "../.."
}
