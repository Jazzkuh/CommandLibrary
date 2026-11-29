plugins {
    id("net.neoforged.moddev") version "2.0.148"
}

neoForge {
    version = "26.1.2.115"
}

dependencies {
    api(project(":common"))
    api("net.kyori:adventure-text-serializer-gson:5.1.1")

    // Jar-in-jar: users only depend on this artifact. Gson ships with Minecraft.
    jarJar(project(":common"))
    listOf("adventure-api", "adventure-key", "adventure-text-serializer-gson", "adventure-text-serializer-json",
            "adventure-text-serializer-commons").forEach { jarJar("net.kyori:$it:5.1.1") }
    jarJar("net.kyori:option:1.1.0")
}

tasks.jar {
    // A library that uses Minecraft classes but isn't a @Mod itself.
    manifest.attributes("FMLModType" to "GAMELIBRARY")
}
