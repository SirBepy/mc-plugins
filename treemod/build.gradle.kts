// The Classes talent-tree screen for Claude SMP modpack players (client only). Not a Paper plugin,
// so it skips mc.plugin-conventions. 26.x ships unobfuscated: the non-remapping Loom id, plain
// `implementation`, no mappings.
plugins {
    id("net.fabricmc.fabric-loom") version "1.18.4"
}

version = "1.1.1"

base {
    archivesName = "classes-tree"
}

// Pinned to what the modpack ships (client/README.md), so the jar runs in it unchanged.
val fabricApiVersion = "0.161.0+26.3"

dependencies {
    minecraft("com.mojang:minecraft:26.3")
    implementation("net.fabricmc:fabric-loader:0.19.5")
    implementation(fabricApi.module("fabric-networking-api-v1", fabricApiVersion))
    implementation(fabricApi.module("fabric-key-mapping-api-v1", fabricApiVersion))
    implementation(fabricApi.module("fabric-lifecycle-events-v1", fabricApiVersion))
    // The Spirit Requests HUD overlay (QuestHudOverlay/HaruQuestMod): an always-on panel, not a Screen.
    implementation(fabricApi.module("fabric-rendering-v1", fabricApiVersion))

    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
    }
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 25
}

// The modpack version this jar ships in, stamped by client/mrpack/build.py (-PpackVersion=...). "dev"
// (any other build) reads as "not in a modpack", so the server tells that player nothing.
val packVersion = providers.gradleProperty("packVersion").orElse("dev")

tasks.processResources {
    val version = project.version
    val pack = packVersion.get()
    inputs.property("version", version)
    inputs.property("packVersion", pack)
    filesMatching("fabric.mod.json") {
        expand("version" to version)
    }
    filesMatching("pack-version.txt") {
        expand("packVersion" to pack)
    }
}
