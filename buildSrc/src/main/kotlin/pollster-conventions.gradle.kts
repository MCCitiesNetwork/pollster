plugins {
    java
}

group = "com.minecraftcitiesnetwork"

// The release workflow passes -PreleaseVersion=<tag without its leading v>, so the
// git tag is the single source of truth for a published build.
//
// Deliberately not named "version": Gradle already defines a project property by that
// name, so -Pversion behaves differently depending on whether a build script assigns
// it. A distinct name has no such ambiguity.
version = (findProperty("releaseVersion") ?: "1.0.0-SNAPSHOT").toString()

val targetJavaVersion = 25

java.toolchain.languageVersion.set(JavaLanguageVersion.of(targetJavaVersion))

repositories {
    mavenLocal()
    mavenCentral()
    maven {
        name = "papermc-repo"
        url = uri("https://repo.papermc.io/repository/maven-public/")
    }
    maven {
        name = "minecraftcitiesnetwork-releases"
        url = uri("https://maven.minecraftcitiesnetwork.com/releases")
    }
    maven {
        name = "minecraftcitiesnetwork-snapshots"
        url = uri("https://maven.minecraftcitiesnetwork.com/snapshots")
    }
}

// A precompiled script plugin has no type-safe `libs` accessor, so it looks the catalog up by name.
val libs = the<VersionCatalogsExtension>().named("libs")

dependencies {
    compileOnly(libs.findLibrary("jetbrains-annotations").get())
    testCompileOnly(libs.findLibrary("jetbrains-annotations").get())
    testImplementation(platform(libs.findLibrary("junit-bom").get()))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks {
    test {
        useJUnitPlatform()
    }

    withType(JavaCompile::class) {
        options.release.set(targetJavaVersion)
        options.encoding = "UTF-8"
        options.isFork = true
        options.isDeprecation = true
    }
}
