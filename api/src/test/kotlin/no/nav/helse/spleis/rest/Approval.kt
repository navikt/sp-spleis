package no.nav.helse.spleis.rest

import no.nav.helse.spleis.objectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Sammenligner [svar], serialisert som `POST /api/person` gjør det, med fasiten `src/test/resources/approval/<navn>.json`.
 *
 * Når svaret avviker eller fasiten mangler, skrives svaret til `<navn>.received.json` ved siden av fasiten, og testen feiler.
 * Kjør med `-Dapproval.oppdater=true` for å skrive svaret til fasiten i stedet.
 */
internal fun assertApproved(
    navn: String,
    svar: Any,
) {
    val faktisk = medPlassholdere(objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(svar)) + "\n"
    val fasit = approvalmappe.resolve("$navn.json")
    val mottatt = approvalmappe.resolve("$navn.received.json")
    Files.deleteIfExists(mottatt)

    if (System.getProperty("approval.oppdater").toBoolean()) {
        Files.createDirectories(fasit.parent)
        fasit.writeText(faktisk)
        return
    }

    val forventet = fasit.takeIf { it.exists() }?.readText()
    if (forventet == faktisk) return

    Files.createDirectories(mottatt.parent)
    mottatt.writeText(faktisk)
    assertNotNull(forventet, "Fasiten $fasit mangler. Svaret er skrevet til $mottatt. Kjør med -Dapproval.oppdater=true for å lage den.")
    assertEquals(forventet, faktisk, "Svaret er ulikt fasiten $fasit. Svaret er skrevet til $mottatt. Kjør med -Dapproval.oppdater=true hvis endringen er ønsket.")
}

private val approvalmappe = Path.of("src", "test", "resources", "approval")

private val uuid = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}".toRegex()
private val fagsystemId = "(?<=\")[A-Z2-7]{26}(?=\")".toRegex()
private val tidspunkt = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(:\\d{2}(\\.\\d+)?)?(Z|[+-]\\d{2}:\\d{2})?".toRegex()

/**
 * Erstatter UUID-er, fagsystem-id-er og tidsstempler med plassholdere (`uuid-1`, `fagsystemid-1`, `tidspunkt-1`) i den rekkefølgen
 * de dukker opp. Like id-er får samme plassholder, så koblingene mellom id-ene blir med i sammenligningen.
 *
 * Hvert tidsstempel får sin egen plassholder, også når verdiene er like. Modellen setter flere tidsstempler med
 * `LocalDateTime.now()` rett etter hverandre, og om de blir like, avhenger av klokka.
 */
internal fun medPlassholdere(json: String): String {
    var antallTidspunkter = 0
    return json
        .medLikePlassholdere(uuid, "uuid")
        .medLikePlassholdere(fagsystemId, "fagsystemid")
        .replace(tidspunkt) { "tidspunkt-${++antallTidspunkter}" }
}

private fun String.medLikePlassholdere(
    mønster: Regex,
    type: String,
): String {
    val plassholdere = mutableMapOf<String, String>()
    return replace(mønster) { treff -> plassholdere.getOrPut(treff.value) { "$type-${plassholdere.size + 1}" } }
}
