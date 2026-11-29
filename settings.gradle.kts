pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "VidaSaludable"
// core: el "cerebro" compartido (Kotlin puro). app: Android. desktop: Windows.
include(":core", ":desktop")
// En la compilación de Windows no hace falta el SDK de Android.
if (System.getenv("SOLO_COMPUTADOR") == null) include(":app")
