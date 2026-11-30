import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}
val privateBeta = providers.gradleProperty("privateBeta").orElse("true").get().toBooleanStrict()
val billingEnabled = providers.gradleProperty("enableBilling").orElse("false").get().toBooleanStrict()
val playKey = providers.gradleProperty("playBillingPublicKey").orElse("").get()
require(!billingEnabled || (!privateBeta && playKey.matches(Regex("[A-Za-z0-9+/=]{64,8192}")))) {
    "Paid builds require privateBeta=false and a Play RSA public key; the default beta never charges."
}
if (billingEnabled) {
    require(runCatching { KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(playKey))) }.isSuccess) { "Play verification key must be a valid RSA public key." }
}
android {
    namespace = "com.studyapp.android"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "com.studyapp.android"
        buildConfigField("boolean", "PLAY_SDK_INCLUDED", billingEnabled.toString())
        buildConfigField("boolean", "PRIVATE_BETA", privateBeta.toString())
        buildConfigField("boolean", "BILLING_ENABLED", billingEnabled.toString())
        buildConfigField("String", "PLAY_PUBLIC_KEY", "\"$playKey\"")
        buildConfigField("String", "PRO_PRODUCT", "\"revispring_pro\"")
        minSdk = 26
        targetSdk = 37
        versionCode = 14
        versionName = "1.4.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    sourceSets.getByName("main").kotlin.directories.add(if (billingEnabled) "src/playBilling/kotlin" else "src/noBilling/kotlin")
    sourceSets.getByName("androidTest").assets.directories.add("$projectDir/schemas")
    // Explicit developer opt-in only: never make ordinary test runs contact an AI provider.
    if(providers.gradleProperty("liveGroqSmoke").orNull=="true")sourceSets.getByName("androidTest").kotlin.directories.add("src/liveGroqTest/kotlin")
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { isCoreLibraryDesugaringEnabled = true; sourceCompatibility = JavaVersion.VERSION_21; targetCompatibility = JavaVersion.VERSION_21 }
    buildTypes {
        debug { buildConfigField("boolean", "PRIVATE_BETA", "true"); buildConfigField("boolean", "BILLING_ENABLED", "false"); applicationIdSuffix = ".debug"; versionNameSuffix = "-dev" }
        release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro") } }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    coreLibraryDesugaring(libs.desugar.nio)
    implementation(project(":engine"))
    if (billingEnabled) implementation(libs.billing)
    implementation(libs.webkit)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    // The Android AAR contains ABI-specific JNI libraries; the desktop JAR is not suitable here.
    implementation(libs.zstd) { artifact { type = "aar"; extension = "aar" } }
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.preview)
    implementation(libs.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.navigation)
    implementation(libs.room.runtime)
    implementation(libs.datastore)
    implementation(libs.work)
    implementation(libs.hilt.android)
    implementation(libs.coroutines.core)
    implementation(libs.serialization.json)
    ksp(libs.hilt.compiler)
    ksp(libs.room.compiler)
    debugImplementation(libs.compose.tooling)
    debugImplementation(libs.compose.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test)
    androidTestImplementation(libs.android.test.runner)
    androidTestImplementation(libs.android.test.junit)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.work.testing)
}
