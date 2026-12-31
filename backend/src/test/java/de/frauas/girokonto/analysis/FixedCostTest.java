package de.frauas.girokonto.analysis;

import de.frauas.girokonto.IntegrationTestBase;
import de.frauas.girokonto.account.AccountType;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// FA1 Fixkosten: anlegen, ändern, löschen, Grenzen, fremde Einträge, Löschung mit dem Konto (§1)
class FixedCostTest extends IntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private BookingService bookingService;

    @Test
    void anlegenAendernLoeschenMitSumme() throws Exception {
        RegisteredUser anna = registerAndVerify();
        create(anna, "Miete", 65000, "Wohnen").andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Miete"))
                .andExpect(jsonPath("$.category").value("Wohnen"));
        long handy = id(create(anna, " Handy ", 2000, "sonstiges").andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Handy"))
                .andExpect(jsonPath("$.category").value("Sonstiges")));   // Kategorie wie in der Liste geschrieben

        list(anna).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Miete"))      // größter Betrag zuerst
                .andExpect(jsonPath("$.totalCents").value(67000));

        mvc.perform(put("/api/fixed-costs/{id}", handy).header("Authorization", bearer(anna.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(body("Handyvertrag", 2500, "Sonstiges")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountCents").value(2500));
        list(anna).andExpect(jsonPath("$.totalCents").value(67500));

        mvc.perform(delete("/api/fixed-costs/{id}", handy).header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isNoContent());
        list(anna).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalCents").value(65000));
    }

    @Test
    void ohneKategorieGiltWohnenEigeneKategorieGehtUnbekannteNicht() throws Exception {
        RegisteredUser anna = registerAndVerify();
        create(anna, "Miete", 65000, null).andExpect(jsonPath("$.category").value("Wohnen"));
        mvc.perform(post("/api/categories").header("Authorization", bearer(anna.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Fitness\"}"))
                .andExpect(status().isCreated());
        create(anna, "Studio", 3000, "Fitness").andExpect(status().isCreated());
        create(anna, "Quatsch", 3000, "Gibt es nicht").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Unbekannte Kategorie"));
    }

    @Test
    void ungueltigeBetraegeUndNamen400() throws Exception {
        RegisteredUser anna = registerAndVerify();
        create(anna, "Miete", 0, "Wohnen").andExpect(status().isBadRequest());
        create(anna, "Miete", -100, "Wohnen").andExpect(status().isBadRequest());
        create(anna, "Miete", 1_000_001, "Wohnen").andExpect(status().isBadRequest());
        create(anna, "   ", 100, "Wohnen").andExpect(status().isBadRequest());
        create(anna, "x".repeat(61), 100, "Wohnen").andExpect(status().isBadRequest());
        list(anna).andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void hoechstens30Eintraege() throws Exception {
        RegisteredUser anna = registerAndVerify();
        for (int i = 0; i < FixedCostService.MAX_ENTRIES; i++) {
            create(anna, "Posten " + i, 100, "Sonstiges").andExpect(status().isCreated());
        }
        create(anna, "Zu viel", 100, "Sonstiges").andExpect(status().isConflict());
    }

    @Test
    void fremdeFixkosten403UnbekannteFixkosten404() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        long miete = id(create(anna, "Miete", 65000, "Wohnen"));

        mvc.perform(put("/api/fixed-costs/{id}", miete).header("Authorization", bearer(ben.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(body("Meins", 1, "Wohnen")))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/fixed-costs/{id}", miete).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/fixed-costs/{id}", 999_999_999L).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isNotFound());
        list(ben).andExpect(jsonPath("$.items.length()").value(0));
        list(anna).andExpect(jsonPath("$.totalCents").value(65000));
    }

    @Test
    void kontoLoeschenEntferntFixkosten() throws Exception {
        RegisteredUser anna = registerAndVerify();
        create(anna, "Miete", 65000, "Wohnen");
        Long konto = mainAccountId(anna.userId());
        long balance = accountRepository.balanceOf(konto);
        Long spielgeld = accountRepository.findFirstByTypeAndName(AccountType.SYSTEM, "SPIELGELD").orElseThrow().getId();
        bookingService.book(BookingType.INTERNAL, "Test: Konto leeren", "fa1-leer-" + konto, null,
                new Line(konto, -balance, null), new Line(spielgeld, balance, null));

        mvc.perform(delete("/api/users/me").header("Authorization", bearer(anna.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isNoContent());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM fixed_cost WHERE user_id = ?", Integer.class,
                anna.userId()));
    }

    @Test
    void ohneTokenGibt401() throws Exception {
        mvc.perform(get("/api/fixed-costs")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- Hilfen

    private ResultActions create(RegisteredUser u, String name, long cents, String category) throws Exception {
        return mvc.perform(post("/api/fixed-costs").header("Authorization", bearer(u.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content(body(name, cents, category)));
    }

    private ResultActions list(RegisteredUser u) throws Exception {
        return mvc.perform(get("/api/fixed-costs").header("Authorization", bearer(u.accessToken())))
                .andExpect(status().isOk());
    }

    private String body(String name, long cents, String category) throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("amountCents", cents);
        if (category != null) {
            m.put("category", category);
        }
        return json.writeValueAsString(m);
    }

    private long id(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).get("id").asLong();
    }
}
