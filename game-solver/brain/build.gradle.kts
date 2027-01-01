plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(project(":core"))
    api(project(":vision"))
    testImplementation(kotlin("test"))
}

tasks.test {
    jvmArgs("-Djava.awt.headless=true", "-Dfile.encoding=UTF-8")
    testLogging {
        showStandardStreams = true
        events("passed", "skipped", "failed")
    }
}
