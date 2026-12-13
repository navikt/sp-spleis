plugins {
    id("no.nav.sykepenger.gradle-plugins.kotlin")
}

dependencies {
    // bruker "api" sånn at avhengigheten blir kopiert ut til konsumenter av denne modulen
    api(project(":sykepenger-primitiver"))
    api(project(":sykepenger-økonomi-dto"))

    testImplementation(testFixtures(project(":sykepenger-primitiver")))
}
