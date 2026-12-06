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

// Each build produces exactly two adjacent, directly usable installation files.
// The JAR is not wrapped in a second ZIP; the Minecraft resource pack stays zipped.
val stageResourcePack by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Stage exact owner v0.0.2 resource pack beside the plugin JAR"
    val sourcePack = layout.projectDirectory.file("release-assets/SlimeworksResourcepack.zip")
    val stageScript = layout.projectDirectory.file("scripts/stage_resource_pack.py")
    val stagedPack = layout.buildDirectory.file("libs/SlimeworksResourcepack.zip")
    inputs.files(sourcePack, stageScript)
    inputs.property("python", providers.gradleProperty("slimeworks.python").orElse("python"))
    outputs.file(stagedPack)
    commandLine(providers.gradleProperty("slimeworks.python").orElse("python").get(),
        stageScript.asFile.absolutePath, sourcePack.asFile.absolutePath,
        stagedPack.get().asFile.absolutePath)
}

// Whether invoked by `gradle jar`, `gradle build`, or `installationJar`,
// a successful production build makes both files available in build/libs.
tasks.jar {
    finalizedBy(stageResourcePack)
}
tasks.named("assemble") {
    dependsOn(stageResourcePack)
}
tasks.register("installationJar") {
    dependsOn(tasks.jar, stageResourcePack)
    doLast {
        val artifact = tasks.jar.get().archiveFile.get().asFile
        val pack = layout.buildDirectory.file("libs/SlimeworksResourcepack.zip").get().asFile
        check(artifact.name == "Slimeworks-${project.version}.jar")
        check(artifact.isFile && artifact.length() > 0)
        check(pack.isFile && pack.length() > 0) {
            "Missing required side-by-side SlimeworksResourcepack.zip"
        }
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
