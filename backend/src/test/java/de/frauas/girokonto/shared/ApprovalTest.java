package de.frauas.girokonto.shared;

import com.fasterxml.jackson.databind.JsonNode;
import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §3.3 Modell A mit 3 Mitinhabern: Anfrage, alle stimmen zu, Ablehnung, Zurücknehmen, 7 Tage, Austritt
class ApprovalTest extends IntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    private RegisteredUser anna;
    private RegisteredUser ben;
    private RegisteredUser cem;
    private long konto;

    @BeforeEach
    void dreiMitinhaber() throws Exception {
        anna = registerAndVerify();
        ben = registerAndVerify();
        cem = registerAndVerify();
        konto = anlegen(anna, "WG", "A");
        // erst allein (keine Anfrage nötig) Ben einladen, dann mit 2 Personen Cem per Anfrage
        einladen(anna, ben);
        annehmen(ben);
        long r = id(antrag(anna, "ADD_MEMBER", Map.of("recipient", cem.email())).andExpect(status().isCreated()));
        abstimmen(ben, r, "approve").andExpect(jsonPath("$.status").value("APPROVED"));
        annehmen(cem);
    }

    @Test
    void alleDreiMuessenZustimmen() throws Exception {
        long r = id(antrag(anna, "CHANGE_MODEL", Map.of("newModel", "B")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.approvals").value(1))
                .andExpect(jsonPath("$.needed").value(3))
                .andExpect(jsonPath("$.canCancel").value(true)));

        abstimmen(ben, r, "approve").andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.approvals").value(2));
        abstimmen(ben, r, "approve").andExpect(status().isConflict());   // doppelt
        abstimmen(cem, r, "approve").andExpect(jsonPath("$.status").value("APPROVED"));

        assertEquals("B", jdbc.queryForObject("SELECT share_model FROM account WHERE id = ?", String.class, konto));
        assertEquals(3, count("SELECT COUNT(*) FROM account_member WHERE account_id = ? AND role = 'ADMIN'", konto));
        // Benachrichtigung an Ben + Cem beim Absenden (§5)
        assertEquals(1, count("SELECT COUNT(*) FROM notification WHERE user_id = ? AND approval_request_id = ? "
                + "AND type = 'APPROVAL_REQUEST'", ben.userId(), r));
    }

    @Test
    void einmalAblehnenReicht() throws Exception {
        long r = id(antrag(anna, "REMOVE_MEMBER", Map.of("targetUserId", cem.userId())));
        abstimmen(cem, r, "reject").andExpect(jsonPath("$.status").value("REJECTED"));
        abstimmen(ben, r, "approve").andExpect(status().isConflict());
        assertEquals(3, aktive());
    }

    @Test
    void nurEineOffeneAnfrageUndZuruecknehmen() throws Exception {
        long r = id(antrag(anna, "CHANGE_MODEL", Map.of("newModel", "B")));
        antrag(ben, "CLOSE", Map.of()).andExpect(status().isConflict());
        abstimmen(ben, r, "cancel").andExpect(status().isForbidden());   // nur Anna darf zurücknehmen
        abstimmen(anna, r, "cancel").andExpect(jsonPath("$.status").value("CANCELLED"));
        antrag(ben, "CLOSE", Map.of()).andExpect(status().isCreated());
    }

    @Test
    void nachSiebenTagenAbgelaufen() throws Exception {
        long r = id(antrag(anna, "CHANGE_MODEL", Map.of("newModel", "B")));
        jdbc.update("""
                UPDATE approval_request SET created_at = now() - INTERVAL '8 days',
                       expires_at = now() - INTERVAL '1 day' WHERE id = ?""", r);
        abstimmen(ben, r, "approve").andExpect(status().isConflict());
        mvc.perform(get("/api/shared-accounts/{id}/requests", konto).header("Authorization", bearer(cem.accessToken())))
                .andExpect(jsonPath("$[?(@.id == " + r + ")].status").value("EXPIRED"))
                .andExpect(jsonPath("$[?(@.id == " + r + ")].canVote").value(false));
    }

    @Test
    void austrittMitZustimmungUndAufloesungNurBeiNull() throws Exception {
        long r = id(antrag(cem, "LEAVE", Map.of()));
        abstimmen(anna, r, "approve");
        abstimmen(ben, r, "approve").andExpect(jsonPath("$.status").value("APPROVED"));
        assertEquals(2, aktive());

        // jetzt zu zweit: Bens Austritt = Auflösung → nur bei 0 €
        einzahlen(anna, 5_000);
        antrag(ben, "LEAVE", Map.of()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(ApprovalService.NOT_EMPTY));
        antrag(anna, "CLOSE", Map.of()).andExpect(status().isBadRequest());
    }

    @Test
    void modellBAdminEntferntMitglied() throws Exception {
        long r = id(antrag(anna, "CHANGE_MODEL", Map.of("newModel", "B")));
        abstimmen(ben, r, "approve");
        abstimmen(cem, r, "approve");
        // Modell B: keine Anfragen mehr, Admin entfernt direkt
        antrag(anna, "CLOSE", Map.of()).andExpect(status().isBadRequest());
        mvc.perform(delete("/api/shared-accounts/{id}/members/{u}", konto, cem.userId())
                        .header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/shared-accounts/{id}/members/{u}", konto, ben.userId())
                        .header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isNoContent());   // selbst austreten
        assertEquals(1, aktive());
    }

    // ---------------------------------------------------------------- Hilfen

    private ResultActions antrag(RegisteredUser u, String action, Map<String, Object> extra) throws Exception {
        Map<String, Object> body = new HashMap<>(extra);
        body.put("action", action);
        return mvc.perform(post("/api/shared-accounts/{id}/requests", konto).header("Authorization", bearer(u.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions abstimmen(RegisteredUser u, long request, String what) throws Exception {
        return mvc.perform(post("/api/shared-accounts/{id}/requests/{r}/" + what, konto, request)
                .header("Authorization", bearer(u.accessToken())));
    }

    private long id(ResultActions result) throws Exception {
        JsonNode dto = json.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        return dto.get("id").asLong();
    }

    private long anlegen(RegisteredUser u, String name, String model) throws Exception {
        return id(mvc.perform(post("/api/shared-accounts").header("Authorization", bearer(u.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", name, "model", model))))
                .andExpect(status().isCreated()));
    }

    private void einladen(RegisteredUser u, RegisteredUser who) throws Exception {
        mvc.perform(post("/api/shared-accounts/{id}/members", konto).header("Authorization", bearer(u.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"recipient\":\"" + who.email() + "\"}"))
                .andExpect(status().isOk());
    }

    private void annehmen(RegisteredUser u) throws Exception {
        mvc.perform(post("/api/shared-accounts/{id}/invitation", konto).header("Authorization", bearer(u.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accept\": true}"))
                .andExpect(status().isOk());
    }

    private void einzahlen(RegisteredUser u, long cents) throws Exception {
        mvc.perform(post("/api/shared-accounts/{id}/deposit", konto).header("Authorization", bearer(u.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("amountCents", cents,
                                "idempotencyKey", UUID.randomUUID().toString()))))
                .andExpect(status().isOk());
    }

    private int aktive() {
        return count("SELECT COUNT(*) FROM account_member WHERE account_id = ? AND status = 'ACTIVE'", konto);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }
}
