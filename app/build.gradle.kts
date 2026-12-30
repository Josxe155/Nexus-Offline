plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.nexusoffline.app"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig { applicationId = "com.nexusoffline.app"; minSdk = 31; targetSdk = 35; versionCode = 1; versionName = "0.1.0"; ndk { abiFilters += listOf("arm64-v8a", "x86_64") }; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    val keyPath = System.getenv("NEXUS_KEYSTORE")
    val keyPassword = System.getenv("NEXUS_SIGN_PASSWORD")
    if (!keyPath.isNullOrBlank() && !keyPassword.isNullOrBlank()) {
        signingConfigs { create("nexusRelease") { storeFile = file(keyPath); storePassword = keyPassword; keyAlias = "nexus-offline"; this.keyPassword = keyPassword } }
    }
    buildTypes { debug { signingConfigs.findByName("nexusRelease")?.let { signingConfig = it } }; release { isMinifyEnabled = false; signingConfigs.findByName("nexusRelease")?.let { signingConfig = it } } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    packaging { jniLibs { useLegacyPackaging = true }; resources { excludes += setOf("META-INF/DEPENDENCIES","META-INF/LICENSE.md","META-INF/LICENSE-notice.md","META-INF/NOTICE.md") } }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.19.0")
    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-database")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    testImplementation("junit:junit:4.13.2")
}
