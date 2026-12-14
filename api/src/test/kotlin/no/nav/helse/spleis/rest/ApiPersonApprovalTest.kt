package no.nav.helse.spleis.rest

import no.nav.helse.Grunnbeløp.Companion.halvG
import no.nav.helse.dto.SimuleringResultatDto
import no.nav.helse.februar
import no.nav.helse.hendelser.Dagtype
import no.nav.helse.hendelser.Inntektsmelding
import no.nav.helse.hendelser.ManuellOverskrivingDag
import no.nav.helse.hendelser.Periode
import no.nav.helse.hendelser.Søknad.Søknadsperiode.Arbeid
import no.nav.helse.hendelser.Søknad.Søknadsperiode.Ferie
import no.nav.helse.hendelser.Søknad.Søknadsperiode.Permisjon
import no.nav.helse.hendelser.Søknad.Søknadsperiode.Sykdom
import no.nav.helse.hendelser.til
import no.nav.helse.januar
import no.nav.helse.juni
import no.nav.helse.mars
import no.nav.helse.spleis.rest.dto.ApiBeregnetPeriode
import no.nav.helse.spleis.speil.AbstractSpeilBuilderTest
import no.nav.helse.spleis.testhelpers.OverstyrtArbeidsgiveropplysning
import no.nav.helse.økonomi.Inntekt.Companion.INGEN
import no.nav.helse.økonomi.Inntekt.Companion.daglig
import no.nav.helse.økonomi.Inntekt.Companion.månedlig
import no.nav.helse.økonomi.Prosentdel.Companion.prosent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/**
 * Approval-test av hele svaret fra `POST /api/person`, slik [byggApiPerson] bygger det. Fasitene ligger i
 * `src/test/resources/approval/api-person`. Se [assertApproved] for hvordan fasiten oppdateres.
 */
internal class ApiPersonApprovalTest : AbstractSpeilBuilderTest() {
    @Test
    fun `ett vedtak`() {
        nyttVedtak(1.januar, 31.januar)
        assertApproved("api-person/ett-vedtak", apiPerson())
    }

    @Test
    fun forlengelse() {
        nyttVedtak(1.januar, 31.januar)
        forlengVedtak(1.februar, 28.februar)
        assertApproved("api-person/forlengelse", apiPerson())
    }

    @Test
    fun `flere arbeidsgivere med ghost-periode`() {
        håndterSøknad(1.januar til 31.januar, a1)
        håndterSøknad(1.januar til 31.januar, a2)
        håndterArbeidsgiveropplysninger(1.januar, orgnummer = a1)
        håndterArbeidsgiveropplysninger(1.januar, orgnummer = a2)
        håndterVilkårsgrunnlag(arbeidsgivere = listOf(a1 to INNTEKT, a2 to INNTEKT, a3 to 10000.månedlig))
        repeat(2) {
            håndterYtelserTilGodkjenning()
            håndterUtbetalingsgodkjenning()
            håndterUtbetalt()
        }
        assertApproved("api-person/flere-arbeidsgivere-med-ghost-periode", apiPerson())
    }

    @Test
    fun `ghost-perioder før og etter søknad`() {
        håndterSøknad(Sykdom(1.januar, 31.januar, 100.prosent), orgnummer = a1)
        håndterArbeidsgiveropplysninger(1.januar, orgnummer = a1)
        håndterVilkårsgrunnlag(arbeidsgivere = listOf(a1 to INNTEKT, a2 to INNTEKT))
        håndterYtelserTilGodkjenning()
        håndterUtbetalingsgodkjenning()
        håndterUtbetalt()

        håndterSøknad(Sykdom(1.februar, 28.februar, 100.prosent), orgnummer = a2)
        håndterSøknad(Sykdom(1.februar, 28.februar, 100.prosent), orgnummer = a1)
        håndterSøknad(Sykdom(1.mars, 31.mars, 100.prosent), orgnummer = a1)
        assertApproved("api-person/ghost-perioder-for-og-etter-soknad", apiPerson())
    }

    @Test
    fun `revurdering med flere Speil-generasjoner`() {
        nyttVedtak(1.januar, 31.januar)
        forlengVedtak(1.februar, 28.februar)

        håndterOverstyrTidslinje((29.januar til 31.januar).map { ManuellOverskrivingDag(it, Dagtype.Feriedag) })
        håndterYtelserTilUtbetalt()
        håndterYtelserTilGodkjenning()
        håndterUtbetalingsgodkjenning()
        håndterOverstyrTidslinje((29.januar til 31.januar).map { ManuellOverskrivingDag(it, Dagtype.Sykedag, 100) })
        håndterYtelserTilUtbetalt()
        håndterYtelserTilGodkjenning()
        håndterUtbetalingsgodkjenning()

        håndterOverstyrTidslinje((27.februar til 28.februar).map { ManuellOverskrivingDag(it, Dagtype.Feriedag) })
        håndterYtelserTilGodkjenning()
        assertApproved("api-person/revurdering-med-flere-speil-generasjoner", apiPerson())
    }

