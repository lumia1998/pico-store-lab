plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val copyStoreCatalog = tasks.register<Copy>("copyStoreCatalog") {
    from("../../../contracts/v1/catalog.json")
    into(layout.buildDirectory.dir("generated/catalog-assets"))
}

tasks.named("preBuild") {
    dependsOn(copyStoreCatalog)
}

android {
    namespace = "dev.nkanf.picostore.p4"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.nkanf.picostore.p4"
        minSdk = 29
        targetSdk = 34
        versionCode = 11
        versionName = "0.1.10-p4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets {
        getByName("main") {
            assets.srcDir(layout.buildDirectory.dir("generated/catalog-assets"))
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
