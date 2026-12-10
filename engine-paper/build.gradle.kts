plugins {
    id("aaengine.paper-plugin")
}

dependencies {
    implementation(project(":engine-core"))
    implementation(project(":engine-items"))
    implementation(project(":engine-pack"))
}

// Tests : serveur simulé MockBukkit (composants de données, PDC, événements).
dependencies {
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}
