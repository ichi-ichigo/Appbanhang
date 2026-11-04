plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.services)}

android {
    namespace = "com.example.appbanhang"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.example.appbanhang"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    
    // Image Loading - Glide
    implementation(libs.glide)
    annotationProcessor(libs.glide.compiler)
    
    // ViewPager2 for Carousel
    implementation(libs.viewpager2)
    
    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.functions)
    
    // Location (GPS) — FusedLocationProviderClient
    implementation("com.google.android.gms:play-services-location:21.3.0")

    // Google Maps SDK for Android
    implementation("com.google.android.gms:play-services-maps:19.0.0")
    
    // Animations
    implementation(libs.lottie)
    
    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}
