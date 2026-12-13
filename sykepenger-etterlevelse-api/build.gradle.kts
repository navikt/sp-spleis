plugins {
    id("no.nav.sykepenger.gradle-plugins.kotlin")
}

dependencies {
    testImplementation(testFixtures(project(":sykepenger-primitiver")))
}
