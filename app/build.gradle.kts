plugins { alias(libs.plugins.android.application); alias(libs.plugins.compose) }
android {
    namespace = "com.lumina.gallery"
    compileSdk = 36
    compileSdkExtension = 19
    defaultConfig {
        applicationId = "com.lumina.gallery"
        minSdk = 35
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["appLabel"] = "Lumina"
    }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    val releaseStore = providers.environmentVariable("LUMINA_KEYSTORE_PATH").orNull
    if (releaseStore != null) signingConfigs.create("privateRelease") {
        storeFile = file(releaseStore)
        storePassword = providers.environmentVariable("LUMINA_KEYSTORE_PASSWORD").get()
        keyAlias = providers.environmentVariable("LUMINA_KEY_ALIAS").get()
        keyPassword = providers.environmentVariable("LUMINA_KEY_PASSWORD").get()
    }
    buildTypes { release {
        isMinifyEnabled = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        if (releaseStore != null) signingConfig = signingConfigs.getByName("privateRelease")
    } }
    buildTypes.create("qa") {
        initWith(buildTypes.getByName("debug"))
        applicationIdSuffix = ".qa"
        versionNameSuffix = "-qa"
        manifestPlaceholders["appLabel"] = "Lumina QA"
        matchingFallbacks += "debug"
    }
    buildTypes.create("benchmark") {
        initWith(buildTypes.getByName("release"))
        matchingFallbacks += "release"
    }
    testBuildType = "qa"
    testOptions { unitTests.isReturnDefaultValues = true }
    // Compose 1.9's bundled detector crashes in AGP 9.2's FIR frontend. All other lint checks stay enabled.
    lint { disable += "ConfigurationScreenWidthHeight" }
}
dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui); implementation(libs.compose.foundation)
    implementation(libs.compose.material3); implementation(libs.compose.icons)
    implementation(libs.compose.preview); debugImplementation(libs.compose.tooling)
    implementation(libs.activity); implementation(libs.lifecycle); implementation(libs.viewmodel)
    implementation(libs.fragment)
    implementation(libs.coil); implementation(libs.coil.gif); implementation(libs.coil.svg); implementation(libs.exif)
    implementation(libs.coil.video)
    implementation(libs.media3.player); implementation(libs.media3.ui); implementation(libs.media3.transformer)
    implementation(libs.coroutines)
    testImplementation(libs.junit)
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
