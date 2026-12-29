plugins { kotlin("jvm"); application }
kotlin { jvmToolchain(17) }
dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    api("com.google.code.gson:gson:2.13.1")
    testImplementation(kotlin("test-junit5")); testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.10.1"); testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.10.1"); testImplementation("org.junit.jupiter:junit-jupiter-api:5.10.1")
}
application { mainClass.set("pl.licznik.core.ToolsKt") }
tasks.test { useJUnitPlatform(); testLogging.showStandardStreams = true; systemProperty("junit.jupiter.execution.parallel.enabled", "true"); systemProperty("junit.jupiter.execution.parallel.mode.default", "concurrent"); testLogging { events("passed", "failed"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } }
