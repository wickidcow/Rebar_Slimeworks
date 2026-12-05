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
    compileOnly("io.papermc.paper:paper-api:${providers.gradleProperty("minecraft.version").get()}-R0.1-SNAPSHOT")
    compileOnly("io.github.pylonmc:rebar:${providers.gradleProperty("rebar.version").get()}")
    // Rebar exposes InvUI guide pages; the runtime library belongs to Rebar.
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
}

tasks.register("installationJar") {
    dependsOn(tasks.jar)
    doLast {
        val artifact = tasks.jar.get().archiveFile.get().asFile
        check(artifact.name == "Slimeworks-${project.version}.jar")
        check(artifact.isFile && artifact.length() > 0)
    }
}
