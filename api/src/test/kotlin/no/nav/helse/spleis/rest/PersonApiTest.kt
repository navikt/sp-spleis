package no.nav.helse.spleis.rest

import com.github.navikt.tbd_libs.naisful.test.TestContext
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.withCharset
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import no.nav.helse.Alder.Companion.alder
import no.nav.helse.Personidentifikator
import no.nav.helse.etterlevelse.Regelverkslogg.Companion.EmptyLog
import no.nav.helse.nyttFødselsnummer
import no.nav.helse.person.EventBus
import no.nav.helse.person.Person
import no.nav.helse.serde.tilPersonData
import no.nav.helse.serde.tilSerialisertPerson
import no.nav.helse.spleis.AbstractSpleisApiTest
import no.nav.helse.spleis.ApiMetrikker
import no.nav.helse.spleis.Ressurs
import no.nav.helse.spleis.alleSnapshotdeler
import no.nav.helse.spleis.assertApiMetrikker
import no.nav.helse.spleis.assertStørrelsesmetrikker
import no.nav.helse.spleis.dao.HendelseDao
import no.nav.helse.spleis.objectMapper
import no.nav.helse.spleis.testhelpers.FakeSpekemat
import no.nav.helse.spleis.testhelpers.Spekemat
import no.nav.helse.spleis.testhelpers.TestObservatør
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import javax.sql.DataSource
import kotlin.test.assertTrue

internal class PersonApiTest : AbstractSpleisApiTest() {
    @Test
    fun `ugyldig fødselsnummer gir 400`() =
        spleisApiTestApplication {
            hentPerson("""{"fødselsnummer":"tullball"}""", HttpStatusCode.BadRequest)
            hentPerson("""{}""", HttpStatusCode.BadRequest)
        }

    @Test
    fun `person som ikke finnes returnerer en tom person`() =
        spleisApiTestApplication {
            val fødselsnummer = "40440440440"
            val body =
                hentPerson(
                    body = """{"fødselsnummer":"$fødselsnummer"}""",
                    forventetStatus = HttpStatusCode.OK,
                )
            val person = objectMapper.readTree(body)
            assertEquals(fødselsnummer, person["fodselsnummer"].asText())
            assertEquals("[]", person["arbeidsgivere"].toString())
            assertTrue(person["dodsdato"].isNull)
            assertEquals("[]", person["vilkarsgrunnlag"].toString())
        }

    @Test
    fun `svarer med personen bygget av byggApiPerson`() {
        val spekemat = Spekemat()
        observatør = TestObservatør()
        val eventBus =
            EventBus().apply {
                register(spekemat)
                register(observatør)
            }
        person = Person(Personidentifikator(UNG_PERSON_FNR), UNG_PERSON_FØDSELSDATO.alder, EmptyLog)
        val spekematClient = FakeSpekemat()
        lateinit var dataSource: DataSource

        spleisApiTestApplication(
            spekematClient = spekematClient,
            testdata = {
                opprettTestdata(eventBus)(it)
                dataSource = it.ds
                spekematClient.leggTil(UNG_PERSON_FNR, spekemat.resultat())
            },
        ) {
            val response =
                client.post("/api/person") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"fødselsnummer":"$UNG_PERSON_FNR"}""")
                }

            val forventet =
                byggApiPerson(
                    serialisertPerson = person.dto().tilPersonData().tilSerialisertPerson(),
                    spekemat = spekemat.resultat(),
                    fødselsnummer = UNG_PERSON_FNR,
                    metrikker = ApiMetrikker(SimpleMeterRegistry(), Ressurs.PERSON),
                ) { HendelseDao({ dataSource }, SimpleMeterRegistry()).hentHendelser(UNG_PERSON_FNR.toLong()).hendelser }
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(ContentType.Application.Json.withCharset(Charsets.UTF_8), response.contentType())
            // Speil-byggeren gir generasjonene nye tilfeldige id-er for hver bygging
            assertEquals(medPlassholdere(objectMapper.writeValueAsString(forventet)), medPlassholdere(response.bodyAsText()))
        }
    }

    @Test
    fun `publiserer tid og allokering for hvert steg`() {
        val fødselsnummer = nyttFødselsnummer()
        val person = Person(Personidentifikator(fødselsnummer), UNG_PERSON_FØDSELSDATO.alder, EmptyLog)
        spleisApiTestApplication(spekematClient = FakeSpekemat(), testdata = { lagrePerson(it.ds, fødselsnummer, person) }) {
            hentPerson("""{"fødselsnummer":"$fødselsnummer"}""", HttpStatusCode.OK)

            assertApiMetrikker(
                meterRegistry,
                ressurs = "person",
                operasjoner =
                    setOf(
                        "hent_person",
                        "hent_spekemat",
                        "deserialiser_person",
                        "bygg_snapshot",
                        "hent_hendelser",
                        "map_til_api",
                        "serialiser_svar",
                    ),
            )
        }
    }

    @Test
    fun `publiserer størrelsen på personen, hendelsene, snapshotet og svaret`() {
        val fødselsnummer = nyttFødselsnummer()
        val person = Person(Personidentifikator(fødselsnummer), UNG_PERSON_FØDSELSDATO.alder, EmptyLog)
        spleisApiTestApplication(spekematClient = FakeSpekemat(), testdata = { lagrePerson(it.ds, fødselsnummer, person) }) {
            hentPerson("""{"fødselsnummer":"$fødselsnummer"}""", HttpStatusCode.OK)

            assertStørrelsesmetrikker(
                meterRegistry,
                ressurs = "person",
                metrikker =
                    setOf(
                        "spleis_api_person_json_bytes",
                        "spleis_api_hendelser_antall",
                        "spleis_api_hendelser_bytes",
                        "spleis_api_snapshot_storrelse",
                        "spleis_api_svar_bytes",
                    ),
                deler = alleSnapshotdeler,
            )
        }
    }

    private suspend fun TestContext.hentPerson(
        body: String,
        forventetStatus: HttpStatusCode,
    ): String {
        val response =
            client.post("/api/person") {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        val responseBody = response.bodyAsText()
        assertEquals(forventetStatus, response.status, responseBody)
        return responseBody
    }
}
