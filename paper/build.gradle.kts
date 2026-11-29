dependencies {
    api(project(":common"))
    // Reuses the Bukkit Player/World/GameMode resolvers.
    api(project(":spigot"))

    compileOnly("io.papermc.paper:paper-api:26.1.2.build.74-stable")
}
