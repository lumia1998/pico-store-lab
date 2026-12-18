plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

val copyStoreCatalog = tasks.register<Copy>("copyStoreCatalog") {
    from(rootProject.file("contracts/v1/catalog.json"))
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
        versionCode = 17
        versionName = "0.1.16-p4"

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
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    testImplementation(libs.junit)
}
