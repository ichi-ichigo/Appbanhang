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
    sourceSets {
        getByName("main") {
            java.srcDir(rootProject.file("SmartCard/android-source/src/main/java"))
            res.srcDir(rootProject.file("SmartCard/android-source/src/main/res"))
        }
    }
}

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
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

    // Generate and scan standard QR codes entirely on-device.
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}
