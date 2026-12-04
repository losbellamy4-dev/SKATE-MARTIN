// Pure Kotlin/JVM module: sensor fusion, calibration, trick recognition, scoring,
// game rules and simulation. No Android dependency => fast unit tests on the JVM.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit:2.0.21")
}

tasks.test {
    useJUnit()
    testLogging { events("failed"); showStandardStreams = false; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

// Replays recorded sensor traces through the engine (docs/TRACES.md):
//   ./gradlew :engine:replayTraces -Ptraces=carpeta_o_fichero.csv [-Pdetector=flipMinDeg=50,startRate=3.5] [-Pdifficulty=0.9]
//   ./gradlew :engine:replayTraces -PwriteSample=docs/traces/ejemplo-simulado.csv
//   ./gradlew :engine:replayTraces        (no -Ptraces: replays the bundled samples in docs/traces)
// Relative paths are resolved from the repository root. Several paths: separate them with the
// platform path separator (':' on Linux/macOS, ';' on Windows).
tasks.register<JavaExec>("replayTraces") {
    group = "verification"
    description = "Reproduce trazas de sensores (CSV) por el motor y muestra lo que reconoce."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.skatemartin.engine.trace.TraceReplayCliKt")
    workingDir = rootProject.projectDir
    jvmArgs("-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8")
    val traces = providers.gradleProperty("traces")
    val detector = providers.gradleProperty("detector")
    val difficulty = providers.gradleProperty("difficulty")
    val sample = providers.gradleProperty("writeSample")
    argumentProviders.add(CommandLineArgumentProvider {
        buildList {
            sample.orNull?.let { add("--write-sample"); add(it) }
            detector.orNull?.let { add("--detector"); add(it) }
            difficulty.orNull?.let { add("--difficulty"); add(it) }
            val paths = traces.orNull?.split(File.pathSeparatorChar)?.filter { it.isNotBlank() }.orEmpty()
            // Without -Ptraces (and not writing the sample) replay the bundled samples: a quick check that
            // the Kotlin and web writers/readers still agree.
            addAll(if (paths.isEmpty() && !sample.isPresent) listOf("docs/traces") else paths)
        }
    })
}
