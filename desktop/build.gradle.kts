import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.1.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
    id("org.jetbrains.compose") version "1.7.3"
}

group = "com.aistudio.xauscalp.desktop"
version = "1.0.0"

kotlin {
    jvmToolchain(17)
}

sourceSets {
    main {
        kotlin {
            // Reuse pure-Kotlin domain models, market hours/holidays, technicals & surprise evaluator directly
            srcDir("../app/src/main/java/com/example/model")
        }
    }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
}

compose.desktop {
    application {
        mainClass = "com.example.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "XauCore"
            packageVersion = "1.0.0"
            description = "Terminal d'analyse fondamentale et scalping XAUUSD (Or)"
            vendor = "XauCore"
            copyright = "XauCore"

            // Required JRE modules so HTTPS (TLS/EC), XML RSS parsing, and Desktop Tray work cleanly
            modules("java.desktop", "java.xml", "java.logging", "jdk.crypto.ec", "jdk.crypto.cryptoki")

            windows {
                menuGroup = "XauCore"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "8d3e4b2a-9c51-4e6f-a1b2-3d4e5f6a7b8c"
                val icoFile = project.file("src/main/resources/xaucore.ico")
                if (icoFile.exists()) {
                    iconFile.set(icoFile)
                }
            }
        }
    }
}
