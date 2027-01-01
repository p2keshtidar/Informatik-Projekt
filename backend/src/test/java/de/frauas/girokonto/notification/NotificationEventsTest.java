package de.frauas.girokonto.notification;

import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §5 Benachrichtigungen (NB1): Geldeingang, ausgeführte Zahlungen, Fehl-Logins, Limit-Überschreitungen
class NotificationEventsTest extends IntegrationTestBase {

    private static final String WRONG = "Falsch!Passwort9";

    @Autowired
    private JdbcTemplate jdbc;

    private RegisteredUser anna;
    private RegisteredUser ben;

    @BeforeEach
    void zweiNutzer() throws Exception {
        anna = registerAndVerify();
        ben = registerAndVerify();
        jdbc.update("UPDATE app_user SET first_name = 'Anna', last_name = 'Adler' WHERE id = ?", anna.userId());
        jdbc.update("UPDATE app_user SET first_name = 'Ben', last_name = 'Birnbaum' WHERE id = ?", ben.userId());
    }

    // ---------------------------------------------------------------- Überweisung

    @Test
    void ueberweisungGibtEmpfaengerGeldeingangUndAbsenderBestaetigung() throws Exception {
        long bookingId = json.readTree(ueberweise(anna, ben.email(), 2_500, UUID.randomUUID().toString())
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("bookingId").asLong();

        // Ben sieht den Geldeingang in der App (mit Buchung, ungelesen)
        mvc.perform(get("/api/notifications").header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("MONEY_IN"))
                .andExpect(jsonPath("$[0].title").value("Geldeingang: +25,00 €"))
                .andExpect(jsonPath("$[0].body").value("Anna Adler hat dir 25,00 € überwiesen: „Miete“"))
                .andExpect(jsonPath("$[0].bookingId").value(bookingId))
                .andExpect(jsonPath("$[0].read").value(false));

        assertEquals(List.of("TRANSFER_SENT"), types(anna));
        assertEquals("25,00 € an Ben Birnbaum: „Miete“", lastBody(anna, "TRANSFER_SENT"));
        assertEquals(bookingId, jdbc.queryForObject(
                "SELECT booking_id FROM notification WHERE user_id = ? AND type = 'TRANSFER_SENT'", Long.class,
                anna.userId()));
    }

    @Test
    void gleicheUeberweisungNochmalGibtKeineZweiteNachricht() throws Exception {
        String key = UUID.randomUUID().toString();
        ueberweise(anna, ben.email(), 1_000, key).andExpect(status().isOk());
        ueberweise(anna, ben.email(), 1_000, key).andExpect(status().isOk());   // Doppelklick

        assertEquals(1, count(ben, "MONEY_IN"));
        assertEquals(1, count(anna, "TRANSFER_SENT"));
    }

    @Test
    void abgelehnteUeberweisungOhneDeckungGibtKeineNachricht() throws Exception {
        ueberweise(anna, ben.email(), 2_000_000, UUID.randomUUID().toString()).andExpect(status().isBadRequest());

        assertEquals(List.of(), types(anna));
        assertEquals(List.of(), types(ben));
    }

    // ---------------------------------------------------------------- Limit-Überschreitung

    @Test
    void tageslimitUeberweisungWarntTrotz400UndNurEinmalAmTag() throws Exception {
        ueberweise(anna, ben.email(), 500_001, UUID.randomUUID().toString())   // Limit 5.000 €
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Tageslimit")));
        ueberweise(anna, ben.email(), 500_001, UUID.randomUUID().toString()).andExpect(status().isBadRequest());

        assertEquals(1, count(anna, "LIMIT_EXCEEDED"));   // zweiter Versuch: keine zweite Warnung
        assertEquals("Tageslimit für Überweisungen erreicht", lastTitle(anna, "LIMIT_EXCEEDED"));
        assertTrue(lastBody(anna, "LIMIT_EXCEEDED").contains("5.000,01 €"));
        assertEquals(0, count(ben, "MONEY_IN"));          // Überweisung selbst ist nicht gebucht
    }

    @Test
    void kartenlimitImShopWarnt() throws Exception {
        jdbc.update("UPDATE card SET daily_limit_cents = 5000 WHERE user_id = ?", anna.userId());   // 50 €
        kaufe(anna, "REWE", "Wocheneinkauf", null).andExpect(status().isCreated());   // 45 €
        kaufe(anna, "REWE", "Wocheneinkauf", null).andExpect(status().isBadRequest());

        assertEquals(1, count(anna, "LIMIT_EXCEEDED"));
        assertEquals("Tageslimit der Karte erreicht", lastTitle(anna, "LIMIT_EXCEEDED"));
        assertEquals(1, count(anna, "PAYMENT"));          // nur der erste Kauf ist durchgegangen
        assertEquals("Kartenzahlung", lastTitle(anna, "PAYMENT"));
        assertEquals("45,00 € bei REWE · Wocheneinkauf", lastBody(anna, "PAYMENT"));
    }

    @Test
    void eingeschraenktesMitgliedUeberLimitWirdGewarnt() throws Exception {
        long konto = gemeinschaftskontoMitBenRestricted();

        kaufe(ben, "REWE", "Wocheneinkauf", konto).andExpect(status().isCreated());     // 45 € von 50 €
        kaufe(ben, "REWE", "Wocheneinkauf", konto).andExpect(status().isBadRequest());

        assertEquals(1, count(ben, "LIMIT_EXCEEDED"));
        assertEquals("Tageslimit im Gemeinschaftskonto erreicht", lastTitle(ben, "LIMIT_EXCEEDED"));
        assertTrue(lastBody(ben, "LIMIT_EXCEEDED").contains("„Familie“"));
        assertEquals("Zahlung vom Gemeinschaftskonto", lastTitle(ben, "PAYMENT"));
    }

    // ---------------------------------------------------------------- Fehl-Logins

    @Test
    void ersterFehlversuchWarntEinmalSperreWarntNochmal() throws Exception {
        for (int i = 0; i < 4; i++) {
            login(anna.email(), WRONG).andExpect(status().isUnauthorized());
        }
        assertEquals(1, count(anna, "LOGIN_FAILED"));    // nicht bei jedem Versuch
        assertEquals(0, count(anna, "LOGIN_LOCKED"));

        login(anna.email(), WRONG).andExpect(status().isLocked());
        assertEquals(1, count(anna, "LOGIN_LOCKED"));
        assertTrue(lastBody(anna, "LOGIN_LOCKED").contains("5 Minuten"));

        // nach der Sperre zählt eine neue Reihe → wieder eine Warnung beim ersten Fehlversuch
        jdbc.update("UPDATE app_user SET locked_until = NULL WHERE id = ?", anna.userId());
        login(anna.email(), WRONG).andExpect(status().isUnauthorized());
        assertEquals(2, count(anna, "LOGIN_FAILED"));
    }

    @Test
    void richtigesPasswortGibtKeineWarnung() throws Exception {
        login(anna.email(), PASSWORD).andExpect(status().isPreconditionRequired());
        assertEquals(0, count(anna, "LOGIN_FAILED"));
    }

    @Test
    void unbekannteEmailGibtKeineNachricht() throws Exception {
        long vorher = jdbc.queryForObject("SELECT COUNT(*) FROM notification", Long.class);
        login("niemand-" + UUID.randomUUID() + "@test.de", WRONG).andExpect(status().isUnauthorized());
        assertEquals(vorher, jdbc.queryForObject("SELECT COUNT(*) FROM notification", Long.class));
    }

    // ---------------------------------------------------------------- Hilfsmethoden

    private ResultActions ueberweise(RegisteredUser from, String recipient, long cents, String key) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("recipient", recipient);
        body.put("amountCents", cents);
        body.put("purpose", "Miete");
        body.put("idempotencyKey", key);
        return mvc.perform(post("/api/transfers").header("Authorization", bearer(from.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions kaufe(RegisteredUser u, String merchant, String product, Long accountId) throws Exception {
        long productId = jdbc.queryForObject("""
                SELECT p.id FROM product p JOIN merchant m ON m.id = p.merchant_id
                 WHERE m.name = ? AND p.name = ?""", Long.class, merchant, product);
        Map<String, Object> req = new HashMap<>();
        req.put("productId", productId);
        req.put("idempotencyKey", UUID.randomUUID().toString());
        req.put("accountId", accountId);
        return mvc.perform(post("/api/shop/purchases").header("Authorization", bearer(u.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(req)));
    }

    // Anna legt "Familie" (Modell B) an, Ben ist RESTRICTED mit 50 €/Tag, 200 € eingezahlt
    private long gemeinschaftskontoMitBenRestricted() throws Exception {
        String created = mvc.perform(post("/api/shared-accounts").header("Authorization", bearer(anna.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Familie", "model", "B"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long konto = json.readTree(created).get("id").asLong();
        mvc.perform(post("/api/shared-accounts/{id}/members", konto).header("Authorization", bearer(anna.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipient\":\"" + ben.email() + "\",\"role\":\"RESTRICTED\",\"dailyLimitCents\":5000}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/shared-accounts/{id}/invitation", konto).header("Authorization", bearer(ben.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"accept\": true}")).andExpect(status().isOk());
        mvc.perform(post("/api/shared-accounts/{id}/deposit", konto).header("Authorization", bearer(anna.accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amountCents\":20000,\"idempotencyKey\":\"d1\"}")).andExpect(status().isOk());
        return konto;
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", password))));
    }

    // Typen der Nachrichten dieses Nutzers (ohne die vom Gemeinschaftskonto), älteste zuerst
    private List<String> types(RegisteredUser u) {
        return jdbc.queryForList("""
                SELECT type FROM notification WHERE user_id = ? AND type NOT LIKE 'SHARED%'
                 ORDER BY id""", String.class, u.userId());
    }

    private int count(RegisteredUser u, String type) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE user_id = ? AND type = ?",
                Integer.class, u.userId(), type);
    }

    private String lastTitle(RegisteredUser u, String type) {
        return jdbc.queryForObject("SELECT title FROM notification WHERE user_id = ? AND type = ? ORDER BY id DESC LIMIT 1",
                String.class, u.userId(), type);
    }

    private String lastBody(RegisteredUser u, String type) {
        return jdbc.queryForObject("SELECT body FROM notification WHERE user_id = ? AND type = ? ORDER BY id DESC LIMIT 1",
                String.class, u.userId(), type);
    }
}
