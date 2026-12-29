@file:Suppress("PropertyName")

plugins {
    id("fabric-loom") version "1.14-SNAPSHOT"
    id("maven-publish")
}

version = project.property("mod_version") as String
group = project.property("maven_group") as String

base {
    archivesName.set(project.property("archives_base_name") as String)
}

loom {
    splitEnvironmentSourceSets()

    mods {
        create("emumod") {
            sourceSet(sourceSets["main"])
            sourceSet(sourceSets["client"])
        }
    }
}

repositories {
    maven {
        name = "Shedaniel"
        url = uri("https://maven.shedaniel.me/" )
    }
    maven {
        name= "Terraformers"
        url = uri("https://maven.terraformersmc.com/")
    }
}

val minecraft_version: String by project
val yarn_mappings: String by project
val loader_version: String by project

val fabric_version: String by project
val modmenu_version: String by project
val cloth_config_version: String by project

fabricApi {
    configureDataGeneration {
        client = true
    }
}

dependencies {
    minecraft("com.mojang:minecraft:${minecraft_version}")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:${loader_version}")

    modImplementation("net.fabricmc.fabric-api:fabric-api:${fabric_version}")
    modImplementation("com.terraformersmc:modmenu:${modmenu_version}")
    modApi("me.shedaniel.cloth:cloth-config-fabric:${cloth_config_version}") {
        exclude("net.fabricmc.fabric-api")
    }
}

tasks.processResources {
    inputs.property("version", project.version)
    inputs.property("minecraft_version", minecraft_version)
    inputs.property("loader_version", loader_version)
    filteringCharset = "UTF-8"

    filesMatching("fabric.mod.json") {
        expand(
            mapOf(
                "version" to project.version,
                "minecraft_version" to minecraft_version,
                "loader_version" to loader_version
            )
        )
    }
}

val targetJavaVersion = 25
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    if (targetJavaVersion >= 10 || JavaVersion.current().isJava10Compatible) {
        options.release.set(targetJavaVersion)
    }
}

java {
    val javaVersion = JavaVersion.toVersion(targetJavaVersion)
    if (JavaVersion.current() < javaVersion) {
        toolchain.languageVersion.set(JavaLanguageVersion.of(targetJavaVersion))
    }
    withSourcesJar()
}

tasks.jar {
    from("LICENSE") {
        rename { "${it}_${project.property("archives_base_name")}" }
    }
    from(fileTree("run/retroGamingRequired") {
        include("**/*bridge.*")
        include("**/*retro-core*")
    }) {
        into("lib")
    }
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
}

val buildCore by tasks.registering(Exec::class) {
    description = "Build all native libs"
    workingDir("core")
    commandLine("cargo", "build", "-p", "retro-bridge", "-p", "retro-core")
}

val copyCore by tasks.registering(Copy::class) {
    description = "Copies native libs for runs and builds"
    dependsOn(buildCore)
    from("core/target/debug") {
        include("libretro_bridge.so", "libretro_bridge.dylib", "retro_bridge.dll", "retro-core", "retro-core.exe")
        rename("retro_bridge", "bridge")
    }
    into("run/retroGamingRequired")
}

tasks.processResources {
    dependsOn(copyCore)
}
