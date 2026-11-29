dependencies {

    api(project(":common"))

    // Oldest API we support; compiling against plain Spigot catches accidental use of Paper-only API.
    compileOnly("org.spigotmc:spigot-api:1.21.11-R0.2-SNAPSHOT")
    api("net.kyori:adventure-api:5.1.1")
    api("net.kyori:adventure-text-serializer-legacy:5.1.1")
}
