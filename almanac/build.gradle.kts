plugins {
    id("mc.plugin-conventions")
}

repositories {
    // Classic VaultAPI is only published on jitpack (same scoping as guild/market).
    maven("https://jitpack.io")
}

dependencies {
    // compileOnly isn't inherited by the test source set (same fix as guild/market/tweaks).
    testImplementation("io.papermc.paper:paper-api:26.2.build.+")

    // Master Breeder's title goes through Names' prefix API; Names is a softdepend, so not shaded.
    compileOnly(project(":names"))

    // Golden egg sales deposit through Vault (VaultUnlocked serves the classic API on the server).
    compileOnly("com.github.MilkBowl:VaultAPI:1.7.1") {
        exclude(group = "org.bukkit")
    }
    testImplementation("com.github.MilkBowl:VaultAPI:1.7.1") {
        exclude(group = "org.bukkit")
    }
}