    @Test
    fun `en behandling som vises i flere Speil-generasjoner, mappes én gang`() {
        nyttVedtak(1.januar, 31.januar)
        forlengVedtak(1.februar, 28.februar)
        håndterOverstyrTidslinje((27.februar til 28.februar).map { ManuellOverskrivingDag(it, Dagtype.Feriedag) })
        håndterYtelserTilGodkjenning()

        val perioderForJanuar =
            apiPerson()
                .arbeidsgivere
                .single()
                .generasjoner
                .flatMap { it.perioder }
                .filter { it.fom == 1.januar }
                .filterIsInstance<ApiBeregnetPeriode>()
        assertEquals(2, perioderForJanuar.size)
        val (nyeste, eldste) = perioderForJanuar
        assertEquals(nyeste.behandlingId, eldste.behandlingId)
        assertSame(nyeste.tidslinje, eldste.tidslinje)
        assertSame(nyeste.utbetaling, eldste.utbetaling)
    }

    @Test
    fun `forkastet periode`() {
        håndterSøknad(Sykdom(12.januar, 20.januar, 100.prosent))
        håndterSøknad(Sykdom(21.januar, 27.januar, 100.prosent))
        håndterSelvbestemteArbeidsgiveropplysninger(listOf(10.januar til 25.januar), vedtaksperiode = 1)
        håndterVilkårsgrunnlagTilGodkjenning()
        håndterUtbetalingsgodkjenning(utbetalingGodkjent = false)
        assertApproved("api-person/forkastet-periode", apiPerson())
    }

    @Test
    fun annullering() {
        nyttVedtak(1.januar, 31.januar)
        forlengVedtak(1.februar, 28.februar)
        håndterAnnullerUtbetaling()
        håndterUtbetalt()
        assertApproved("api-person/annullering", apiPerson())
    }

    @Test
    fun `overgang fra Infotrygd`() {
        createOvergangFraInfotrygdPerson()
        forlengVedtak(1.mars, 31.mars)
        assertApproved("api-person/overgang-fra-infotrygd", apiPerson())
    }

    @Test
    fun `selvstendig næringsdrivende`() {
        håndterSøknadSelvstendig(1.januar til 31.januar, 1.januar til 16.januar)
        håndterVilkårsgrunnlag()
        håndterYtelser()
        håndterSimulering()
        håndterUtbetalingsgodkjenning()
        håndterUtbetalt()
        assertApproved("api-person/selvstendig-naeringsdrivende", apiPerson())
    }

    @Test
    fun `periode som ikke er beregnet`() {
        håndterSøknad(1.januar til 10.januar)
        håndterSøknad(11.januar til 31.januar)
        assertApproved("api-person/periode-som-ikke-er-beregnet", apiPerson())
    }

    @Test
    fun `dag med ukjent kilde`() {
        håndterSøknad(Sykdom(1.januar, 20.januar, 100.prosent), Sykdom(25.januar, 31.januar, 100.prosent))
        håndterArbeidsgiveropplysninger(1.januar)
        håndterVilkårsgrunnlagTilGodkjenning()
        assertApproved("api-person/dag-med-ukjent-kilde", apiPerson())
    }

    @Test
    fun `dager av ulike typer`() {
        håndterSøknad(
            Sykdom(1.januar, 31.januar, 100.prosent),
            Ferie(18.januar, 19.januar),
            Permisjon(22.januar, 23.januar),
            Arbeid(29.januar, 31.januar),
        )
        håndterArbeidsgiveropplysninger(1.januar)
        håndterVilkårsgrunnlagTilUtbetalt()
        assertApproved("api-person/dager-av-ulike-typer", apiPerson())
    }

    @Test
    fun `avslåtte dager`() {
        nyttVedtak(1.januar, 31.januar)
        forlengVedtak(1.februar, 28.februar)
        håndterKorrigerendeArbeidsgiveropplysninger(
            listOf(1.januar til 16.januar),
            beregnetInntekt = halvG.beløp(1.januar) - 1.daglig,
            vedtaksperiode = 1,
        )
        håndterYtelserTilUtbetalt()
        håndterYtelserTilGodkjenning()
        assertApproved("api-person/avslatte-dager", apiPerson())
    }

