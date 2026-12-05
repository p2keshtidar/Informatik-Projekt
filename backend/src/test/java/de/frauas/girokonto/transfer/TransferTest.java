package de.frauas.girokonto.transfer;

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

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §2 Überweisung: POST /api/transfers/check und POST /api/transfers
class TransferTest extends IntegrationTestBase {

    private static final long START = 1_000_000L;   // 10.000,00 € Startguthaben

    @Autowired
    private JdbcTemplate jdbc;

    private RegisteredUser anna;
    private RegisteredUser ben;
    private Long annaKonto;
    private Long benKonto;

    @BeforeEach
    void zweiNutzer() throws Exception {
        anna = registerAndVerify();
        ben = registerAndVerify();
        annaKonto = mainAccountId(anna.userId());
        benKonto = mainAccountId(ben.userId());
        jdbc.update("UPDATE app_user SET first_name = 'Ben', last_name = 'Birnbaum' WHERE id = ?", ben.userId());
    }

    // ---------------------------------------------------------------- Empfänger finden

    @Test
    void perIban() throws Exception {
        ueberweise(benIban(), 2_500).andExpect(status().isOk());
        assertEquals(START + 2_500, accountRepository.balanceOf(benKonto));
    }

    @Test
    void perEmailEgalObGrossOderKlein() throws Exception {
        ueberweise(ben.email().toUpperCase(), 1_000).andExpect(status().isOk());
        assertEquals(START + 1_000, accountRepository.balanceOf(benKonto));
    }

    @Test
    void perTelefonMitLeerzeichen() throws Exception {
        String phone = jdbc.queryForObject("SELECT phone FROM app_user WHERE id = ?", String.class, ben.userId());
        String mitLeerzeichen = phone.substring(0, 4) + " " + phone.substring(4);
        ueberweise(mitLeerzeichen, 1_000).andExpect(status().isOk());
        assertEquals(START + 1_000, accountRepository.balanceOf(benKonto));
    }

