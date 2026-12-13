package de.frauas.girokonto.shared;

import com.fasterxml.jackson.databind.JsonNode;
import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §3.3 Gemeinschaftskonten (GK1): Modell A und B, Einladung, Einzahlen, Überweisen, Tageslimit, Auflösen
class SharedAccountTest extends IntegrationTestBase {

    private static final long START = 1_000_000L;   // 10.000,00 € Startguthaben

    private RegisteredUser anna;
    private RegisteredUser ben;
    private RegisteredUser cem;

    @BeforeEach
    void dreiNutzer() throws Exception {
        anna = registerAndVerify();
        ben = registerAndVerify();
        cem = registerAndVerify();
    }

    // ---------------------------------------------------------------- Modell A

    @Test
    void modellAMitDreiPersonen() throws Exception {
        long id = anlegen(anna, "WG-Kasse", "A");
        einladen(anna, id, ben.email()).andExpect(status().isOk());
        annehmen(ben, id);

        // ab 2 Mitinhabern braucht Einladen die Zustimmung aller (kommt in GK2)
        einladen(ben, id, cem.email())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(SharedAccountService.NEEDS_APPROVAL));

        einzahlen(anna, id, 30_000).andExpect(jsonPath("$.balanceCents").value(30_000));
        einzahlen(ben, id, 20_000).andExpect(jsonPath("$.balanceCents").value(50_000));
        assertEquals(START - 20_000, accountRepository.balanceOf(mainAccountId(ben.userId())));

        // jeder Mitinhaber darf überweisen, auch zurück aufs eigene Girokonto
        ueberweisen(ben, id, ben.email(), 5_000).andExpect(status().isOk());
        assertEquals(45_000, accountRepository.balanceOf(id));

        mvc.perform(get("/api/shared-accounts/" + id).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model").value("A"))
                .andExpect(jsonPath("$.myRole").value("CO_OWNER"))
                .andExpect(jsonPath("$.members.length()").value(2));
    }

