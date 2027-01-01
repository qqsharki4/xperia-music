plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.chaquo.python")
}

// Перехват функций для плагинов: собирается отдельно, см. .github/workflows/hook.yml
val xhook = file("libs-xhook")

// Готовый TDLib (Java-классы и .so) распаковывается сюда, см. .github/workflows/app.yml
val tdlib = file("libs-tdlib")

android {
    testBuildType = "release"
    namespace = "icu.xperia.music"
    compileSdk = 37
    defaultConfig {
        applicationId = "icu.xperia.omut" // namespace прежний: к именам классов привязаны плагины
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt() + 1_000_000
        versionName = "0.1.0"
        // Перехват функций нельзя проверить через переводчик arm, поэтому для этой проверки есть сборка под x86_64 без Telegram
        val hookTest = System.getenv("HOOK_TEST") == "1"
        ndk { abiFilters += if (hookTest) "x86_64" else "arm64-v8a" }
        buildConfigField("boolean", "HOOK_TEST", "$hookTest")
    }
    sourceSets["main"].java.srcDir(tdlib.resolve("java"))
    sourceSets["main"].jniLibs.srcDir(tdlib.resolve("libs"))
    sourceSets["main"].java.srcDir(rootProject.file("hook/src/main/java"))
    sourceSets["main"].jniLibs.srcDir(xhook)
    signingConfigs {
        create("release") {
            System.getenv("KEYSTORE_FILE")?.let {
                storeFile = file(it)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "music"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (System.getenv("KEYSTORE_FILE") != null) signingConfigs["release"] else signingConfigs["debug"]
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    lint { checkReleaseBuilds = false }
}

// Python для плагинов. Версия должна совпадать с python3 на машине сборки
chaquopy {
    defaultConfig {
        version = "3.12"
        pip { install("requests==2.32.5") }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    // Невидимая страница веб-прокси
    implementation("androidx.webkit:webkit:1.18.0")
    implementation("androidx.media3:media3-exoplayer:1.11.2")
    implementation("androidx.media3:media3-session:1.11.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.google.zxing:core:3.5.3")
    // Подсказка номера телефона на входе
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
