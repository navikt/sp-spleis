package no.nav.helse.spleis.e2e.flere_arbeidsgivere

import no.nav.helse.dsl.AbstractDslTest
import no.nav.helse.dsl.a1
import no.nav.helse.dsl.a2
import no.nav.helse.februar
import no.nav.helse.hendelser.til
import no.nav.helse.januar
import no.nav.helse.person.tilstandsmaskin.TilstandType
import no.nav.helse.person.tilstandsmaskin.TilstandType.AVVENTER_BLOKKERENDE_PERIODE
import no.nav.helse.person.tilstandsmaskin.TilstandType.AVVENTER_GODKJENNING
import no.nav.helse.person.tilstandsmaskin.TilstandType.AVVENTER_HISTORIKK
import no.nav.helse.person.tilstandsmaskin.TilstandType.AVVENTER_INNTEKTSMELDING
import no.nav.helse.person.tilstandsmaskin.TilstandType.AVVENTER_SIMULERING
import no.nav.helse.person.tilstandsmaskin.TilstandType.START
import no.nav.helse.serde.tilPersonData
import no.nav.helse.serde.tilSerialisertPerson
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID

internal class FlerePerioderTilGodkjenningTest : AbstractDslTest() {
    @Test
    fun `reberegning av en periode som venter på simulering skal få periodene tilbake i kø`() {
        listOf(a1, a2).nyeVedtak(januar)
        a2 { håndterSøknad(1.februar til 15.februar) }
        a1 { håndterSøknad(februar) }
        a2 {
            håndterYtelser(2.vedtaksperiode)
            håndterSimulering(2.vedtaksperiode)
        }
        val førGodkjenning = dto()
        a2 {
            håndterUtbetalingsgodkjenning(2.vedtaksperiode)
            håndterUtbetalt()
        }
        a1 { håndterYtelser(2.vedtaksperiode) }

        // Gjenskap en lagret person der a1 allerede har kommet til simulering før a2 er godkjent.
        val vedtaksperiodeId = a2 { 2.vedtaksperiode }
        val arbeidsgivere =
            dto().arbeidsgivere.map { arbeidsgiver ->
                if (arbeidsgiver.vedtaksperioder.none { it.id == vedtaksperiodeId }) return@map arbeidsgiver
                førGodkjenning.arbeidsgivere.single { it.vedtaksperioder.any { it.id == vedtaksperiodeId } }
            }
        val serialisert = førGodkjenning.copy(arbeidsgivere = arbeidsgivere).tilPersonData().tilSerialisertPerson()
        medJSONPersonTekst(serialisert.json, serialisert.skjemaVersjon)

        a2 { assertSisteTilstand(2.vedtaksperiode, AVVENTER_GODKJENNING) }
        a1 {
            assertSisteTilstand(2.vedtaksperiode, AVVENTER_SIMULERING)
            håndterPåminnelse(2.vedtaksperiode, AVVENTER_SIMULERING, flagg = setOf("ønskerReberegning"))
            assertSisteTilstand(2.vedtaksperiode, AVVENTER_BLOKKERENDE_PERIODE)
        }
        a2 {
            assertSisteTilstand(2.vedtaksperiode, AVVENTER_HISTORIKK)
            håndterYtelser(2.vedtaksperiode)
            håndterSimulering(2.vedtaksperiode)
            assertSisteTilstand(2.vedtaksperiode, AVVENTER_GODKJENNING)
        }
        a1 { assertSisteTilstand(2.vedtaksperiode, AVVENTER_BLOKKERENDE_PERIODE) }
        a2 {
            håndterUtbetalingsgodkjenning(2.vedtaksperiode)
            håndterUtbetalt()
        }
        a1 {
            assertSisteTilstand(2.vedtaksperiode, AVVENTER_HISTORIKK)
            håndterYtelser(2.vedtaksperiode)
            håndterSimulering(2.vedtaksperiode)
            assertSisteTilstand(2.vedtaksperiode, AVVENTER_GODKJENNING)
        }
    }

    @Test
    fun `tomt inntektsmeldingsreplay skal ikke slippe en periode videre mens en annen venter på godkjenning`() {
        listOf(a1, a2).nyeVedtak(januar)
        a2 { håndterSøknad(1.februar til 15.februar) }
        a1 { håndterSøknad(februar) }
        val godkjenningsperiode =
            a2 {
                håndterYtelser(2.vedtaksperiode)
                håndterSimulering(2.vedtaksperiode)
                assertSisteTilstand(2.vedtaksperiode, AVVENTER_GODKJENNING)
                2.vedtaksperiode
            }
        a1 { assertSisteTilstand(2.vedtaksperiode, AVVENTER_BLOKKERENDE_PERIODE) }

        // Gjenskaper at perioden som allerede venter på godkjenning, ikke står først i køen.
        medSenereSkjæringstidspunktForGodkjenningsperioden(godkjenningsperiode)

        a2 {
            håndterSøknad(16.februar til 28.februar)
            assertTilstander(3.vedtaksperiode, START, AVVENTER_INNTEKTSMELDING, AVVENTER_BLOKKERENDE_PERIODE)
        }

        a2 { assertSisteTilstand(2.vedtaksperiode, AVVENTER_GODKJENNING) }
        a1 { assertFalse(inspektør.sisteTilstand(2.vedtaksperiode) == AVVENTER_HISTORIKK) }

        a2 {
            håndterPåminnelse(2.vedtaksperiode, AVVENTER_GODKJENNING)
            håndterUtbetalingsgodkjenning(2.vedtaksperiode)
            håndterUtbetalt()
        }

        a1 { assertSisteTilstand(2.vedtaksperiode, AVVENTER_HISTORIKK) }
    }

    private fun medSenereSkjæringstidspunktForGodkjenningsperioden(vedtaksperiodeId: UUID) {
        val person = dto()
        val skjæringstidspunkt = 1.februar
        val arbeidsgivere =
            person.arbeidsgivere.map { arbeidsgiver ->
                arbeidsgiver.copy(
                    vedtaksperioder =
                        arbeidsgiver.vedtaksperioder.map { periode ->
                            if (periode.id != vedtaksperiodeId) return@map periode
                            val behandlinger = periode.behandlinger.behandlinger
                            val sisteBehandling = behandlinger.last()
                            val sisteEndring =
                                sisteBehandling.endringer.last().copy(
                                    skjæringstidspunkt = skjæringstidspunkt,
                                    skjæringstidspunkter = listOf(skjæringstidspunkt),
                                )
                            periode.copy(
                                skjæringstidspunkt = skjæringstidspunkt,
                                behandlinger =
                                    periode.behandlinger.copy(
                                        behandlinger =
                                            behandlinger.dropLast(1) +
                                                sisteBehandling.copy(
                                                    endringer = sisteBehandling.endringer.dropLast(1) + sisteEndring,
                                                ),
                                    ),
                            )
                        },
                )
            }
        val serialisert = person.copy(arbeidsgivere = arbeidsgivere).tilPersonData().tilSerialisertPerson()
        medJSONPersonTekst(serialisert.json, serialisert.skjemaVersjon)
    }

    @Test
    fun `flere perioder til godkjenning samtidig`() {
        medJSONPerson("/personer/to_perioder_til_godkjenning_samtidig.json", 334)
        a1 {
            val m =
                assertThrows<IllegalStateException> {
                    håndterPåminnelse(1.vedtaksperiode, TilstandType.AVVENTER_GODKJENNING)
                }
            assertTrue(m.message?.contains("Ugyldig situasjon! Flere perioder til godkjenning samtidig") == true)
        }
    }
}
