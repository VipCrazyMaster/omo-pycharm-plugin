plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.1.20"
    id("org.jetbrains.intellij.platform") version "2.10.2"
}

group = "dev.omo"
version = "0.2.3"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        pycharm("2026.3.1")
        bundledPlugin("org.jetbrains.plugins.terminal")
    }

    testImplementation("junit:junit:4.13.2")
}

intellijPlatform {
    pluginConfiguration {
        name = "OMO Standalone"
        version = project.version.toString()

        ideaVersion {
            sinceBuild = "263"
            untilBuild = "263.*"
        }

        vendor {
            name = "OMO"
            url = "https://github.com/code-yeongyu/oh-my-openagent"
        }

        description = """
            <b>OMO Standalone for PyCharm</b><br/>
            Launches the OMO standalone TUI in a terminal editor tab at the project root.
        """.trimIndent()
    }

    buildSearchableOptions = false

    pluginVerification {
        freeArgs = listOf("-mute", "TemplateWordInPluginId")
        ides {
            create(
                org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.PyCharm,
                "2026.3.1"
            )
        }
    }
}

tasks {
    withType<JavaCompile> {
        sourceCompatibility = "17"
        targetCompatibility = "17"
    }

    test {
        useJUnit()
        testLogging {
            events("passed", "skipped", "failed")
            showStandardStreams = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        // PyCharm 2026.3.1 ships Kotlin 2.4 metadata; keep the mandated Kotlin 2.1.20
        // compiler and opt out of the metadata-version gate. The plugin only uses
        // long-stable platform APIs, and the platform supplies Kotlin stdlib at runtime.
        freeCompilerArgs.add("-Xskip-metadata-version-check")
    }
}
