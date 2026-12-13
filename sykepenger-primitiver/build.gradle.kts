plugins {
    id("no.nav.sykepenger.gradle-plugins.kotlin")
}

dependencies {
    // bruker "api" sånn at avhengigheten blir kopiert ut til konsumenter av denne modulen
    api(project(":sykepenger-primitiver-dto"))

    implementation(libs.bundles.jackson)
    implementation(project(":sykepenger-etterlevelse-api"))
    testFixturesImplementation(libs.junit.jupiter.api)

    // delt testdatabase-oppsett: TestDatabase fra sp-libs, migrert med Flyway
    testFixturesImplementation(testFixtures(libs.sp.libs.postgres))
}
