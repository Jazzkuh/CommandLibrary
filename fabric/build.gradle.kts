plugins {
    id("net.fabricmc.fabric-loom") version "1.19.7"
}

dependencies {
    minecraft("com.mojang:minecraft:26.2")
    implementation("net.fabricmc:fabric-loader:0.20.1")
    implementation("net.fabricmc.fabric-api:fabric-api:0.161.1+26.2")

    api(project(":common"))
    api("net.kyori:adventure-text-serializer-gson:5.2.0")
    api("me.lucko:fabric-permissions-api:0.7.2")

    include(project(":common"))
    include("me.lucko:fabric-permissions-api:0.7.2")
    listOf("adventure-api", "adventure-key", "adventure-text-serializer-gson", "adventure-text-serializer-json",
            "adventure-text-serializer-commons").forEach { include("net.kyori:$it:5.2.0") }
    include("net.kyori:option:1.1.0")
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") { expand("version" to project.version) }
}