    @Test
    fun `foreldede dager`() {
        håndterSøknad(Sykdom(1.januar, 31.januar, 100.prosent), sendtTilNAV = 1.juni.atStartOfDay())
        håndterArbeidsgiveropplysninger(1.januar)
        håndterVilkårsgrunnlagTilGodkjenning()
        håndterUtbetalingsgodkjenning()
        håndterSøknad(Sykdom(1.februar, 28.februar, 100.prosent))
        håndterYtelserTilGodkjenning()
        assertApproved("api-person/foreldede-dager", apiPerson())
    }

    @Test
    fun `endring i refusjon`() {
        håndterSøknad(Sykdom(1.januar, 31.januar, 100.prosent))
        håndterArbeidsgiveropplysninger(
            listOf(1.januar til 16.januar),
            refusjon =
                Inntektsmelding.Refusjon(
                    INNTEKT,
                    null,
                    endringerIRefusjon = listOf(Inntektsmelding.Refusjon.EndringIRefusjon(INGEN, 20.januar)),
                ),
        )
        håndterVilkårsgrunnlagTilUtbetalt()
        forlengVedtak(1.februar, 28.februar)
        assertApproved("api-person/endring-i-refusjon", apiPerson())
    }

    @Test
    fun `skjønnsmessig fastsettelse`() {
        håndterSøknad(Sykdom(1.januar, 31.januar, 100.prosent))
        håndterArbeidsgiveropplysninger(1.januar, beregnetInntekt = 31000.månedlig)
        håndterVilkårsgrunnlag(arbeidsgivere = listOf(a1 to 62000.månedlig))
        håndterYtelserTilGodkjenning()
        håndterSkjønnsmessigFastsettelse(1.januar, listOf(OverstyrtArbeidsgiveropplysning(a1, 46500.månedlig)))
        håndterYtelserTilGodkjenning()
        assertApproved("api-person/skjonnsmessig-fastsettelse", apiPerson())
    }

    @Test
    fun `periode til godkjenning med simulering`() {
        håndterSøknad(1.januar til 31.januar)
        håndterArbeidsgiveropplysninger(1.januar)
        håndterVilkårsgrunnlag()
        håndterYtelser()
        håndterSimulering(simuleringsresultat = simuleringsresultat(17.januar til 31.januar, beløp = 9000))
        assertApproved("api-person/periode-til-godkjenning-med-simulering", apiPerson())
    }

    @Test
    fun `periode til utbetaling`() {
        nyttVedtak(1.januar, 31.januar)
        forlengTilGodkjenning(1.februar, 28.februar)
        håndterUtbetalingsgodkjenning()
        assertApproved("api-person/periode-til-utbetaling", apiPerson())
    }

    @Test
    fun `revurdering av flere arbeidsgivere`() {
        nyeVedtak(1.januar, 31.januar, a1 to 1, a2 to 1)
        forlengVedtak(1.februar, 28.februar, a1, a2)
        håndterOverstyrTidslinje(listOf(ManuellOverskrivingDag(17.januar, Dagtype.Feriedag)), orgnummer = a1)
        håndterYtelser()
        assertApproved("api-person/revurdering-av-flere-arbeidsgivere", apiPerson())
    }

    private fun simuleringsresultat(
        periode: Periode,
        beløp: Int,
    ) = SimuleringResultatDto(
        totalbeløp = beløp,
        perioder =
            listOf(
                SimuleringResultatDto.SimulertPeriode(
                    fom = periode.start,
                    tom = periode.endInclusive,
                    utbetalinger =
                        listOf(
                            SimuleringResultatDto.SimulertUtbetaling(
                                forfallsdato = periode.endInclusive.plusDays(1),
                                utbetalesTil = SimuleringResultatDto.Mottaker(id = a1, navn = "Org Orgesen AS"),
                                feilkonto = false,
                                detaljer =
                                    listOf(
                                        SimuleringResultatDto.Detaljer(
                                            fom = periode.start,
                                            tom = periode.endInclusive,
                                            konto = "81549300",
                                            beløp = beløp,
                                            klassekode =
                                                SimuleringResultatDto.Klassekode(
                                                    kode = "SPREFAG-IOP",
                                                    beskrivelse = "Sykepenger, Refusjon arbeidsgiver",
                                                ),
                                            uføregrad = 100,
                                            utbetalingstype = "YTEL",
                                            tilbakeføring = false,
                                            sats = SimuleringResultatDto.Sats(sats = 1000.0, antall = beløp / 1000, type = "DAG"),
                                            refunderesOrgnummer = a1,
                                        ),
                                    ),
                            ),
                        ),
                ),
            ),
    )
}
