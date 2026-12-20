plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.tiltcontroller"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.tiltcontroller"
        minSdk = 26
        targetSdk = 36
        versionCode = 15
        versionName = "0.8.0"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// The previous public test APKs use the debug key. Keep their installs and data intact.
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.applicationId.set("dev.stickrelay.gamepad")
    }
}

dependencies {
    implementation("org.signal.forks:noise-java:0.1.1")
    implementation(platform("androidx.compose:compose-bom:2026.02.01"))
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    testImplementation("junit:junit:4.13.2")
}
