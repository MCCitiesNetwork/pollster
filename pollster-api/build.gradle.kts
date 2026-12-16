plugins {
    `java-library`
    `pollster-conventions`
}

dependencies {
    // Only the Bukkit events in api.event touch the server API.
    compileOnly(libs.paper.api)
    testImplementation(libs.paper.api)
}
