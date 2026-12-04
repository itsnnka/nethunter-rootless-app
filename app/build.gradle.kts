plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "moe.nnka.nethunter"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "moe.nnka.nethunter"
        minSdk = 27
        targetSdk = 36
        versionCode = 1
        versionName = "0.5.7-shokan"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        viewBinding = true
    }

    android.packagingOptions.jniLibs.useLegacyPackaging = true
}

tasks.register<Exec>("buildRust") {
    description = "Build rust project"
    workingDir = file("src/main/rust")

    doFirst {
        environment("ANDROID_NDK_HOME", "/home/itsnnka/Android/Sdk/ndk/30.0.16248370")
    }

    commandLine(
        "cargo", "ndk",
        "-t", "arm64-v8a",
        "-o", "../jniLibs",
        "build", "--release"
    )
}

tasks.named("preBuild") {
    dependsOn("buildRust")
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.terminal.view)
    implementation(libs.coil)

}