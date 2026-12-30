import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.1.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
    id("org.jetbrains.compose") version "1.7.3"
}

group = "com.aistudio.xauscalp.desktop"
version = "1.0.6"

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
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "XauCore"
            packageVersion = "1.0.6"
            // ASCII-only description avoids JDK 17 jpackage/WiX XML corruption on Windows 10
            description = "Terminal analyse fondamentale XAUUSD"
            vendor = "XauCore"
            copyright = "Copyright XauCore"

            // Include all JDK modules so HTTPS TLS, Windows cert store (mscapi), locales, XML and Tray never crash
            includeAllModules = true

            windows {
                menuGroup = "XauCore"
                shortcut = true
                dirChooser = false
                perUserInstall = true
                upgradeUuid = "c7a1f4e8-2b93-4d6e-9f05-6a8c1d3e5f72"
                val icoFile = project.file("src/main/resources/xaucore.ico")
                if (icoFile.exists()) {
                    iconFile.set(icoFile)
                }
            }
        }
    }
}
