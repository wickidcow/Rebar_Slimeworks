plugins { java }
group = "io.github.wickidcow"
version = "0.2.0-dev.1"
repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.xenondevs.xyz/releases")
}
dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.273-stable")
    // Compile against the exact release server jar, verified by scripts/fetch-rebar.sh.
    compileOnly(files(".upstream/rebar-0.46.1-26.3.jar"))
    compileOnly("xyz.xenondevs.invui:invui:2.5.1")
    compileOnly("org.jetbrains.kotlin:kotlin-stdlib:2.3.0")
    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
java { toolchain.languageVersion.set(JavaLanguageVersion.of(25)) }
tasks.test { useJUnitPlatform() }
tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("paper-plugin.yml") { expand("version" to project.version) }
}
tasks.jar {
    archiveFileName.set("Slimeworks_v0.2.0.jar")
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
    from("LICENSE") { into("META-INF") }
    from("NOTICE.md") { into("META-INF") }
}
