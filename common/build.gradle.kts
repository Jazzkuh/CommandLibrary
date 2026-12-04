dependencies {

    compileOnly("net.kyori:adventure-api:5.1.1")
    // Provided at runtime by Paper, Velocity, Fabric and NeoForge; never shade it.
    compileOnly("com.mojang:brigadier:1.3.10")
    testImplementation("com.mojang:brigadier:1.3.10")
}
