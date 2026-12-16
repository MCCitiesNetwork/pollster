pluginManagement {
    repositories {
        gradlePluginPortal()
        // The MCCitiesNetwork plugwright fork, whose bots speak Minecraft 26.3.
        // Only that group is looked up here; every other plugin comes from the portal.
        maven {
            name = "minecraftcitiesnetwork-snapshots"
            url = uri("https://maven.minecraftcitiesnetwork.com/snapshots")
            content {
                includeGroupByRegex("com\\.minecraftcitiesnetwork(\\..*)?")
            }
        }
    }
}

rootProject.name = "pollster"

include("pollster-api")
include("pollster-backend")
include("pollster-paper")
