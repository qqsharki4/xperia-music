plugins { alias(libs.plugins.agp.app) }

val androidCompileSdkVersion: Int by rootProject.extra
val androidBuildToolsVersion: String by rootProject.extra
val androidNdkVersion: String by rootProject.extra
val androidCmakeVersion: String by rootProject.extra

android {
    namespace = "icu.xperia.hooktest"
    compileSdk = androidCompileSdkVersion
    buildToolsVersion = androidBuildToolsVersion
    ndkVersion = androidNdkVersion
    buildFeatures { buildConfig = false; prefab = true }
    defaultConfig {
        applicationId = "icu.xperia.hooktest"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_static", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON", "-DCMAKE_BUILD_TYPE=Release"); targets += "xhook" } }
    }
    buildTypes { debug { isDebuggable = false } } // в отладочной сборке ART ничего не встраивает, это не похоже на настоящую
    externalNativeBuild { cmake { path = file("src/main/jni/CMakeLists.txt"); version = androidCmakeVersion } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

dependencies {
    implementation(libs.cxx.full)
    implementation(libs.dobby)
    androidTestImplementation(libs.test.ext.junit)
    androidTestImplementation(libs.test.runner)
}
