import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

plugins {
    java
    id("com.gradleup.shadow") version "8.3.6"
}

group = "id.gukgukcraft.ggfish"
version = "0.1.0-SNAPSHOT"
description = "Realistic tactical custom fishing plugin for GukGukCraft Frontier Map (Java & Bedrock)."

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

repositories {
    mavenCentral()
    maven("https://repo.purpurmc.org/snapshots")
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.opencollab.dev/main/")
    maven("https://maven.devs.beer/")
}

dependencies {
    // Target Server API (Purpur 1.21.11)
    compileOnly("org.purpurmc.purpur:purpur-api:1.21.11-R0.1-SNAPSHOT")

    // Core Shaded Libraries
    implementation("com.zaxxer:HikariCP:6.2.1")
    implementation("com.mysql:mysql-connector-j:8.4.0")
    implementation("dev.dejvokep:boosted-yaml:1.3.7")
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(21)
    }

    processResources {
        val props = mapOf(
            "version" to project.version,
            "description" to (project.description ?: "")
        )
        inputs.properties(props)
        filteringCharset = "UTF-8"
        filesMatching("paper-plugin.yml") {
            expand(props)
        }
    }

    named<ShadowJar>("shadowJar") {
        archiveBaseName.set("GGFish")
        archiveClassifier.set("")
        mergeServiceFiles()

        relocate("com.zaxxer.hikari", "id.gukgukcraft.ggfish.libs.hikari")
        relocate("com.mysql", "id.gukgukcraft.ggfish.libs.mysql")
        relocate("dev.dejvokep.boostedyaml", "id.gukgukcraft.ggfish.libs.boostedyaml")
    }

    build {
        dependsOn(shadowJar)
    }
}
