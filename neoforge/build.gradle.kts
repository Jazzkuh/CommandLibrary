plugins {
    id("net.neoforged.moddev") version "2.0.149"
}

neoForge {
    version = "26.2.0.95"
}

dependencies {
    api(project(":common"))
    api("net.kyori:adventure-text-serializer-gson:5.2.0")

    jarJar(project(":common"))
    listOf("adventure-api", "adventure-key", "adventure-text-serializer-gson", "adventure-text-serializer-json",
            "adventure-text-serializer-commons").forEach { jarJar("net.kyori:$it:5.2.0") }
    jarJar("net.kyori:option:1.1.0")
}

tasks.jar {
    // A library that uses Minecraft classes but isn't a @Mod itself.
    manifest.attributes("FMLModType" to "GAMELIBRARY")
}
