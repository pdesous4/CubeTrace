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
    // Camera for split photos. Natives for Windows only for now; add a classifier per OS when macOS/Linux builds come.
    implementation(libs.bytedeco.opencv)
    for (lib in listOf(libs.bytedeco.javacpp, libs.bytedeco.opencv, libs.bytedeco.openblas)) {
        runtimeOnly(variantOf(lib) { classifier("windows-x86_64") })
    }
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
    // -Plogos makes the local LogoSheetTest (not in git) render logo drafts into docs/Logos.
    if (providers.gradleProperty("logos").isPresent) {
        systemProperty("cubetrace.logos", "true")
        outputs.upToDateWhen { false }
    }
    // -Pcamera[=N|natives] makes CameraCheckTest open camera N (or just load OpenCV) and report.
    if (providers.gradleProperty("camera").isPresent) {
        systemProperty("cubetrace.camera", providers.gradleProperty("camera").get())
        outputs.upToDateWhen { false }
    }
    // -Pmic makes MicCheckTest record 5 s from the microphone and report levels and claps heard.
    if (providers.gradleProperty("mic").isPresent) {
        systemProperty("cubetrace.mic", providers.gradleProperty("mic").get())
        outputs.upToDateWhen { false }
    }
    // -Picons=<dir> makes IconTest render the app icon (.ico and .png) into <dir>.
    providers.gradleProperty("icons").orNull?.let {
        systemProperty("cubetrace.icons", rootProject.file(it).absolutePath)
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
            // SQLite; without it the installed app crashes on launch. java.management is for JavaCPP
            // (the camera's OpenCV bindings). Re-check with
            // ./gradlew :desktop:suggestRuntimeModules after adding dependencies.
            modules("java.instrument", "java.management", "java.sql", "jdk.unsupported")
            packageName = "CubeTrace"
            // The release workflow passes -PappVersion from the v* tag (MSI needs MAJOR.MINOR.BUILD).
            packageVersion = providers.gradleProperty("appVersion").getOrElse("0.1.0")
            description = "Rubik's cube timer and stats"
            vendor = "Patrick De Sousa"
            licenseFile.set(rootProject.file("LICENSE"))
            windows {
                menu = true
                shortcut = true
                upgradeUuid = "8f3c2a61-4d7e-4b9a-9c1e-2a5b7d0e6f13"
                // Rendered from ui/AppIcon.kt: ./gradlew :desktop:test --tests '*IconTest' -Picons=desktop/icons
                iconFile.set(project.file("icons/cubetrace.ico"))
            }
        }
    }
}
