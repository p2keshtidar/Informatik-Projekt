package de.frauas.girokonto.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// FA1 Finanzanalyse: Einnahmen, Ausgaben nach Kategorie + Vormonat, feste Ausgaben, frei verfügbar, Empfehlungen
class AnalysisTest extends IntegrationTestBase {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Clock clock;

    @Test
    void ausgabenNachKategorieMitVormonatUndEmpfehlungen() throws Exception {
        RegisteredUser anna = withSalary(250000);
        fixedCost(anna, "Miete", 65000, "Wohnen");
        buy(anna, "REWE", "Wocheneinkauf", "a1");   // 45,00 Lebensmittel
        buy(anna, "REWE", "Wocheneinkauf", "a2");
        buy(anna, "REWE", "Wocheneinkauf", "a3");
        buy(anna, "Netflix", "Standard-Abo", "a4"); // 10,00 Abonnements, aktives Abo
        moveOneToPreviousMonth(anna, "REWE");       // Vormonat 45,00 · jetzt 90,00

        JsonNode a = analysis(anna, null);
        YearMonth now = YearMonth.now(clock.withZone(ZONE));
        assertEquals(now.toString(), a.get("month").asText());
        assertFalse(a.get("complete").asBoolean());
        assertEquals(250000, a.get("salaryCents").asLong());

        // Ausgaben: Lebensmittel 90,00 (+100 %), Abonnements 10,00
        assertEquals(10000, a.at("/expenses/totalCents").asLong());
        assertEquals(4500, a.at("/expenses/previousTotalCents").asLong());
        JsonNode first = a.at("/expenses/byCategory/0");
        assertEquals("Lebensmittel", first.get("category").asText());
        assertEquals(9000, first.get("cents").asLong());
        assertEquals(90.0, first.get("percent").asDouble());
        assertEquals(4500, first.get("previousCents").asLong());
        assertEquals(100.0, first.get("changePercent").asDouble());
        JsonNode abo = a.at("/expenses/byCategory/1");
        assertEquals("Abonnements", abo.get("category").asText());
        assertTrue(abo.get("changePercent").isNull());   // im Vormonat 0 → keine Prozentangabe

        // feste Ausgaben = Miete 650 + Abo 10; frei = 2.500 − 660 = 1.840
        assertEquals(65000, a.at("/fixed/ownCents").asLong());
        assertEquals(1000, a.at("/fixed/subscriptionsCents").asLong());
        assertEquals(66000, a.at("/fixed/totalCents").asLong());
        assertEquals(184000, a.get("freeCents").asLong());
        assertEquals(0.0, a.get("savingsQuotePercent").asDouble());

        // Empfehlungen: 20 % von 1.840 = 368 → auf 5 € abgerundet 365; Kreditrate bis 920
        assertEquals(36500, suggestion(a, "SAVINGS_RATE").get("cents").asLong());
        assertEquals(92000, suggestion(a, "MAX_LOAN_RATE").get("cents").asLong());
        JsonNode up = suggestion(a, "CATEGORY_UP");
        assertEquals("Lebensmittel", up.get("category").asText());
        assertEquals(4500, up.get("cents").asLong());
        assertEquals(1000, suggestion(a, "SUBSCRIPTIONS").get("cents").asLong());
        assertNull(suggestion(a, "SET_SALARY"));
    }

    @Test
    void freiVerfuegbarIstGleichWieInDerKreditpruefung() throws Exception {
        RegisteredUser anna = withSalary(300000);
        fixedCost(anna, "Miete", 80000, "Wohnen");
        fixedCost(anna, "Handy", 2500, "Sonstiges");
        buy(anna, "Netflix", "Standard-Abo", "k1");

        JsonNode a = analysis(anna, null);
        // Kreditrechner mit denselben Werten: Fixausgaben = eigene Fixkosten, Sonstige = Abos
        JsonNode offer = read(mvc.perform(post("/api/loans/offer").header("Authorization", bearer(anna.accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("purpose", "CAR", "amountCents", 500000, "termMonths", 24,
                        "fixedExpensesCents", a.at("/fixed/ownCents").asLong(),
                        "otherObligationsCents", a.at("/fixed/subscriptionsCents").asLong()))))
                .andExpect(status().isOk()));
        assertEquals(offer.at("/affordability/freeCents").asLong(), a.get("freeCents").asLong());
        assertEquals(offer.at("/affordability/maxRateCents").asLong(),
                suggestion(a, "MAX_LOAN_RATE").get("cents").asLong());
    }

    @Test
    void ohneGehaltNurHinweisGehaltEintragen() throws Exception {
        RegisteredUser anna = registerAndVerify();
        JsonNode a = analysis(anna, null);
        assertEquals(0, a.get("salaryCents").asLong());
        assertTrue(a.get("savingsQuotePercent").isNull());
        assertTrue(suggestion(a, "SET_SALARY") != null);
        assertNull(suggestion(a, "SAVINGS_RATE"));
        assertNull(suggestion(a, "MAX_LOAN_RATE"));
    }

