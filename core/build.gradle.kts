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
    // -PspeedcubeAlgs=<file> makes ImportSpeedcubeAlgsTest write CaseAlgs.kt and F2lSlotAlgs.kt from the speedcube.quest export.
    providers.gradleProperty("speedcubeAlgs").orNull?.let {
        systemProperty("cubetrace.speedcubeAlgs", rootProject.file(it).absolutePath)
        testLogging.showStandardStreams = true
        outputs.upToDateWhen { false }
    }
    // -PspeedcubeF2l=<file> is the speedcube.quest export with the basic F2L cases (speedcube_f2l_full.json).
    providers.gradleProperty("speedcubeF2l").orNull?.let {
        systemProperty("cubetrace.speedcubeF2l", rootProject.file(it).absolutePath)
    }
    // -Pf2lSetups=<file> makes GenerateCaseAlgsTest write short setups for the F2L cases to <file>.
    providers.gradleProperty("f2lSetups").orNull?.let {
        systemProperty("cubetrace.f2lSetups", rootProject.file(it).absolutePath)
        testLogging.showStandardStreams = true
        outputs.upToDateWhen { false }
    }
}
