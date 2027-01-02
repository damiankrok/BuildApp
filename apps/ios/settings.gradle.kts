// Google's mirror of Maven Central stands first: Central itself turns away a clean machine that asks for this much at once.
pluginManagement { repositories { maven("https://maven-central.storage-download.googleapis.com/maven2/"); google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { maven("https://maven-central.storage-download.googleapis.com/maven2/"); google(); mavenCentral() } }
rootProject.name = "BuildPlanIos"
include(":shared")
