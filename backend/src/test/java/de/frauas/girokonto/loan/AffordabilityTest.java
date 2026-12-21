package de.frauas.girokonto.loan;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §3.4 Tragfähigkeitsprüfung: frei verfügbar = Gehalt − (Fix + Sparraten + Kreditraten + Sonstige), Rate ≤ 50 %
class AffordabilityTest extends LoanTestSupport {

    @Test
    void ganzeRechnungImAngebot() throws Exception {
        RegisteredUser anna = mitGehalt(250_000);
        angebot(anna, "CAR", 1_000_000, 24, 80_000, 20_000)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bankName").value("PHD Kontor Bank"))
                .andExpect(jsonPath("$.interestRate").value(5.99))
                .andExpect(jsonPath("$.affordability.incomeCents").value(250_000))
                .andExpect(jsonPath("$.affordability.fixedExpensesCents").value(80_000))
                .andExpect(jsonPath("$.affordability.otherObligationsCents").value(20_000))
                .andExpect(jsonPath("$.affordability.freeCents").value(150_000))
                .andExpect(jsonPath("$.affordability.maxRateCents").value(75_000))
                .andExpect(jsonPath("$.monthlyRateCents").value(LoanCalculator.monthlyRate(1_000_000,
                        new java.math.BigDecimal("5.99"), 24)))
                .andExpect(jsonPath("$.affordable").value(true))
                .andExpect(jsonPath("$.reason").doesNotExist());
    }

    @Test
    void freiNullOderWenigerIstNichtTragbar() throws Exception {
        RegisteredUser ohneGehalt = registerAndVerify();
        angebot(ohneGehalt, "OTHER", 100_000, 12, 0, 0)
                .andExpect(jsonPath("$.affordability.freeCents").value(0))
                .andExpect(jsonPath("$.affordable").value(false))
                .andExpect(jsonPath("$.reason").value(LoanService.NOTHING_FREE));
        abschliessen(ohneGehalt, "OTHER", 100_000, 12)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(LoanService.NOTHING_FREE));
    }

    @Test
    void rateUeberFuenfzigProzentIstNichtTragbar() throws Exception {
        RegisteredUser anna = mitGehalt(100_000);
        // frei 400 € → höchstens 200 €; 10.000 € in 24 Monaten ≈ 443 € → nicht tragbar
        angebot(anna, "OTHER", 1_000_000, 24, 60_000, 0)
                .andExpect(jsonPath("$.affordability.maxRateCents").value(20_000))
                .andExpect(jsonPath("$.affordable").value(false))
                .andExpect(jsonPath("$.reason").value(LoanService.OVER_LIMIT));
        abschliessen(anna, "OTHER", 1_000_000, 24, 60_000, 0, "k1").andExpect(status().isBadRequest());
        assertEquals(START, accountRepository.balanceOf(mainAccountId(anna.userId())));
    }

    @Test
    void sparrateUndBestehenderKreditZaehlenMit() throws Exception {
        RegisteredUser anna = mitGehalt(400_000);
        mvc.perform(post("/api/savings").header("Authorization", bearer(anna.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Urlaub\",\"targetCents\":500000,\"monthlyRateCents\":30000,"
                                + "\"executionDay\":15,\"riskLevel\":\"CAUTIOUS\"}"))
                .andExpect(status().isCreated());
        long kreditId = idAus(abschliessen(anna, "CAR", 600_000, 12).andExpect(status().isCreated()));
        long kreditrate = loanRepository.findById(kreditId).orElseThrow().getMonthlyRateCents();

        angebot(anna, "OTHER", 100_000, 12, 0, 0)
                .andExpect(jsonPath("$.affordability.savingsRatesCents").value(30_000))
                .andExpect(jsonPath("$.affordability.loanRatesCents").value(kreditrate))
                .andExpect(jsonPath("$.affordability.freeCents").value(400_000 - 30_000 - kreditrate));
    }

    @Test
    void falscheSelbstauskunftGibt400() throws Exception {
        RegisteredUser anna = mitGehalt(250_000);
        angebot(anna, "CAR", 1_000_000, 24, -1, 0).andExpect(status().isBadRequest());          // negativ
        angebot(anna, "CAR", 1_000_000, 24, 0, 2_000_000).andExpect(status().isBadRequest());   // über Grenze
        angebot(anna, "CAR", 1_000_000, 5, 0, 0).andExpect(status().isBadRequest());            // Laufzeit zu kurz
        angebot(anna, "CAR", 10_000, 24, 0, 0).andExpect(status().isBadRequest());              // Betrag zu klein
        angebot(anna, "BOOT", 1_000_000, 24, 0, 0).andExpect(status().isBadRequest());          // unbekannter Zweck
    }

    @org.springframework.beans.factory.annotation.Autowired
    private LoanRepository loanRepository;
}
