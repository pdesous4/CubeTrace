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
    // -Pf2lPlain=<file> makes GenerateCaseAlgsTest write rotation-free F2L algs for every slot to <file>.
    providers.gradleProperty("f2lPlain").orNull?.let {
        systemProperty("cubetrace.f2lPlain", rootProject.file(it).absolutePath)
        maxHeapSize = "3g"
        testLogging.showStandardStreams = true
        outputs.upToDateWhen { false }
    }
    // -Pf2lSetups=<file> makes GenerateCaseAlgsTest write short setups for the F2L cases to <file>.
    providers.gradleProperty("f2lSetups").orNull?.let {
        systemProperty("cubetrace.f2lSetups", rootProject.file(it).absolutePath)
        testLogging.showStandardStreams = true
        outputs.upToDateWhen { false }
    }
}
