dependencies {
    api(project(":common"))

    compileOnly("net.minestom:minestom:2026.12.17a-26.4.1")
    compileOnly("net.kyori:adventure-api:5.2.0")
    compileOnly("org.slf4j:slf4j-api:2.0.20")
    api("org.jline:jline:4.7.1")
    api("org.tinylog:tinylog-api:2.8.1")
    api("org.tinylog:tinylog-impl:2.8.1")

    testImplementation("net.minestom:minestom:2026.12.17a-26.4.1")
    testImplementation("net.minestom:testing:2026.12.17a-26.4.1")
}

tasks.test {
    systemProperty("minestom.inside-test", "true")
}
