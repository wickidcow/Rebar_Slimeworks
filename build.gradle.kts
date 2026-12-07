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
        "src/nativeTest/resources/rainbow-shape-states.csv")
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


// Optional local IE2 artwork distribution. The binary candidate is supplied
// explicitly; the ordinary and Rainbow preview pipelines remain unchanged
// until the approved expanded ZIP is committed and its consumers updated.
val ie2AssetDirectory = layout.buildDirectory.dir("ie2-assets")
val ie2AssetPack = ie2AssetDirectory.map { it.file("SlimeworksResourcepack.zip") }
val ie2InputPack = providers.gradleProperty("slimeworks.ie2Pack")
    .orElse("release-assets/SlimeworksResourcepack-IE2.zip")
val stageIe2AssetPack by tasks.registering(Exec::class) {
    group = "distribution"
    dependsOn(stageResourcePack)
    val base = layout.buildDirectory.file("libs/SlimeworksResourcepack.zip")
    inputs.file(base)
    inputs.file(ie2InputPack.map { project.file(it) })
    inputs.file("scripts/stage_ie2_pack.py")
    outputs.file(ie2AssetPack)
    commandLine(providers.gradleProperty("slimeworks.python").orElse("python").get(),
        "scripts/stage_ie2_pack.py", base.get().asFile.absolutePath,
        project.file(ie2InputPack.get()).absolutePath, ie2AssetPack.get().asFile.absolutePath)
}
tasks.register<Copy>("ie2AssetDistribution") {
    group = "distribution"
    description = "Package the standard JAR and exact reviewed IE2 artwork ZIP"
    dependsOn(tasks.jar, stageIe2AssetPack)
    from(tasks.jar.flatMap { it.archiveFile })
    into(ie2AssetDirectory)
}