    @Test
    void einladungAblehnenUndNichtMitgliedBekommt403() throws Exception {
        long id = anlegen(anna, "Urlaub", "A");
        einladen(anna, id, ben.email()).andExpect(status().isOk());

        // eingeladen, aber noch nicht angenommen: kein Zugriff auf Saldo und Umsätze
        mvc.perform(get("/api/shared-accounts/" + id).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/shared-accounts").header("Authorization", bearer(ben.accessToken())))
                .andExpect(jsonPath("$[0].myStatus").value("INVITED"))
                .andExpect(jsonPath("$[0].balanceCents").doesNotExist());

        mvc.perform(post("/api/shared-accounts/" + id + "/invitation").header("Authorization", bearer(ben.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accept\": false}"))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/accounts/" + id + "/bookings").header("Authorization", bearer(cem.accessToken())))
                .andExpect(status().isForbidden());
        einzahlen(cem, id, 100).andExpect(status().isForbidden());
    }

    @Test
    void mitgliedSiehtKontoImDashboardUndUmsaetze() throws Exception {
        long id = anlegen(anna, "Haushalt", "A");
        einladen(anna, id, ben.email());
        annehmen(ben, id);
        einzahlen(anna, id, 1_000);

        mvc.perform(get("/api/accounts").header("Authorization", bearer(ben.accessToken())))
                .andExpect(jsonPath("$[*].name", hasItem("Haushalt")));
        mvc.perform(get("/api/accounts/" + id + "/bookings").header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    // ---------------------------------------------------------------- Modell B

    @Test
    void modellBEingeschraenktNurBisTageslimit() throws Exception {
        long id = anlegen(anna, "Familie", "B");
        einladenAls(anna, id, ben.email(), "RESTRICTED", 2_000L).andExpect(status().isOk());
        annehmen(ben, id);
        einzahlen(anna, id, 50_000);

        ueberweisen(ben, id, cem.email(), 1_500).andExpect(status().isOk());
        ueberweisen(ben, id, cem.email(), 600)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Tageslimit")));

        // der Admin hat kein Limit
        ueberweisen(anna, id, cem.email(), 10_000).andExpect(status().isOk());
        assertEquals(START + 11_500, accountRepository.balanceOf(mainAccountId(cem.userId())));
    }

    @Test
    void nurAdminDarfEinladenUndLimitAendern() throws Exception {
        long id = anlegen(anna, "Familie", "B");
        einladenAls(anna, id, ben.email(), "RESTRICTED", 1_000L);
        annehmen(ben, id);

        einladenAls(ben, id, cem.email(), "RESTRICTED", 1_000L)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(SharedAccountService.ADMIN_ONLY));
        limit(ben, id, ben.userId(), 99_999).andExpect(status().isForbidden());

        limit(anna, id, ben.userId(), 5_000)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members[1].dailyLimitCents").value(5_000));
        ueberweisen(ben, id, cem.email(), 4_000).andExpect(status().isBadRequest());   // Konto ist noch leer
    }

    @Test
    void eingeschraenktOhneLimitGibt400() throws Exception {
        long id = anlegen(anna, "Familie", "B");
        einladenAls(anna, id, ben.email(), "RESTRICTED", null).andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- Auflösen

    @Test
    void aufloesenNurBeiNull() throws Exception {
        long id = anlegen(anna, "Party", "B");
        einzahlen(anna, id, 2_500);

        mvc.perform(delete("/api/shared-accounts/" + id).header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("leer")));

        ueberweisen(anna, id, anna.email(), 2_500).andExpect(status().isOk());
        mvc.perform(delete("/api/shared-accounts/" + id).header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/shared-accounts/" + id).header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isNotFound());
        assertEquals(START, accountRepository.balanceOf(mainAccountId(anna.userId())));
    }

    // ---------------------------------------------------------------- Hilfen

    private long anlegen(RegisteredUser u, String name, String model) throws Exception {
        String body = mvc.perform(post("/api/shared-accounts").header("Authorization", bearer(u.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", name, "model", model))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode dto = json.readTree(body);
        return dto.get("id").asLong();
    }

    private ResultActions einladen(RegisteredUser u, long id, String recipient) throws Exception {
        return einladenAls(u, id, recipient, null, null);
    }

    private ResultActions einladenAls(RegisteredUser u, long id, String recipient, String role, Long limit)
            throws Exception {
        Map<String, Object> req = new HashMap<>();
        req.put("recipient", recipient);
        req.put("role", role);
        req.put("dailyLimitCents", limit);
        return mvc.perform(post("/api/shared-accounts/" + id + "/members").header("Authorization", bearer(u.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(req)));
    }

    private void annehmen(RegisteredUser u, long id) throws Exception {
        mvc.perform(post("/api/shared-accounts/" + id + "/invitation").header("Authorization", bearer(u.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accept\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myStatus").value("ACTIVE"));
    }

    private ResultActions einzahlen(RegisteredUser u, long id, long cents) throws Exception {
        return mvc.perform(post("/api/shared-accounts/" + id + "/deposit").header("Authorization", bearer(u.accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("amountCents", cents,
                        "idempotencyKey", UUID.randomUUID().toString()))));
    }

    private ResultActions ueberweisen(RegisteredUser u, long id, String recipient, long cents) throws Exception {
        return mvc.perform(post("/api/shared-accounts/" + id + "/transfers").header("Authorization", bearer(u.accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("recipient", recipient, "amountCents", cents,
                        "purpose", "Test", "idempotencyKey", UUID.randomUUID().toString()))));
    }

    private ResultActions limit(RegisteredUser u, long id, Long memberId, long cents) throws Exception {
        return mvc.perform(put("/api/shared-accounts/" + id + "/members/" + memberId + "/limit")
                .header("Authorization", bearer(u.accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("dailyLimitCents", cents))));
    }
}
