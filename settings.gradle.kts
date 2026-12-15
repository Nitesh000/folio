pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "folio"

include(":app")
include(":llama")

// Codex is developed in its own repository (Nitesh000/Codex-for-folio). It is checked out as the `codex`
// submodule, or found next to this repository, and built from source so both can change together.
val codexDir =
    listOf(file("codex"), file("../codex-for-folio")).firstOrNull { File(it, "settings.gradle.kts").exists() }
        ?: error("Codex sources not found. Run `git submodule update --init` (or clone Codex-for-folio next to this repo).")
includeBuild(codexDir) {
    dependencySubstitution {
        substitute(module("io.github.nitesh000.codex:codex-core")).using(project(":codex-core"))
        substitute(module("io.github.nitesh000.codex:codex-epub")).using(project(":codex-epub"))
    }
}
