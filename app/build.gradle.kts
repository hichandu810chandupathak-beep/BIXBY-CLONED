plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.sam.assistant"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sam.assistant"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    // The permanent signing key comes from GitHub secrets; it is never stored in the repository.
    val releaseStore = System.getenv("KEYSTORE_FILE")
    signingConfigs {
        if (!releaseStore.isNullOrBlank()) create("release") {
            storeFile = file(releaseStore)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = "bixby"
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(platform("com.google.firebase:firebase-bom:34.17.0"))
    implementation("com.google.firebase:firebase-ai")
    implementation("com.google.firebase:firebase-auth") { version { strictly("23.2.1") } }
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.google.firebase:firebase-appcheck-recaptcha")
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

// Downloads the offline wake-word model (Apache 2.0, about 36 MB) once, before the first build.
val modelName = "vosk-model-small-en-in-0.4"
val modelDir = file("src/main/assets/model-en-in")
val fetchVoskModel by tasks.registering {
    outputs.dir(modelDir)
    onlyIf { !modelDir.resolve("uuid").exists() }
    doLast {
        val zip = layout.buildDirectory.file("$modelName.zip").get().asFile
        zip.parentFile.mkdirs()
        uri("https://alphacephei.com/vosk/models/$modelName.zip").toURL().openStream().use { input ->
            zip.outputStream().use { input.copyTo(it) }
        }
        copy {
            from(zipTree(zip))
            into(modelDir)
            eachFile { path = path.substringAfter('/') }
            includeEmptyDirs = false
        }
        modelDir.resolve("uuid").writeText(modelName)
    }
}
tasks.named("preBuild") { dependsOn(fetchVoskModel) }

// Speaker model for the optional "only my voice" check (Apache 2.0, about 13 MB).
val spkName = "vosk-model-spk-0.4"
val spkDir = file("src/main/assets/model-spk")
val fetchSpeakerModel by tasks.registering {
    outputs.dir(spkDir)
    onlyIf { !spkDir.resolve("uuid").exists() }
    doLast {
        val zip = layout.buildDirectory.file("$spkName.zip").get().asFile
        zip.parentFile.mkdirs()
        uri("https://alphacephei.com/vosk/models/$spkName.zip").toURL().openStream().use { input ->
            zip.outputStream().use { input.copyTo(it) }
        }
        copy {
            from(zipTree(zip))
            into(spkDir)
            eachFile { path = path.substringAfter('/') }
            includeEmptyDirs = false
        }
        spkDir.resolve("uuid").writeText(spkName)
    }
}
tasks.named("preBuild") { dependsOn(fetchSpeakerModel) }
