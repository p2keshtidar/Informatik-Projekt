package de.frauas.girokonto.category;

import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §3.1 Kategorien: Standard + eigene, doppelt → 409, Umsatz umkategorisieren nur für die eigene Zeile
class CategoryTest extends IntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void standardUndEigeneKategorien() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();

        create(anna, "Urlaub").andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Urlaub"))
                .andExpect(jsonPath("$.own").value(true));

        mvc.perform(get("/api/categories").header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].own").value(false))
                .andExpect(jsonPath("$[?(@.name == 'Urlaub')].own").value(true));
        // Bens Liste enthält Annas Kategorie nicht
        mvc.perform(get("/api/categories").header("Authorization", bearer(ben.accessToken())))
                .andExpect(jsonPath("$[?(@.name == 'Urlaub')]").isEmpty());
    }

    @Test
    void doppelteKategorieGibt409() throws Exception {
        RegisteredUser anna = registerAndVerify();
        create(anna, "Urlaub").andExpect(status().isCreated());
        create(anna, "urlaub").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(CategoryService.DUPLICATE));
        create(anna, "Lebensmittel").andExpect(status().isConflict());   // Standardkategorie
        create(anna, " ").andExpect(status().isBadRequest());
    }

    @Test
    void umkategorisierenAendertNurDieEigeneZeile() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        long booking = transfer(anna, ben);
        create(anna, "Geschenke").andExpect(status().isCreated());

        set(anna, booking, "Geschenke").andExpect(status().isNoContent());

        assertEquals("Geschenke", categoryOf(booking, mainAccountId(anna.userId())));
        assertEquals(false, "Geschenke".equals(categoryOf(booking, mainAccountId(ben.userId()))));
    }

    @Test
    void fremdeBuchungGibt403UnbekannteKategorie400() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        RegisteredUser carl = registerAndVerify();
        long booking = transfer(anna, ben);

        set(carl, booking, "Sonstiges").andExpect(status().isForbidden());
        set(anna, booking, "Gibtsnicht").andExpect(status().isBadRequest());
        set(anna, 999_999_999L, "Sonstiges").andExpect(status().isNotFound());
        // Bens eigene Kategorie darf Anna nicht benutzen
        create(ben, "Bens Sachen").andExpect(status().isCreated());
        set(anna, booking, "Bens Sachen").andExpect(status().isBadRequest());
    }

    private long transfer(RegisteredUser from, RegisteredUser to) throws Exception {
        mvc.perform(post("/api/transfers").header("Authorization", bearer(from.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"recipient":"%s","amountCents":2500,"purpose":"Geschenk","idempotencyKey":"t-%d"}"""
                                .formatted(to.email(), from.userId())))
                .andExpect(status().isOk());
        return jdbc.queryForObject("""
                SELECT b.id FROM booking b JOIN booking_line bl ON bl.booking_id = b.id
                 WHERE b.type = 'TRANSFER' AND bl.account_id = ?""", Long.class, mainAccountId(from.userId()));
    }

    private String categoryOf(long booking, Long account) {
        return jdbc.queryForObject("SELECT category FROM booking_line WHERE booking_id = ? AND account_id = ?",
                String.class, booking, account);
    }

    private ResultActions create(RegisteredUser user, String name) throws Exception {
        return mvc.perform(post("/api/categories").header("Authorization", bearer(user.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"));
    }

    private ResultActions set(RegisteredUser user, long booking, String category) throws Exception {
        return mvc.perform(put("/api/bookings/{id}/category", booking).header("Authorization", bearer(user.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"category\":\"" + category + "\"}"));
    }
}
