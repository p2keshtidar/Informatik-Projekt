package de.frauas.girokonto.shop;

import com.fasterxml.jackson.databind.JsonNode;
import de.frauas.girokonto.IntegrationTestBase;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §3.1 Online-Shop: Kartenzahlung, Kategorie des Händlers, Abo + Kündigung, Monatslauf
class ShopTest extends IntegrationTestBase {

    private static final long START = 1_000_000L;
    private static final YearMonth NEXT = YearMonth.now(ZoneId.of("Europe/Berlin")).plusMonths(1);

    @Autowired
    private SubscriptionJob subscriptionJob;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private BookingService bookingService;
    @Autowired
    private ShopService shopService;

    @Test
    void haendlerMitKategorieUndProdukte() throws Exception {
        RegisteredUser anna = registerAndVerify();

        mvc.perform(get("/api/shop/merchants").header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("REWE"))
                .andExpect(jsonPath("$[0].category").value("Lebensmittel"));

        mvc.perform(get("/api/shop/merchants/{id}/products", merchantId("Netflix"))
                        .header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$[0].priceCents").value(1000))
                .andExpect(jsonPath("$[0].subscription").value(true));

        mvc.perform(get("/api/shop/merchants/{id}/products", 999_999).header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isNotFound());
    }

    @Test
    void reweKaufBuchtMitKategorieLebensmittel() throws Exception {
        RegisteredUser anna = registerAndVerify();

        buy(anna, productId("REWE", "Wocheneinkauf"), "k1")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.newBalanceCents").value(START - 4_500))
                .andExpect(jsonPath("$.subscriptionId").doesNotExist());
        buy(anna, productId("REWE", "Wocheneinkauf"), "k1") // doppelt getippt → keine zweite Buchung
                .andExpect(status().isCreated());

        Long konto = mainAccountId(anna.userId());
        assertEquals(START - 4_500, accountRepository.balanceOf(konto));
        assertEquals(1, count("""
                SELECT COUNT(*) FROM booking_line bl JOIN booking b ON b.id = bl.booking_id
                WHERE b.type = 'CARD' AND bl.account_id = ? AND bl.category = 'Lebensmittel'""", konto));
    }

    @Test
    void ohneDeckungGibt400() throws Exception {
        RegisteredUser anna = registerAndVerify();
        Long konto = mainAccountId(anna.userId());
        // Guthaben bis auf 10 € wegbuchen (Gegenkonto HAENDLER, Summe 0)
        bookingService.book(BookingType.INTERNAL, "Test: Konto leeren", "leer-" + konto, null,
                new Line(konto, -(START - 1_000), null), new Line(shopService.merchantAccountId(), START - 1_000, null));

        buy(anna, productId("REWE", "Wocheneinkauf"), "k1").andExpect(status().isBadRequest()); // 45 € > 10 €

        assertEquals(1_000, accountRepository.balanceOf(konto));
    }

    @Test
    void kartenlimitUndGesperrteKarteGeben400() throws Exception {
        RegisteredUser anna = registerAndVerify();
        jdbc.update("UPDATE card SET daily_limit_cents = 5000 WHERE user_id = ?", anna.userId()); // 50 €
        buy(anna, productId("Amazon", "Kopfhörer"), "k1").andExpect(status().isBadRequest()); // 59,99 €

        jdbc.update("UPDATE card SET daily_limit_cents = 100000, status = 'LOCKED' WHERE user_id = ?", anna.userId());
        buy(anna, productId("REWE", "Getränke"), "k2").andExpect(status().isBadRequest());

        assertEquals(START, accountRepository.balanceOf(mainAccountId(anna.userId())));
    }

    @Test
    void netflixAboWirdJedenMonatEinmalAbgebucht() throws Exception {
        RegisteredUser anna = registerAndVerify();
        Long konto = mainAccountId(anna.userId());

        long aboId = json(buy(anna, productId("Netflix", "Standard-Abo"), "k1").andExpect(status().isCreated()))
                .get("subscriptionId").asLong();
        assertEquals(START - 1_000, accountRepository.balanceOf(konto));
        buy(anna, productId("Netflix", "Standard-Abo"), "k2").andExpect(status().isConflict()); // schon aktiv

        subscriptionJob.run(YearMonth.now(ZoneId.of("Europe/Berlin"))); // dieser Monat ist schon bezahlt
        subscriptionJob.run(NEXT);
        subscriptionJob.run(NEXT); // gleicher Monat 2× → 1 Abbuchung
        assertEquals(START - 2_000, accountRepository.balanceOf(konto));
        assertEquals(2, count("""
                SELECT COUNT(*) FROM booking_line bl JOIN booking b ON b.id = bl.booking_id
                WHERE b.type = 'SUBSCRIPTION' AND bl.account_id = ? AND bl.category = 'Abonnements'""", konto));

        mvc.perform(delete("/api/shop/subscriptions/{id}", aboId).header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        subscriptionJob.run(NEXT.plusMonths(1));
        assertEquals(START - 2_000, accountRepository.balanceOf(konto)); // gekündigt → nichts mehr

        mvc.perform(get("/api/shop/subscriptions").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$[0].merchant").value("Netflix"))
                .andExpect(jsonPath("$[0].status").value("CANCELLED"));
    }

    @Test
    void aboOhneDeckungWirdAusgesetzt() throws Exception {
        RegisteredUser anna = registerAndVerify();
        long aboId = json(buy(anna, productId("Netflix", "Standard-Abo"), "k1")).get("subscriptionId").asLong();
        jdbc.update("UPDATE subscription SET monthly_cents = 5000000 WHERE id = ?", aboId); // 50.000 € > Guthaben

        subscriptionJob.run(NEXT);

        assertEquals("SKIPPED", jdbc.queryForObject(
                "SELECT status FROM subscription_execution WHERE subscription_id = ? AND period = ?",
                String.class, aboId, NEXT.toString()));
        mvc.perform(get("/api/notifications").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$[0].type").value("SUBSCRIPTION_SKIPPED"));
    }

    @Test
    void fremdesAboKuendigenGibt403() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        long aboId = json(buy(anna, productId("Netflix", "Standard-Abo"), "k1")).get("subscriptionId").asLong();

        mvc.perform(delete("/api/shop/subscriptions/{id}", aboId).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/shop/subscriptions/{id}", 999_999).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/shop/purchases").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- Hilfsmethoden

    private ResultActions buy(RegisteredUser user, long productId, String key) throws Exception {
        return mvc.perform(post("/api/shop/purchases").header("Authorization", bearer(user.accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":" + productId + ",\"idempotencyKey\":\"" + key + "\"}"));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private long merchantId(String name) {
        return jdbc.queryForObject("SELECT id FROM merchant WHERE name = ?", Long.class, name);
    }

    private long productId(String merchant, String product) {
        return jdbc.queryForObject("""
                SELECT p.id FROM product p JOIN merchant m ON m.id = p.merchant_id
                WHERE m.name = ? AND p.name = ?""", Long.class, merchant, product);
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }
}
