package de.frauas.girokonto.savings;

import com.fasterxml.jackson.databind.JsonNode;
import de.frauas.girokonto.IntegrationTestBase;
import de.frauas.girokonto.sim.SalaryJob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §3.2 Sparplan anlegen, Rate im Monatslauf, Musterdepot, auflösen
class SavingsPlanTest extends IntegrationTestBase {

    private static final long START = 1_000_000L;
    private static final YearMonth NEXT = YearMonth.now(ZoneId.of("Europe/Berlin")).plusMonths(1);

    @Autowired
    private SavingsRateJob rateJob;

    @Autowired
    private FundPriceJob priceJob;

    @Autowired
    private SalaryJob salaryJob;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private PriceChange priceChange;

    // Kurse auf einen festen Stand: nur der Startmonat, 100,00 € je Fonds
    @BeforeEach
    @AfterEach
    void kurseZuruecksetzen() {
        jdbc.update("DELETE FROM fund_price WHERE period <> (SELECT MIN(period) FROM fund_price)");
        jdbc.update("UPDATE fund_price SET price_cents = 10000");
    }

    @Test
    void anlegenGibtEigenesSparkonto() throws Exception {
        RegisteredUser anna = registerAndVerify();

        JsonNode plan = create(anna, 100_000, 10_000, "BALANCED");

        assertEquals("ACTIVE", plan.get("status").asText());
        assertEquals(0, plan.get("totalCents").asLong());
        mvc.perform(get("/api/accounts").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$[1].type").value("SAVINGS"))
                .andExpect(jsonPath("$[1].name").value("Sparplan Urlaub"));
        mvc.perform(get("/api/savings").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$[0].name").value("Urlaub"))
                .andExpect(jsonPath("$[0].positions.length()").value(2));
    }

    @Test
    void rateWirdGebuchtUndAnteileGerundet() throws Exception {
        RegisteredUser anna = registerAndVerify();
        JsonNode plan = create(anna, 100_000, 10_000, "BOLD");
        jdbc.update("UPDATE fund_price SET price_cents = 3333");   // 33,33 €

        rateJob.run(NEXT);
        rateJob.run(NEXT);   // gleicher Monat noch einmal → nichts

        // 60 € Depot → je Fonds 30 € / 33,33 € = 0,90009 → 0,9001 Anteile
        assertEquals(START - 10_000, accountRepository.balanceOf(mainAccountId(anna.userId())));
        JsonNode p = plan(anna, plan.get("id").asLong());
        assertEquals(4_000, p.get("savedCents").asLong());
        assertEquals(0, new BigDecimal("0.9001").compareTo(p.get("positions").get(0).get("units").decimalValue()));
        assertEquals(0, new BigDecimal("0.9001").compareTo(p.get("positions").get(1).get("units").decimalValue()));
        assertEquals(6_000, p.get("depotValueCents").asLong());   // 0,9001 × 33,33 = 30,00 je Fonds
        assertEquals(10, p.get("progressPercent").asInt());
        assertEquals(1, count("SELECT COUNT(*) FROM booking_line bl JOIN booking b ON b.id = bl.booking_id "
                + "WHERE b.type = 'SAVINGS_RATE' AND bl.account_id = ? AND bl.category = 'Sparen'",
                mainAccountId(anna.userId())));
    }

    @Test
    void ohneDeckungSkippedUndNaechsterMonatWieder() throws Exception {
        RegisteredUser anna = registerAndVerify();
        JsonNode plan = create(anna, 5_000_000, 2_000_000, "CAUTIOUS");   // Rate 20.000 € > 10.000 € Guthaben
        long planId = plan.get("id").asLong();

        rateJob.run(NEXT);

        assertEquals(START, accountRepository.balanceOf(mainAccountId(anna.userId())));
        assertEquals("SKIPPED", jdbc.queryForObject(
                "SELECT status FROM savings_execution WHERE plan_id = ? AND period = ?", String.class, planId,
                NEXT.toString()));
        mvc.perform(get("/api/notifications").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$[0].type").value("SAVINGS_SKIPPED"))
                .andExpect(jsonPath("$[0].title").value("Sparrate ausgesetzt"));

        // nächster Monat: Gehalt kommt zuerst (order 10), dann reicht es für die Rate (order 20)
        jdbc.update("UPDATE app_user SET monthly_salary_cents = 1000000 WHERE id = ?", anna.userId());
        salaryJob.run(NEXT.plusMonths(1));
        rateJob.run(NEXT.plusMonths(1));

        assertEquals(START + 1_000_000 - 2_000_000, accountRepository.balanceOf(mainAccountId(anna.userId())));
        assertEquals("EXECUTED", jdbc.queryForObject(
                "SELECT status FROM savings_execution WHERE plan_id = ? AND period = ?", String.class, planId,
                NEXT.plusMonths(1).toString()));
        jdbc.update("UPDATE app_user SET monthly_salary_cents = 0 WHERE id = ?", anna.userId());
    }

    @Test
    void kursNieUnterEinemCentImMonatslauf() {
        jdbc.update("UPDATE fund_price SET price_cents = 1");
        when(priceChange.next()).thenReturn(-0.9);

        priceJob.run(NEXT);

        assertEquals(2, count("SELECT COUNT(*) FROM fund_price WHERE period = ? AND price_cents = 1", NEXT.toString()));
    }

    @Test
    void auflösenBuchtSparguthabenUndVerkaufserloesZurueck() throws Exception {
        RegisteredUser anna = registerAndVerify();
        JsonNode plan = create(anna, 100_000, 10_000, "BOLD");
        long planId = plan.get("id").asLong();
        jdbc.update("UPDATE fund_price SET price_cents = 3333");
        rateJob.run(NEXT);

        // Kurs steigt auf 40,00 €: 0,9001 × 40,00 = 36,00 je Fonds → Depot 72,00 € + Spar 40,00 € = 112,00 €
        when(priceChange.next()).thenReturn(0.2001);   // 33,33 × 1,2001 = 40,00
        priceJob.run(NEXT);

        mvc.perform(delete("/api/savings/{id}", planId).header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paidOutCents").value(11_200))
                .andExpect(jsonPath("$.newMainBalanceCents").value(START - 10_000 + 11_200));

        assertEquals(0, accountRepository.balanceOf(plan.get("accountId").asLong()));
        mvc.perform(get("/api/accounts").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$.length()").value(1));   // Sparkonto ist zu
        mvc.perform(get("/api/savings").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(delete("/api/savings/{id}", planId).header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isBadRequest());
        assertEquals(1, count("SELECT COUNT(*) FROM booking WHERE type = 'SAVINGS_PAYOUT' "
                + "AND idempotency_key = ?", "savings-close-" + planId));
    }

    @Test
    void fremderPlanGibt403UnbekannterGibt404() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        long planId = create(anna, 100_000, 10_000, "BOLD").get("id").asLong();

        mvc.perform(get("/api/savings/{id}", planId).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/savings/{id}", planId).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/savings/{id}", 999_999).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isNotFound());
    }

    @Test
    void ungueltigeEingabenGeben400() throws Exception {
        RegisteredUser anna = registerAndVerify();
        for (String body : new String[]{
                "{\"name\":\"X\",\"targetCents\":100000,\"monthlyRateCents\":10000,\"executionDay\":29,\"riskLevel\":\"BOLD\"}",
                "{\"name\":\"X\",\"targetCents\":100000,\"monthlyRateCents\":10000,\"executionDay\":1,\"riskLevel\":\"WILD\"}",
                "{\"name\":\"X\",\"targetCents\":4999,\"monthlyRateCents\":1000,\"executionDay\":1,\"riskLevel\":\"BOLD\"}",
                "{\"name\":\"\",\"targetCents\":100000,\"monthlyRateCents\":10000,\"executionDay\":1,\"riskLevel\":\"BOLD\"}"}) {
            mvc.perform(post("/api/savings").header("Authorization", bearer(anna.accessToken()))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/savings").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- Hilfsmethoden

    private JsonNode create(RegisteredUser user, long target, long rate, String risk) throws Exception {
        String body = mvc.perform(post("/api/savings").header("Authorization", bearer(user.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Urlaub\",\"targetCents\":" + target + ",\"monthlyRateCents\":" + rate
                                + ",\"executionDay\":15,\"riskLevel\":\"" + risk + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body);
    }

    private JsonNode plan(RegisteredUser user, long planId) throws Exception {
        String body = mvc.perform(get("/api/savings/{id}", planId).header("Authorization", bearer(user.accessToken())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode node = json.readTree(body);
        assertTrue(node.get("positions").isArray());
        return node;
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }
}
