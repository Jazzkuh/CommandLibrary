plugins {
    id("net.fabricmc.fabric-loom") version "1.18.3"
}

dependencies {
    minecraft("com.mojang:minecraft:26.1.2")
    implementation("net.fabricmc:fabric-loader:0.19.5")
    implementation("net.fabricmc.fabric-api:fabric-api:0.155.3+26.1.2")

    api(project(":common"))
    api("net.kyori:adventure-text-serializer-gson:5.1.1")
    api("me.lucko:fabric-permissions-api:0.7.0")

    // Jar-in-jar: users only depend on this artifact. Gson ships with Minecraft.
    include(project(":common"))
    include("me.lucko:fabric-permissions-api:0.7.0")
    listOf("adventure-api", "adventure-key", "adventure-text-serializer-gson", "adventure-text-serializer-json",
            "adventure-text-serializer-commons").forEach { include("net.kyori:$it:5.1.1") }
    include("net.kyori:option:1.1.0")
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") { expand("version" to project.version) }
}
