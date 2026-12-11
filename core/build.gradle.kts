plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(25)
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)
    implementation(libs.tnoodle.scrambles)
    implementation(libs.tnoodle.min2phase) // Kociemba two-phase solver (cs.min2phase), already a runtime dependency of TNoodle
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // -PcaseAlgs=<file> makes GenerateCaseAlgsTest search algs for every case and write them to <file>.
    providers.gradleProperty("caseAlgs").orNull?.let {
        systemProperty("cubetrace.caseAlgs", rootProject.file(it).absolutePath)
        maxHeapSize = "3g"
        testLogging.showStandardStreams = true
        outputs.upToDateWhen { false }
    }
}
