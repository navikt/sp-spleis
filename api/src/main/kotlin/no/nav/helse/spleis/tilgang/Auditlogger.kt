package no.nav.helse.spleis.tilgang

import com.github.navikt.tbd_libs.personpseudoid.Identitetsnummer
import no.nav.sykepenger.libs.ktor.auth.Saksbehandler
import no.nav.sykepenger.libs.logging.Oppslagslogger

internal interface Auditlogger {
    fun tillatt(
        saksbehandler: Saksbehandler,
        fødselsnummer: Identitetsnummer,
    )

    fun avslått(
        saksbehandler: Saksbehandler,
        fødselsnummer: Identitetsnummer,
    )
}

/** Sender oppslag til oppslagsloggen med [Oppslagslogger] fra sp-libs. */
internal object Syslogauditlogger : Auditlogger {
    private val oppslagslogger = Oppslagslogger(deviceProduct = "Spleis-api", name = "personoppslag")

    override fun tillatt(
        saksbehandler: Saksbehandler,
        fødselsnummer: Identitetsnummer,
    ) {
        oppslagslogger.logg(eventClassId = "audit:access", suid = saksbehandler.navIdent.value, duid = fødselsnummer.value)
    }

    override fun avslått(
        saksbehandler: Saksbehandler,
        fødselsnummer: Identitetsnummer,
    ) {
        oppslagslogger.logg(
            eventClassId = "audit:access",
            suid = saksbehandler.navIdent.value,
            duid = fødselsnummer.value,
            "flexString1" to "Deny",
            "flexString1Label" to "Decision",
            severity = Oppslagslogger.Severity.WARN,
        )
    }
}
