package no.nav.helse.spleis.rest

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.callid.callId
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import net.logstash.logback.argument.StructuredArguments.keyValue
import no.nav.helse.serde.SerialisertPerson
import no.nav.helse.spleis.ApiMetrikker
import no.nav.helse.spleis.Operasjon
import no.nav.helse.spleis.Spekematoppslag
import no.nav.helse.spleis.byggSpeilperson
import no.nav.helse.spleis.dao.HendelseDao
import no.nav.helse.spleis.dao.PersonDao
import no.nav.helse.spleis.dto.HendelseDTO
import no.nav.helse.spleis.hentSerialisertPerson
import no.nav.helse.spleis.respondMålt
import no.nav.helse.spleis.rest.dto.ApiPerson
import no.nav.helse.spleis.speil.SpekematDTO
import org.slf4j.LoggerFactory
import java.util.UUID

private val logger = LoggerFactory.getLogger("no.nav.helse.spleis.rest.PersonApi")
private val sikkerlogger = LoggerFactory.getLogger("tjenestekall")
private val fødselsnummerRegex = "\\d{11}".toRegex()

/**
 * REST-endepunktet for personoppslag.
 */
internal fun Application.personApi(
    spekematClient: Spekematoppslag,
    hendelseDao: HendelseDao,
    personDao: PersonDao,
    metrikker: ApiMetrikker,
) {
    routing {
        authenticate {
            post("/api/person") {
                val request = call.receive<PersonRequest>()
                val ident = request.fødselsnummer
                if (ident == null || !ident.matches(fødselsnummerRegex)) throw BadRequestException("fødselsnummer må være 11 siffer")

                val callId = call.callId ?: UUID.randomUUID().toString()
                withContext(Dispatchers.IO) {
                    try {
                        val person =
                            hentPerson(
                                spekematClient = spekematClient,
                                personDao = personDao,
                                hendelseDao = hendelseDao,
                                ident = ident,
                                callId = callId,
                                metrikker = metrikker,
                            )
                        call.respondMålt(metrikker, person)
                    } catch (err: IOException) {
                        logger.warn("callId=$callId Kunne ikke bygge personsnapshot, se i Team Logs for detaljer.")
                        sikkerlogger.warn(
                            "callId=$callId {} Kunne ikke bygge personsnapshot: ${err.javaClass.simpleName} - ${err.message}",
                            keyValue("fødselsnummer", ident),
                            err,
                        )
                        call.respond(HttpStatusCode.InternalServerError)
                    } catch (err: Exception) {
                        logger.error("callId=$callId Kunne ikke bygge personsnapshot, se i Team Logs for detaljer.")
                        sikkerlogger.error(
                            "callId=$callId {} Kunne ikke bygge personsnapshot: ${err.javaClass.simpleName} - ${err.message}",
                            keyValue("fødselsnummer", ident),
                            err,
                        )
                        throw err
                    }
                }
            }
        }
    }
}

private fun hentPerson(
    spekematClient: Spekematoppslag,
    personDao: PersonDao,
    hendelseDao: HendelseDao,
    ident: String,
    callId: String,
    metrikker: ApiMetrikker,
): ApiPerson {
    val serialisertPerson =
        hentSerialisertPerson(personDao, ident, metrikker)
            ?: return ApiPerson(
                fodselsnummer = ident,
                arbeidsgivere = emptyList(),
                dodsdato = null,
                vilkarsgrunnlag = emptyList(),
            )
    val spekemat = metrikker.mål(Operasjon.HENT_SPEKEMAT) { spekematClient.hentSpekemat(ident, callId) }
    return byggApiPerson(serialisertPerson, spekemat, ident, metrikker) {
        metrikker.mål(Operasjon.HENT_HENDELSER) { hendelseDao.hentHendelser(ident.toLong()) }.also(metrikker::hendelser).hendelser
    }
}

/**
 * Bygger svaret fra `POST /api/person`: migrerer og gjenoppretter personen, bygger snapshotet og mapper til [ApiPerson].
 * Hendelsene hentes med [hentHendelser] etter at snapshotet er bygget.
 */
internal fun byggApiPerson(
    serialisertPerson: SerialisertPerson,
    spekemat: SpekematDTO,
    fødselsnummer: String,
    metrikker: ApiMetrikker,
    hentHendelser: () -> List<HendelseDTO>,
): ApiPerson {
    val speilperson = byggSpeilperson(serialisertPerson, spekemat, metrikker)
    val hendelser = hentHendelser()
    return metrikker.mål(Operasjon.MAP_TIL_API) { mapTilPerson(person = speilperson, fnr = fødselsnummer, hendelser = hendelser) }
}

@JsonIgnoreProperties(ignoreUnknown = true)
private data class PersonRequest(
    val fødselsnummer: String?,
)
