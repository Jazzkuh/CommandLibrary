pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        maven("https://maven.neoforged.net/releases")
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "CommandLibrary"

include("common", "spigot", "paper", "velocity", "bungee", "minestom", "jda", "fabric", "neoforge")

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://libraries.minecraft.net")
        maven("https://hub.spigotmc.org/nexus/content/repositories/snapshots/")
        maven("https://repo.papermc.io/repository/maven-public/")
        maven("https://maven.fabricmc.net/")
        maven("https://maven.neoforged.net/releases")
        maven("https://jitpack.io")
        maven("https://repo.velocitypowered.com/snapshots/")
    }
}
