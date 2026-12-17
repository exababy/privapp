import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Imza bilgileri: kok dizindeki keystore.properties varsa o, yoksa depodaki sabit anahtar kullanilir.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.privapp.personel"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.privapp.personel"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "1.4"
    }

    signingConfigs {
        create("app") {
            storeFile = rootProject.file(keystoreProps.getProperty("storeFile", "signing/privapp.jks"))
            storePassword = keystoreProps.getProperty("storePassword", "privapp-store")
            keyAlias = keystoreProps.getProperty("keyAlias", "privapp")
            keyPassword = keystoreProps.getProperty("keyPassword", "privapp-store")
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("app")
        }
        release {
            // JDBC suruculeri yansima (reflection) kullandigi icin kod kucultme kapali.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("app")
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
    packaging {
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/*.kotlin_module",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
            )
        }
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.navigation:navigation-compose:2.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    // JDBC suruculeri (Android ile uyumlu surumler)
    implementation("mysql:mysql-connector-java:5.1.49")
    implementation("org.postgresql:postgresql:42.2.9")
    implementation("net.sourceforge.jtds:jtds:1.3.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}

// Veritabani testleri ortam degiskenlerine baglidir; degisince testler yeniden calissin.
tasks.withType<Test>().configureEach {
    listOf("PRIVAPP_TEST_MYSQL", "PRIVAPP_TEST_POSTGRES", "PRIVAPP_TEST_MSSQL").forEach {
        inputs.property(it, System.getenv(it) ?: "")
    }
}
