import java.security.MessageDigest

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
    description = "Stage the reviewed IE2 expansion when supplied; otherwise exact owner v0.0.2"
    val sourcePack = layout.projectDirectory.file("release-assets/SlimeworksResourcepack.zip")
    val explicitIe2 = providers.gradleProperty("slimeworks.ie2Pack")
    val ie2Pack = project.file(explicitIe2.orElse("release-assets/SlimeworksResourcepack-IE2.zip").get())
    val stagedPack = layout.buildDirectory.file("libs/SlimeworksResourcepack.zip")
    inputs.files(sourcePack, "scripts/stage_resource_pack.py", "scripts/stage_ie2_pack.py",
        "scripts/stage_installation_pack.py", "scripts/verify_resource_pack.py", ie2Pack,
        layout.projectDirectory.file("release-assets/SlimeworksResourcepack-Addon-Expansion.zip"))
    inputs.property("ie2Path", ie2Pack.absolutePath)
    inputs.property("requireIe2", explicitIe2.isPresent)
    inputs.property("python", providers.gradleProperty("slimeworks.python").orElse("python"))
    outputs.file(stagedPack)
    val command = mutableListOf(providers.gradleProperty("slimeworks.python").orElse("python").get(),
        "scripts/stage_installation_pack.py", sourcePack.asFile.absolutePath,
        ie2Pack.absolutePath, stagedPack.get().asFile.absolutePath)
    if (explicitIe2.isPresent) command.add("--require-ie2")
    commandLine(command)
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


// Separate test-server distribution. The standard build/libs pair is unchanged.
val previewDirectory = layout.buildDirectory.dir("rainbow-preview")
val previewPack = previewDirectory.map { it.file("SlimeworksResourcepack.zip") }
val previewDigest = layout.buildDirectory.file("rainbow-preview-metadata/rainbow-preview.sha256")
val stageRainbowPreviewPack by tasks.registering(Exec::class) {
    group = "distribution"
    dependsOn(stageResourcePack)
    val basePack = layout.buildDirectory.file("libs/SlimeworksResourcepack.zip")
    inputs.file(basePack)
    inputs.files("scripts/build_rainbow_shape_pack.py", "scripts/generate_rainbow_shape_models.py",
        "scripts/verify_resource_pack.py", "scripts/stage_resource_pack.py",
        "scripts/stage_ie2_pack.py", "src/nativeTest/resources/rainbow-shape-states.csv")
    inputs.property("python", providers.gradleProperty("slimeworks.python").orElse("python"))
    outputs.files(previewPack, previewDigest)
    commandLine(providers.gradleProperty("slimeworks.python").orElse("python").get(),
        "scripts/build_rainbow_shape_pack.py", basePack.get().asFile.absolutePath,
        previewPack.get().asFile.absolutePath)
    doFirst {
        previewPack.get().asFile.delete()
        previewDigest.get().asFile.delete()
    }
    doLast {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(previewPack.get().asFile.readBytes())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val file = previewDigest.get().asFile
        file.parentFile.mkdirs()
        file.writeText(digest + "\n")
    }
}
val rainbowPreviewJar by tasks.registering(Jar::class) {
    group = "distribution"
    dependsOn(tasks.named("classes"), stageRainbowPreviewPack)
    archiveFileName = "Slimeworks-${project.version}-rainbow-preview.jar"
    destinationDirectory = previewDirectory
    duplicatesStrategy = DuplicatesStrategy.FAIL
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
    from(sourceSets.main.get().output)
    from(previewDigest) { into("META-INF/slimeworks") }
    from("LICENSE") { into("META-INF") }
    from("COPYRIGHT.md") { into("META-INF") }
}
tasks.register("rainbowPreviewDistribution") {
    dependsOn(rainbowPreviewJar, stageRainbowPreviewPack)
    doLast {
        val names = previewDirectory.get().asFile.listFiles()?.filter { it.isFile }?.map { it.name }?.toSet()
        check(names == setOf("Slimeworks-${project.version}-rainbow-preview.jar", "SlimeworksResourcepack.zip")) {
            "Expected exactly two preview installation files"
        }
    }
}


// Compatibility alias. The canonical output remains the two files in build/libs.
tasks.register("ie2AssetDistribution") {
    group = "distribution"
    description = "Build the standard pair with the reviewed IE2 resource pack"
    dependsOn("installationJar")
    doLast {
        val pack = layout.buildDirectory.file("libs/SlimeworksResourcepack.zip").get().asFile
        val digest = MessageDigest.getInstance("SHA-256").digest(pack.readBytes())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        check(digest in setOf("1e24de8194bb3f4c06678e08fa1c415dbcb65c6b24f716910c3490beb5645be7",
            "beb721d5b8072c9bdf69a67ec1b33cdf26183ca437c2c4f6b23583bba0b317ec")) {
            "IE2 input missing; supply -Pslimeworks.ie2Pack or place the reviewed ZIP in release-assets"
        }
    }
}
