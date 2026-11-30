import korlibs.korge.gradle.*
import org.gradle.api.Project
import org.gradle.api.file.FileTree
import org.gradle.api.tasks.Copy
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.tasks.bundling.Jar

fun Project.patchMacosCameraPermission() {
    val appName = korge.name

    // Patch the generated macOS bundle so AVFoundation can prompt for camera access.
    tasks.matching { it.name == "packageJvmMacosApp" }.configureEach {
        doLast {
            val plistFile = layout.buildDirectory
                .file("platforms/jvm-macos/game.app/Contents/Info.plist")
                .get()
                .asFile

            if (!plistFile.isFile) return@doLast

            val currentText = plistFile.readText()
            val usageDescription = "$appName requires camera access for live road detection."
            val usageEntries = listOf(
                "NSCameraUsageDescription" to usageDescription,
                "NSMainCameraUsageDescription" to usageDescription
            )

            val missingEntries = usageEntries.filter { (key, _) ->
                !currentText.contains("<key>$key</key>")
            }
            if (missingEntries.isEmpty()) return@doLast

            val injectedEntries = missingEntries.joinToString("\n") { (key, description) ->
                "  <key>$key</key>\n" +
                    "  <string>$description</string>"
            }
            val updatedText = currentText.replace("</dict></plist>", "$injectedEntries\n</dict></plist>")

            if (updatedText == currentText) {
                error("Could not patch macOS Info.plist with camera usage description")
            }

            plistFile.writeText(updatedText)
        }
    }
}

fun Project.bundleTouchDetectionModels() {
    val touchDetectionModels: FileTree = fileTree("resources/models/hand") {
        include("*.onnx")
    }

    tasks.named<Copy>("jvmProcessResources") {
        from(touchDetectionModels) {
            into("models/hand")
        }
    }

    tasks.named<Copy>("jvmTestProcessResources") {
        from(touchDetectionModels) {
            into("models/hand")
        }
    }

    tasks.named<Jar>("jvmJar") {
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        from(touchDetectionModels) {
            into("models/hand")
        }
    }
}

plugins {
	alias(libs.plugins.korge)
}

korge {
	id = "com.sample.demo"

// To enable all targets at once

	//targetAll()

// To enable targets based on properties/environment variables
	//targetDefault()

// To selectively enable targets
	
	targetJvm()
	//targetJs()
    //targetWasm()
	targetDesktop()
	//targetIos()
	//targetAndroid()

	serializationJson()
}


dependencies {
    add("commonMainApi", project(":deps"))
    //add("commonMainApi", project(":korge-dragonbones"))
    add("jvmMainImplementation", "org.jgrapht:jgrapht-core:1.5.2")
    add("jvmMainImplementation","org.json:json:20231013")
    add("jvmMainImplementation", "org.bytedeco:opencv-platform:4.9.0-1.5.10")
    add("jvmMainImplementation", "com.microsoft.onnxruntime:onnxruntime:1.18.0")
    add("jvmMainImplementation", "org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0-RC.2")
    add("jvmMainImplementation", platform("io.ktor:ktor-bom:2.3.12"))
    add("jvmMainImplementation", "io.ktor:ktor-client-cio")
    add("jvmMainImplementation", "io.ktor:ktor-client-content-negotiation")
    add("jvmMainImplementation", "io.ktor:ktor-client-websockets")
    add("jvmMainImplementation", "io.ktor:ktor-serialization-kotlinx-json")
    add("jvmMainRuntimeOnly", "org.slf4j:slf4j-simple:1.7.36")
    add("jvmTestImplementation", "io.ktor:ktor-server-cio:2.3.12")
    add("jvmTestImplementation", "io.ktor:ktor-server-netty:2.3.12")
    add("jvmTestImplementation", "io.ktor:ktor-server-websockets:2.3.12")
}

repositories {
    mavenCentral()
}

patchMacosCameraPermission()
bundleTouchDetectionModels()
