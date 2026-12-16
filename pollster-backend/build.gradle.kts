plugins {
    `java-library`
    `pollster-conventions`
}

dependencies {
    api(project(":pollster-api"))
    api(libs.mybatis)
    implementation(libs.mariadb.client)
    implementation(libs.plugin.infrastructure)

    testImplementation(libs.testcontainers.mariadb)
    testImplementation(libs.testcontainers.junit.jupiter)
}