    @Test
    void festeAusgabenHoeherAlsGehaltGibtWarnung() throws Exception {
        RegisteredUser anna = withSalary(50000);
        fixedCost(anna, "Miete", 65000, "Wohnen");
        JsonNode a = analysis(anna, null);
        assertEquals(-15000, a.get("freeCents").asLong());
        assertEquals(-15000, suggestion(a, "OVER_BUDGET").get("cents").asLong());
        assertNull(suggestion(a, "SAVINGS_RATE"));
    }

    @Test
    void notgroschenHinweisWennGirokontoUnter3MonatenFesterAusgaben() throws Exception {
        RegisteredUser anna = withSalary(1_000_000);
        fixedCost(anna, "Miete", 400000, "Wohnen");   // 3 × 4.000 = 12.000 > 10.000 Startguthaben
        JsonNode a = analysis(anna, null);
        assertEquals(1_000_000, a.get("balanceCents").asLong());
        assertEquals(1_200_000, suggestion(a, "EMERGENCY_FUND").get("cents").asLong());
    }

    @Test
    void einnahmenWerdenNachArtGetrennt() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        mvc.perform(post("/api/transfers").header("Authorization", bearer(ben.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("recipient", anna.email(), "amountCents", 2500,
                                "purpose", "Pizza", "idempotencyKey", "fa1-in-" + anna.userId()))))
                .andExpect(status().isOk());
        JsonNode a = analysis(anna, null);
        assertEquals(1_002_500, a.at("/income/totalCents").asLong());   // Startguthaben + Überweisung
        assertEquals(0, a.at("/income/salaryCents").asLong());
        assertEquals(1_002_500, a.at("/income/otherCents").asLong());
    }

    @Test
    void zukunftUndFalschesFormat400VergangenerMonatIstFertig() throws Exception {
        RegisteredUser anna = registerAndVerify();
        YearMonth now = YearMonth.now(clock.withZone(ZONE));
        mvc.perform(get("/api/analysis").param("month", now.plusMonths(1).toString())
                        .header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Dieser Monat liegt in der Zukunft"));
        mvc.perform(get("/api/analysis").param("month", "Dezember").header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isBadRequest());
        JsonNode before = analysis(anna, now.minusMonths(1));
        assertTrue(before.get("complete").asBoolean());
        assertEquals(0, before.at("/expenses/totalCents").asLong());
        mvc.perform(get("/api/analysis")).andExpect(status().isUnauthorized());
    }

    @Test
    void empfohleneSparrateGerundetMitMindestbetrag() {
        assertEquals(36500, AnalysisService.savingsRate(184000));   // 368,00 → 365,00
        assertEquals(1000, AnalysisService.savingsRate(2000));      // 4,00 → mindestens 10,00
        assertEquals(800, AnalysisService.savingsRate(800));        // nie mehr als frei verfügbar
    }

    // ---------------------------------------------------------------- Hilfen

    private RegisteredUser withSalary(long cents) throws Exception {
        RegisteredUser u = registerAndVerify();
        mvc.perform(put("/api/users/me/salary").header("Authorization", bearer(u.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlySalaryCents\":" + cents + "}"))
                .andExpect(status().isOk());
        return u;
    }

    private void fixedCost(RegisteredUser u, String name, long cents, String category) throws Exception {
        mvc.perform(post("/api/fixed-costs").header("Authorization", bearer(u.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", name, "amountCents", cents, "category", category))))
                .andExpect(status().isCreated());
    }

    private void buy(RegisteredUser u, String merchant, String product, String key) throws Exception {
        Long productId = jdbc.queryForObject("""
                SELECT p.id FROM product p JOIN merchant m ON m.id = p.merchant_id
                 WHERE m.name = ? AND p.name = ?""", Long.class, merchant, product);
        mvc.perform(post("/api/shop/purchases").header("Authorization", bearer(u.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + productId + ",\"idempotencyKey\":\"fa1-" + u.userId() + "-" + key + "\"}"))
                .andExpect(status().is2xxSuccessful());
    }

    // eine Kartenzahlung bei diesem Händler einen Monat zurückdatieren
    private void moveOneToPreviousMonth(RegisteredUser u, String description) {
        jdbc.update("""
                UPDATE booking SET booked_at = booked_at - INTERVAL '1 month'
                 WHERE id = (SELECT b.id FROM booking b JOIN booking_line bl ON bl.booking_id = b.id
                              WHERE bl.account_id = ? AND b.description LIKE ? ORDER BY b.id LIMIT 1)""",
                mainAccountId(u.userId()), "%" + description + "%");
    }

    private JsonNode analysis(RegisteredUser u, YearMonth month) throws Exception {
        var req = get("/api/analysis").header("Authorization", bearer(u.accessToken()));
        if (month != null) {
            req = req.param("month", month.toString());
        }
        return read(mvc.perform(req).andExpect(status().isOk()));
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static JsonNode suggestion(JsonNode analysis, String type) {
        for (JsonNode s : analysis.get("suggestions")) {
            if (type.equals(s.get("type").asText())) {
                return s;
            }
        }
        return null;
    }
}
