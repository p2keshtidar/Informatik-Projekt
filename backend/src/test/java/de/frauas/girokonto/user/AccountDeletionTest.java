package de.frauas.girokonto.user;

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

import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §1 Kontolöschung: jede Voraussetzung einzeln, danach anonymisiert, kein Login, E-Mail wieder frei
class AccountDeletionTest extends IntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private BookingService bookingService;

    @Test
    void falschesPasswortGibt400() throws Exception {
        RegisteredUser anna = registerAndVerify();
        empty(anna);
        deleteMe(anna, "Falsch!123").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(AccountDeletionService.WRONG_PASSWORD));
    }

    @Test
    void girokontoMussGenau0Haben() throws Exception {
        RegisteredUser anna = registerAndVerify();   // 10.000 € Startguthaben
        mvc.perform(get("/api/users/me/deletion-check").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$.possible").value(false))
                .andExpect(jsonPath("$.reasons[0]").value(containsString("genau 0,00 €")));
        deleteMe(anna, PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("10.000,00 €")));
    }

    @Test
    void offenerKreditVerhindertLoeschen() throws Exception {
        RegisteredUser anna = registerAndVerify();
        empty(anna);
        Long loanAccount = jdbc.queryForObject("""
                INSERT INTO account (owner_id, type, name) VALUES (?, 'LOAN', 'Kredit') RETURNING id""",
                Long.class, anna.userId());
        jdbc.update("""
                INSERT INTO loan (user_id, account_id, bank_code, purpose, principal_cents, interest_rate,
                                  term_months, monthly_rate_cents, due_day, status)
                VALUES (?, ?, 'PHD', 'CAR', 100000, 5.99, 12, 8600, 1, 'ACTIVE')""", anna.userId(), loanAccount);
        deleteMe(anna, PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(AccountDeletionService.LOANS));

        jdbc.update("UPDATE loan SET status = 'PAID_OFF' WHERE user_id = ?", anna.userId());
        deleteMe(anna, PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void mitgliedImGemeinschaftskontoVerhindertLoeschen() throws Exception {
        RegisteredUser anna = registerAndVerify();
        mvc.perform(post("/api/shared-accounts").header("Authorization", bearer(anna.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"WG\",\"model\":\"B\"}"))
                .andExpect(status().is2xxSuccessful());
        empty(anna);
        deleteMe(anna, PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(AccountDeletionService.SHARED));
    }

    @Test
    void aktiverSparplanVerhindertLoeschen() throws Exception {
        RegisteredUser anna = registerAndVerify();
        empty(anna);
        Long savings = jdbc.queryForObject("""
                INSERT INTO account (owner_id, type, name) VALUES (?, 'SAVINGS', 'Urlaub') RETURNING id""",
                Long.class, anna.userId());
        jdbc.update("""
                INSERT INTO savings_plan (user_id, account_id, name, target_cents, target_date, monthly_rate_cents,
                                          execution_day, risk_level)
                VALUES (?, ?, 'Urlaub', 100000, '2030-01-01', 5000, 1, 'CAUTIOUS')""", anna.userId(), savings);
        deleteMe(anna, PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(AccountDeletionService.SAVINGS));
    }

    @Test
    void nachDemLoeschenAnonymKeinLoginEmailFrei() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        jdbc.update("INSERT INTO contact (owner_id, contact_user_id) VALUES (?, ?), (?, ?)",
                anna.userId(), ben.userId(), ben.userId(), anna.userId());
        // Anna überweist Ben 25 €, der Rest geht weg → Girokonto 0 €
        mvc.perform(post("/api/transfers").header("Authorization", bearer(anna.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipient\":\"" + ben.email()
                                + "\",\"amountCents\":2500,\"purpose\":\"Abschied\",\"idempotencyKey\":\"x1\"}"))
                .andExpect(status().isOk());
        empty(anna);

        deleteMe(anna, PASSWORD).andExpect(status().isNoContent());

        // anonymisiert, Konten zu, Karte/Kontakte weg
        assertEquals("Gelöschter Nutzer", jdbc.queryForObject(
                "SELECT first_name || ' ' || last_name FROM app_user WHERE id = ?", String.class, anna.userId()));
        assertEquals(0, count("SELECT COUNT(*) FROM account WHERE owner_id = ? AND status = 'ACTIVE'", anna.userId()));
        assertEquals(0, count("SELECT COUNT(*) FROM card WHERE user_id = ?", anna.userId()));
        assertEquals(0, count("SELECT COUNT(*) FROM contact WHERE owner_id = ? OR contact_user_id = ?",
                anna.userId(), anna.userId()));
        // alter Token gilt nicht mehr, Login nicht möglich, nicht mehr Empfänger
        mvc.perform(get("/api/users/me").header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", anna.email(), "password", PASSWORD))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/transfers/check").header("Authorization", bearer(ben.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"recipient\":\"" + anna.email() + "\"}"))
                .andExpect(status().isNotFound());
        // bei Ben steht in der Umsatzliste "Gelöschter Nutzer", die Buchung bleibt
        mvc.perform(get("/api/accounts/{id}/bookings", mainAccountId(ben.userId()))
                        .header("Authorization", bearer(ben.accessToken())))
                .andExpect(jsonPath("$.items[0].counterpartyName").value("Gelöschter Nutzer"))
                .andExpect(jsonPath("$.items[0].amountCents").value(2500));
        // E-Mail ist wieder frei
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", anna.email(), "password", PASSWORD,
                                "firstName", "Anna", "lastName", "Neu", "phone", newPhone(), "birthDate", BIRTH_DATE))))
                .andExpect(status().isAccepted());
    }

    // Girokonto auf 0 € bringen (Gegenkonto SPIELGELD)
    private void empty(RegisteredUser user) {
        Long konto = mainAccountId(user.userId());
        long balance = accountRepository.balanceOf(konto);
        Long spielgeld = accountRepository.findFirstByTypeAndName(AccountType.SYSTEM, "SPIELGELD").orElseThrow().getId();
        bookingService.book(BookingType.INTERNAL, "Test: Konto leeren", "leer-" + konto, null,
                new Line(konto, -balance, null), new Line(spielgeld, balance, null));
    }

    private ResultActions deleteMe(RegisteredUser user, String password) throws Exception {
        return mvc.perform(delete("/api/users/me").header("Authorization", bearer(user.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + password + "\"}"));
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }
}