    @Test
    void checkZeigtNameUndMaskierteIban() throws Exception {
        mvc.perform(post("/api/transfers/check").header("Authorization", bearer(anna.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("recipient", ben.email()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ben Birnbaum"))
                .andExpect(jsonPath("$.maskedIban").value(containsString("****")))
                .andExpect(jsonPath("$.maskedIban").value(org.hamcrest.Matchers.not(benIban())));
    }

    @Test
    void unbekannterEmpfaengerGibt404() throws Exception {
        ueberweise("niemand@nirgends.de", 100)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(RecipientResolver.NOT_FOUND));
        ueberweise("DE00123", 100).andExpect(status().isNotFound());
    }

    @Test
    void geloeschterNutzerIstNichtErreichbar() throws Exception {
        jdbc.update("UPDATE app_user SET deleted_at = now() WHERE id = ?", ben.userId());
        ueberweise(ben.email(), 100).andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- Sicherheitscheck

    @Test
    void anSichSelbstGibt400() throws Exception {
        ueberweise(anna.email(), 100)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Du kannst nicht an dich selbst überweisen"));
        mvc.perform(post("/api/transfers/check").header("Authorization", bearer(anna.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("recipient", anna.email()))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void betragNullOderNegativGibt400() throws Exception {
        ueberweise(ben.email(), 0).andExpect(status().isBadRequest());
        ueberweise(ben.email(), -500).andExpect(status().isBadRequest());
        assertEquals(START, accountRepository.balanceOf(annaKonto));
    }

    @Test
    void ohneDeckungGibt400() throws Exception {
        // 10.000 € sind da, das Tageslimit ist 5.000 € – also an zwei "Tagen" je 4.500 € an Carla
        RegisteredUser carla = registerAndVerify();
        for (int i = 0; i < 2; i++) {
            ueberweiseVon(anna, carla.email(), 450_000).andExpect(status().isOk());   // 9.000 € weg …
            verschiebeUeberweisungenAufGestern();                                   // … an zwei "Tagen"
        }
        ueberweise(ben.email(), 100_001)   // 1.000,01 € > 1.000,00 €
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Nicht genug Guthaben"));
        ueberweise(ben.email(), 100_000).andExpect(status().isOk());   // genau der Rest geht
        assertEquals(0, accountRepository.balanceOf(annaKonto));
    }

    @Test
    void ueberTageslimitGibt400() throws Exception {
        ueberweise(ben.email(), 300_000).andExpect(status().isOk());   // 3.000 €
        ueberweise(ben.email(), 200_001)                                // + 2.000,01 € > 5.000 €
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Tageslimit")));
        ueberweise(ben.email(), 200_000).andExpect(status().isOk());   // genau 5.000 € geht
    }

    // ---------------------------------------------------------------- Buchung

    @Test
    void gleicherKeyZweimalGibtEineBuchung() throws Exception {
        String key = UUID.randomUUID().toString();
        String erste = body(ueberweise(ben.email(), 1_234, key).andExpect(status().isOk()));
        String zweite = body(ueberweise(ben.email(), 1_234, key).andExpect(status().isOk()));

        assertEquals(json.readTree(erste).get("bookingId"), json.readTree(zweite).get("bookingId"));
        assertEquals(START - 1_234, accountRepository.balanceOf(annaKonto));
        assertEquals(START + 1_234, accountRepository.balanceOf(benKonto));
    }

    @Test
    void beideSaldenStimmenUndKategorieSonstiges() throws Exception {
        JsonNode result = json.readTree(body(ueberweise(ben.email(), 4_200).andExpect(status().isOk())));

        assertEquals(START - 4_200, result.get("newBalanceCents").asLong());
        assertEquals(START - 4_200, accountRepository.balanceOf(annaKonto));
        assertEquals(START + 4_200, accountRepository.balanceOf(benKonto));

        Long bookingId = result.get("bookingId").asLong();
        assertEquals("TRANSFER", jdbc.queryForObject("SELECT type FROM booking WHERE id = ?", String.class, bookingId));
        assertEquals("Miete", jdbc.queryForObject("SELECT description FROM booking WHERE id = ?", String.class,
                bookingId));
        assertEquals(2, jdbc.queryForObject(
                "SELECT COUNT(*) FROM booking_line WHERE booking_id = ? AND category = 'Sonstiges'",
                Integer.class, bookingId));
    }

    @Test
    void ohneTokenGibt401() throws Exception {
        mvc.perform(post("/api/transfers").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- Hilfsmethoden

    private ResultActions ueberweise(String recipient, long cents) throws Exception {
        return ueberweise(recipient, cents, UUID.randomUUID().toString());
    }

    private ResultActions ueberweise(String recipient, long cents, String key) throws Exception {
        return send(anna, recipient, cents, key);
    }

    private ResultActions ueberweiseVon(RegisteredUser from, String recipient, long cents) throws Exception {
        return send(from, recipient, cents, UUID.randomUUID().toString());
    }

    private ResultActions send(RegisteredUser from, String recipient, long cents, String key) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("recipient", recipient);
        body.put("amountCents", cents);
        body.put("purpose", "Miete");
        body.put("idempotencyKey", key);
        return mvc.perform(post("/api/transfers").header("Authorization", bearer(from.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    // Tageslimit gilt pro Tag: bisherige Überweisungen auf gestern legen
    private void verschiebeUeberweisungenAufGestern() {
        jdbc.update("""
                UPDATE booking SET booked_at = booked_at - INTERVAL '1 day'
                 WHERE type = 'TRANSFER' AND id IN (
                       SELECT booking_id FROM booking_line WHERE account_id = ?)""", annaKonto);
    }

    private String benIban() {
        return jdbc.queryForObject("SELECT iban FROM account WHERE id = ?", String.class, benKonto);
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
