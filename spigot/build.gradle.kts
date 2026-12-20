dependencies {

    api(project(":common"))

    compileOnly("org.spigotmc:spigot-api:26.2-R0.1-SNAPSHOT")
    testImplementation("org.spigotmc:spigot-api:26.2-R0.1-SNAPSHOT")
    api("net.kyori:adventure-api:5.2.0")
    api("net.kyori:adventure-text-serializer-legacy:5.2.0")
}
