plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
}

// The repo-root LICENSE and THIRD_PARTY_NOTICES.md ship inside both apps as
// Java resources (read by dev.megh.core.legal.Legal), so the in-app licenses
// screen always matches the files in the repo.
// RepoConsistencyTest reads files across the repo (the sign-in page, privacy
// policy, notices, any file a secret could leak into), which Gradle can't see
// as inputs: always run, rather than skip as "up to date" and pass by default.
tasks.test {
    outputs.upToDateWhen { false }
}

tasks.processResources {
    from(rootProject.files("LICENSE", "THIRD_PARTY_NOTICES.md", "branding/fonts/OFL.txt", "branding/fonts/Inter-OFL.txt")) {
        into("dev/megh/legal")
    }
}
