plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.luftaquila.hometty.platform"
    compileSdk = 37
    compileSdkMinor = 2
    buildToolsVersion = "37.0.0"
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    testImplementation(libs.junit)
    implementation(project(":resources"))
    implementation(project(":core"))
    implementation(libs.coroutines)
    implementation(libs.android.core)
    implementation(project(":data"))
    implementation(libs.work)
    implementation(libs.okhttp)
    implementation(libs.billing.ktx)
    implementation(libs.jsoup)
}
