plugins {
    java
}

group = "com.wickidcow.slimeworks"
version = providers.gradleProperty("slimeworks.version").get()

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://jitpack.io")
    maven("https://repo.xenondevs.xyz/releases")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:${providers.gradleProperty("paper-api.version").get()}")
    compileOnly("io.github.pylonmc:rebar:${providers.gradleProperty("rebar.version").get()}")
    compileOnly("xyz.xenondevs.invui:invui:${providers.gradleProperty("invui.version").get()}")
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 25
    options.compilerArgs.add("-Xlint:deprecation")
}

tasks.test {
    useJUnitPlatform()
}

tasks.jar {
    archiveFileName = "Slimeworks-${project.version}.jar"
    duplicatesStrategy = DuplicatesStrategy.FAIL
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
    from("LICENSE") { into("META-INF") }
    from("COPYRIGHT.md") { into("META-INF") }
}

tasks.register("installationJar") {
    dependsOn(tasks.jar)
    doLast {
        val artifact = tasks.jar.get().archiveFile.get().asFile
        check(artifact.name == "Slimeworks-${project.version}.jar")
        check(artifact.isFile && artifact.length() > 0)
    }
}

// A separate, CI-only plugin exercises the production transaction against
// real Paper dispenser inventories. Never package it into the installation JAR.
val nativeTest by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output + configurations.compileClasspath.get()
}
tasks.register<Jar>("nativeTestJar") {
    dependsOn(tasks.named(nativeTest.classesTaskName))
    archiveFileName = "SlimeworksNativeChecks.jar"
    destinationDirectory = layout.buildDirectory.dir("native-test")
    from(nativeTest.output)
}
