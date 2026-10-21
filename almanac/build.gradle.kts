plugins {
    id("mc.plugin-conventions")
}

dependencies {
    // compileOnly isn't inherited by the test source set (same fix as guild/market/tweaks).
    testImplementation("io.papermc.paper:paper-api:26.2.build.+")
}
