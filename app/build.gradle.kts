plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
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
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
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

// TEMPORARY: print whether the wake model knows the words for the new wake phrase.
tasks.register("checkWords") {
    dependsOn(fetchVoskModel)
    doLast {
        val files = modelDir.walk().filter { it.isFile && (it.name == "Gr.fst" || it.name == "words.txt") }.toList()
        println("WORDCHECK files " + files.map { it.name })
        for (file in files) {
            val data = String(file.readBytes(), Charsets.ISO_8859_1)
            for (word in listOf("bixby", "bixbi", "bix", "bixie", "big", "bee", "bi", "by", "bye", "pixie", "bigsby", "sam")) {
                val key = if (file.name == "words.txt") "\n$word " else "" + word.length.toChar() + "\u0000\u0000\u0000" + word
                println("WORDCHECK ${file.name} $word ${data.contains(key)}")
            }
        }
    }
}
tasks.named("preBuild") { dependsOn("checkWords") }
