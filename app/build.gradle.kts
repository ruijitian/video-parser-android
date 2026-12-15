plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val targetAbis = providers.gradleProperty("targetAbis").orElse("arm64-v8a").get()
    .split(',').map(String::trim).filter(String::isNotEmpty).distinct()
require(targetAbis.isNotEmpty() && targetAbis.all { it in setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86") })

// Keep signing material outside the repository. All four variables are required together.
val releaseSigning = listOf("VP_KEYSTORE_FILE", "VP_KEYSTORE_PASSWORD", "VP_KEY_ALIAS", "VP_KEY_PASSWORD")
    .associateWith { providers.environmentVariable(it).orNull }
require(releaseSigning.values.all { it.isNullOrBlank() } || releaseSigning.values.all { !it.isNullOrBlank() }) {
    "Set all VP_KEYSTORE_FILE, VP_KEYSTORE_PASSWORD, VP_KEY_ALIAS and VP_KEY_PASSWORD, or leave all unset"
}

android {
    namespace = "com.example.videoparser"
    compileSdk = 35
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlinOptions { jvmTarget = "21" }
    defaultConfig {
        applicationId = "com.example.videoparser"
        minSdk = 26
        targetSdk = 34
        versionCode = 42
        versionName = "0.13.13"
        ndk { abiFilters += targetAbis }
    }
    signingConfigs {
        if (!releaseSigning["VP_KEYSTORE_FILE"].isNullOrBlank()) {
            create("distribution") {
                storeFile = rootProject.file(releaseSigning.getValue("VP_KEYSTORE_FILE")!!)
                storePassword = releaseSigning["VP_KEYSTORE_PASSWORD"]
                keyAlias = releaseSigning["VP_KEY_ALIAS"]
                keyPassword = releaseSigning["VP_KEY_PASSWORD"]
            }
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("distribution") ?: signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    buildFeatures { compose = true }
    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("generated/rust-jni"))
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        jniLibs.useLegacyPackaging = true
    }
}

val rustInputs = fileTree("../native-core") { exclude("target/**") }
val rustScript = rootProject.file("scripts/build-rust.ps1")
val buildRustAndroid by tasks.registering(Exec::class) {
    inputs.files(rustInputs, rustScript, rootProject.file(".cargo/config.toml"))
    inputs.property("targetAbis", targetAbis)
    val destination = layout.buildDirectory.dir("generated/rust-jni")
    outputs.dir(destination)
    workingDir(rootProject.projectDir)
    commandLine("pwsh", "-NoProfile", "-File", rustScript, "-Mode", "Android", "-Abis", targetAbis.joinToString(","), "-OutputDir", destination.get().asFile)
}
val buildRustHost by tasks.registering(Exec::class) {
    inputs.files(rustInputs, rustScript, rootProject.file(".cargo/config.toml"))
    val destination = layout.buildDirectory.dir("generated/rust-host")
    outputs.dir(destination)
    workingDir(rootProject.projectDir)
    commandLine("pwsh", "-NoProfile", "-File", rustScript, "-Mode", "Host", "-OutputDir", destination.get().asFile)
}
tasks.configureEach {
    if (name.startsWith("merge") && name.endsWith("JniLibFolders")) dependsOn(buildRustAndroid)
}
tasks.withType<Test>().configureEach {
    dependsOn(buildRustHost)
    systemProperty("java.library.path", layout.buildDirectory.dir("generated/rust-host").get().asFile.absolutePath)
}

dependencies {
    constraints {
        // Compose UI still needs this transitively; retain the tested atomic-group version.
        implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    }
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.12.1")
    implementation("top.yukonga.miuix.kmp:miuix:0.4.9")
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
}
