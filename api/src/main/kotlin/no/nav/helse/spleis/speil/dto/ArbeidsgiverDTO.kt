package no.nav.helse.spleis.speil.dto

import no.nav.helse.erHelg
import no.nav.helse.hendelser.til
import no.nav.helse.spleis.speil.builders.IVilkårsgrunnlagHistorikk
import java.time.LocalDate
import java.util.*

data class ArbeidsgiverDTO(
    val organisasjonsnummer: String,
    val id: UUID,
    val generasjoner: List<SpeilGenerasjonDTO>,
    val ghostPerioder: List<GhostPeriodeDTO> = emptyList(),
) {
    private companion object {
        fun List<ArbeidsgiverDTO>.sykefraværstilfeller() =
            this
                .flatMap { arbeidsgiver ->
                    arbeidsgiver.generasjoner.firstOrNull()?.perioder?.map { periode ->
                        periode.skjæringstidspunkt to (periode.fom..periode.tom)
                    } ?: emptyList()
                }.groupBy({ it.first }) { it.second }
    }

    internal fun erTom(vilkårsgrunnlagHistorikk: IVilkårsgrunnlagHistorikk) =
        ghostPerioder.isEmpty() &&
            generasjoner.isEmpty() &&
            vilkårsgrunnlagHistorikk.inngårIkkeISammenligningsgrunnlag(organisasjonsnummer)

    internal fun medGhostperioder(
        vilkårsgrunnlagHistorikk: IVilkårsgrunnlagHistorikk,
        arbeidsgivere: List<ArbeidsgiverDTO>,
    ): ArbeidsgiverDTO {
        val sykefraværstilfeller = arbeidsgivere.sykefraværstilfeller()
        val potensielleGhostperioder = vilkårsgrunnlagHistorikk.potensielleGhostsperioder(organisasjonsnummer, sykefraværstilfeller)

        val ghostsperioder =
            fjernHelgepølser(
                potensielleGhostperioder.flatMap { ghostperiode ->
                    fjernDagerMedSykdom(ghostperiode, GhostPeriodeDTO::brytOpp)
                },
            )

        return copy(ghostPerioder = ghostsperioder)
    }

    private fun <Ting> fjernDagerMedSykdom(
        ghostperiode: Ting,
        oppbrytningsfunksjon: Ting.(ClosedRange<LocalDate>) -> List<Ting>,
    ): List<Ting> {
        if (generasjoner.isEmpty()) return listOf(ghostperiode)
        val tidslinjeperioderFraNyesteGenerasjon =
            generasjoner
                .first()
                .perioder
                .sortedBy { it.fom }
        val oppslittetPølser = mutableListOf(ghostperiode)
        tidslinjeperioderFraNyesteGenerasjon.forEach { vedtaksperiode ->
            val sisteGhostperiode = oppslittetPølser.removeLastOrNull() ?: return@forEach
            oppslittetPølser.addAll(sisteGhostperiode.oppbrytningsfunksjon(vedtaksperiode.fom..vedtaksperiode.tom))
        }
        return oppslittetPølser
    }

    private fun fjernHelgepølser(ghostPerioder: List<GhostPeriodeDTO>) =
        ghostPerioder
            .filterNot { ghostperiode ->
                val periode = ghostperiode.fom til ghostperiode.tom
                periode.count() <= 2 && periode.start.erHelg() && periode.endInclusive.erHelg()
            }
}
