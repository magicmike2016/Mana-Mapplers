rootProject.name = "Mazoteca"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google()
        maven("https://repo1.maven.org/maven2")
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        maven("https://repo1.maven.org/maven2")
    }
}

// core: lo que todos usan. feature: cada parte de la app; no se conocen entre sí. composeApp: las une y arma la app.
include(":core:data", ":core:design")
include(":feature:scanner", ":feature:life", ":feature:cards")
include(":composeApp")
