dependencies {
    api(project(":common"))

    compileOnly("net.md-5:bungeecord-api:1.21-R0.3")
    compileOnly("com.mojang:brigadier:1.3.10")
    api("net.kyori:adventure-api:5.2.0")
    api("net.kyori:adventure-text-serializer-legacy:5.2.0")

    testImplementation("net.md-5:bungeecord-api:1.21-R0.3")
    testImplementation("com.mojang:brigadier:1.3.10")
}
