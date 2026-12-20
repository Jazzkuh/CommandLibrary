allprojects {
    group = providers.gradleProperty("group").getOrElse("com.jazzkuh.commandlib")
    version = providers.gradleProperty("version").getOrElse("2.1.0")
}

subprojects {
    apply(plugin = "java-library")
    apply(plugin = "maven-publish")

    configure<JavaPluginExtension> {
        toolchain {
            languageVersion = JavaLanguageVersion.of(25)
        }
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        if (project.name in setOf("common", "bungee", "spigot", "paper")) {
            options.release.set(21)
        }
        options.compilerArgs.add("-parameters")
    }

    dependencies {
        "compileOnly"("org.projectlombok:lombok:1.18.48")
        "annotationProcessor"("org.projectlombok:lombok:1.18.48")
        "api"("org.jetbrains:annotations:26.1.0")
        "testImplementation"(platform("org.junit:junit-bom:6.1.3"))
        "testImplementation"("org.junit.jupiter:junit-jupiter")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }

    configure<PublishingExtension> {
        publications {
            create<MavenPublication>("maven") {
                from(components["java"])
            }
        }

        repositories {
            maven {
                name = "deepsite"
                url = uri(
                    if (version.toString().endsWith("SNAPSHOT"))
                        "https://maven.deepsite.gg/snapshots"
                    else
                        "https://maven.deepsite.gg/releases"
                )
                credentials {
                    username = System.getenv("DEEPSITE_MAVEN_NAME")
                        ?: project.findProperty("deepsiteUsername") as String?
                    password = System.getenv("DEEPSITE_MAVEN_SECRET")
                        ?: project.findProperty("deepsitePassword") as String?
                }
                authentication {
                    create<BasicAuthentication>("basic")
                }
            }
        }
    }
}
