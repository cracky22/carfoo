plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "de.cracky.carfoo"
    compileSdk = 34
    defaultConfig { 
        applicationId = "de.cracky.carfoo"; 
        minSdk = 26; 
        targetSdk = 34; 
        versionCode = 5; 
        versionName = "1.1.7" 
    }

    buildFeatures { 
        compose = true 
    }
    
    compileOptions { 
        sourceCompatibility = JavaVersion.VERSION_17; 
        targetCompatibility = JavaVersion.VERSION_17 
    }
}
kotlin {
    compilerOptions { 
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    testImplementation("junit:junit:4.13.2")
}
