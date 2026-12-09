import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
    alias(libs.plugins.sqldelight)
}

kotlin {
    jvmToolchain(25)
}

dependencies {
    implementation(project(":core"))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.sqldelight.sqlite.driver)
    implementation(libs.sqldelight.coroutines)
    testImplementation(kotlin("test"))
}

sqldelight {
    databases {
        create("CubeTraceDatabase") {
            packageName.set("io.github.pdesous4.cubetrace.desktop.db")
            dialect(libs.sqldelight.sqlite.dialect)
            // Schema v1 is the .sq files. Each later change is a numbered
            // migration next to them: 1.sqm upgrades v1 to v2, and so on.
        }
    }
}

tasks.test {
    useJUnitPlatform()
    // sqlite-jdbc loads a native library.
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    // -Pscreenshots=<dir> makes ScreenshotTest render the README screenshots into <dir>.
    providers.gradleProperty("screenshots").orNull?.let {
        systemProperty("cubetrace.screenshots", rootProject.file(it).absolutePath)
        outputs.upToDateWhen { false }
    }
}

compose.desktop {
    application {
        mainClass = "io.github.pdesous4.cubetrace.desktop.MainKt"
        jvmArgs += "--enable-native-access=ALL-UNNAMED"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            // The bundled runtime only has the JDK modules listed here. java.sql is needed by
            // SQLite; without it the installed app crashes on launch. Re-check with
            // ./gradlew :desktop:suggestRuntimeModules after adding dependencies.
            modules("java.instrument", "java.sql", "jdk.unsupported")
            packageName = "CubeTrace"
            packageVersion = "0.1.0"
            description = "Rubik's cube timer and stats"
            vendor = "Patrick De Sousa"
            licenseFile.set(rootProject.file("LICENSE"))
            windows {
                menu = true
                shortcut = true
                upgradeUuid = "8f3c2a61-4d7e-4b9a-9c1e-2a5b7d0e6f13"
            }
        }
    }
}
