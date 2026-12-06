package de.frauas.girokonto.savings;

import de.frauas.girokonto.IntegrationTestBase;
import de.frauas.girokonto.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §3.2 Prognose mit festen Zahlen, von Hand nachgerechnet
class SavingsForecastTest extends IntegrationTestBase {

    // Ziel 300 €, Rate 100 €, mutig (60 % Depot = 60 €, 40 € Sparguthaben):
    // Monat 1: Depot 0,00 → +60,00 = 60,00        Spar 40,00   gesamt 100,00
    // Monat 2: Depot 60,00 × 1,0025 = 60,15 → 120,15  Spar 80,00   gesamt 200,15
    // Monat 3: Depot 120,15 × 1,0025 = 120,45 → 180,45  Spar 120,00 gesamt 300,45 ≥ 300 → 3 Monate
    @Test
    void mutigDreiMonate() {
        var r = SavingsForecast.compute(30_000, 10_000, RiskLevel.BOLD);
        assertEquals(3, r.months());
        assertEquals(30_045, r.projectedCents());
        assertEquals(30_000, r.paidInCents());
    }

    // Ziel 100 €, Rate 50 €, vorsichtig (10 % = 5 € Depot, 45 € Spar):
    // Monat 1: 5,00 + 45,00 = 50,00 · Monat 2: 5,00 × 1,0025 = 5,01 → 10,01 + 90,00 = 100,01 → 2 Monate
    @Test
    void vorsichtigZweiMonate() {
        var r = SavingsForecast.compute(10_000, 5_000, RiskLevel.CAUTIOUS);
        assertEquals(2, r.months());
        assertEquals(10_001, r.projectedCents());
    }

    // Ohne Zinsen bräuchte man 1.000 € / 100 € = 10 Monate, mit Zinsen auf den Depotanteil nicht mehr
    @Test
    void zinsenVerkuerzenNieUnterDieReineSumme() {
        assertEquals(10, SavingsForecast.compute(100_000, 10_000, RiskLevel.CAUTIOUS).months());
        assertTrue(SavingsForecast.compute(1_000_000, 10_000, RiskLevel.BOLD).months() < 100);
    }

    @Test
    void nichtErreichbarGibtFehler() {
        assertThrows(ApiException.class, () -> SavingsForecast.compute(10_000_000, 100, RiskLevel.CAUTIOUS));
    }

    @Test
    void depotanteilJeRisikostufe() {
        assertEquals(1_000, RiskLevel.CAUTIOUS.depotCents(10_000));
        assertEquals(3_000, RiskLevel.BALANCED.depotCents(10_000));
        assertEquals(6_000, RiskLevel.BOLD.depotCents(10_000));
        assertEquals(1, RiskLevel.CAUTIOUS.depotCents(19));   // abgerundet
    }

    @Test
    void kursNieUnterEinemCent() {
        assertEquals(10_500, FundPriceJob.nextPrice(10_000, 0.05));
        assertEquals(9_700, FundPriceJob.nextPrice(10_000, -0.03));
        assertEquals(1, FundPriceJob.nextPrice(1, -0.9));
        for (int i = 0; i < 1000; i++) {
            double c = new RandomPriceChange().next();
            assertTrue(c >= -0.03 && c < 0.05, "Zufall außerhalb −3 % … +5 %: " + c);
        }
    }

    @Test
    void endpunktRechnetOhneAnzulegen() throws Exception {
        RegisteredUser anna = registerAndVerify();
        LocalDate erwartet = LocalDate.now(ZoneId.of("Europe/Berlin")).withDayOfMonth(15).plusMonths(3);
        mvc.perform(post("/api/savings/forecast").header("Authorization", bearer(anna.accessToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"targetCents":30000,"monthlyRateCents":10000,"riskLevel":"BOLD","executionDay":15}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.months").value(3))
                .andExpect(jsonPath("$.projectedCents").value(30045))
                .andExpect(jsonPath("$.depotPercent").value(60))
                .andExpect(jsonPath("$.targetDate").value(erwartet.toString()));
    }

    @Test
    void rateGroesserAlsZielGibt400() throws Exception {
        RegisteredUser anna = registerAndVerify();
        mvc.perform(post("/api/savings/forecast").header("Authorization", bearer(anna.accessToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"targetCents":10000,"monthlyRateCents":20000,"riskLevel":"BOLD"}"""))
                .andExpect(status().isBadRequest());
    }
}
