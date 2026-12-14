package no.nav.helse.spleis.rest

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

internal class ApprovalTest {
    @Test
    fun `like id-er får samme plassholder, så koblingene mellom dem blir sjekket`() {
        val json =
            """
            {
              "vedtaksperiodeId" : "6f2c8a1e-3b4d-4e5f-9a0b-1c2d3e4f5a6b",
              "behandlingId" : "b7e1d2c3-4a5b-4c6d-8e7f-0a1b2c3d4e5f",
              "utbetaling" : {
                "vedtaksperiodeId" : "6f2c8a1e-3b4d-4e5f-9a0b-1c2d3e4f5a6b",
                "arbeidsgiverFagsystemId" : "KLMUW5S7XJFYLPQ2VHGNDT3RZE",
                "personFagsystemId" : "QWH4NBV6YC2TXRJ7KMEPLZ5GDA",
                "arbeidsgiveroppdrag" : { "fagsystemId" : "KLMUW5S7XJFYLPQ2VHGNDT3RZE" }
              }
            }
            """.trimIndent()

        assertEquals(
            """
            {
              "vedtaksperiodeId" : "uuid-1",
              "behandlingId" : "uuid-2",
              "utbetaling" : {
                "vedtaksperiodeId" : "uuid-1",
                "arbeidsgiverFagsystemId" : "fagsystemid-1",
                "personFagsystemId" : "fagsystemid-2",
                "arbeidsgiveroppdrag" : { "fagsystemId" : "fagsystemid-1" }
              }
            }
            """.trimIndent(),
            medPlassholdere(json),
        )
    }

    @Test
    fun `hvert tidsstempel får sin egen plassholder, også når verdiene er like, mens datoer beholdes`() {
        val json =
            """
            {
              "fom" : "2018-01-01",
              "tom" : "2018-01-31",
              "opprettet" : "2018-02-01T10:15:30.123456",
              "arbeidsgiveroppdrag" : { "tidsstempel" : "2018-02-01T10:15:30.123456" },
              "personoppdrag" : { "tidsstempel" : "2018-02-01T10:15:30.123456" },
              "behandlingLukket" : "2018-02-02T08:00:00Z"
            }
            """.trimIndent()

        assertEquals(
            """
            {
              "fom" : "2018-01-01",
              "tom" : "2018-01-31",
              "opprettet" : "tidspunkt-1",
              "arbeidsgiveroppdrag" : { "tidsstempel" : "tidspunkt-2" },
              "personoppdrag" : { "tidsstempel" : "tidspunkt-3" },
              "behandlingLukket" : "tidspunkt-4"
            }
            """.trimIndent(),
            medPlassholdere(json),
        )
    }
}
