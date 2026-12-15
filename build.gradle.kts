plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.spotless)
}

spotless {
    kotlin {
        target("app/src/**/*.kt", "llama/src/**/*.kt")
        ktlint(libs.versions.ktlint.get()).editorConfigOverride(mapOf("max_line_length" to 140))
    }
    kotlinGradle {
        target("*.gradle.kts", "app/*.gradle.kts", "llama/*.gradle.kts")
        ktlint(libs.versions.ktlint.get())
    }
}
