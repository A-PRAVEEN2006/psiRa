import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(17)
}


dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.json)
    implementation(libs.logback)
}

compose.desktop {
    application {
        mainClass = "com.project1.psira.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "PsiRa"
            packageVersion = "1.0.0"
            description = "PsiRa Secure Communication Network"
            vendor = "PRIME X Stealth Security Division"

            windows {
                menuGroup = "PsiRa"
                upgradeUuid = "c98a9477-d4d5-4b33-b264-de6f8ccfef38"
            }

            macOS {
                bundleID = "com.project1.psira.desktop"
            }

            linux {
                packageName = "psira"
            }
        }
    }
}
