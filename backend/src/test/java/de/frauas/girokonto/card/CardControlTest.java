package de.frauas.girokonto.card;

import de.frauas.girokonto.IntegrationTestBase;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import de.frauas.girokonto.account.AccountType;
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

// §4 Karte: sperren/entsperren, Tageslimit, physische Karte (10 €, nur 1×)
class CardControlTest extends IntegrationTestBase {

    private static final long START = 1_000_000L;

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private BookingService bookingService;

    @Test
    void gesperrteKarteLehntKaufAbEntsperrenErlaubtIhn() throws Exception {
        RegisteredUser anna = registerAndVerify();

        mvc.perform(put("/api/card/lock").header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LOCKED"));
        buy(anna, "k1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Die Karte ist gesperrt"));

        mvc.perform(put("/api/card/unlock").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        buy(anna, "k2").andExpect(status().isCreated());
    }

    @Test
    void limitAendernUndGrenzenPruefen() throws Exception {
        RegisteredUser anna = registerAndVerify();

        limit(anna, 50_000).andExpect(status().isOk()).andExpect(jsonPath("$.dailyLimitCents").value(50_000));
        limit(anna, 200_001).andExpect(status().isBadRequest());
        limit(anna, -1).andExpect(status().isBadRequest());

        mvc.perform(get("/api/card").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$.dailyLimitCents").value(50_000))
                .andExpect(jsonPath("$.physicalOrdered").value(false));
    }

    @Test
    void physischeKarteKostet10EuroNurEinmal() throws Exception {
        RegisteredUser anna = registerAndVerify();
        Long konto = mainAccountId(anna.userId());

        order(anna).andExpect(status().isOk())
                .andExpect(jsonPath("$.physicalOrdered").value(true))
                .andExpect(jsonPath("$.physicalOrderedAt").isNotEmpty());
        order(anna).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(CardControlService.ALREADY_ORDERED));

        assertEquals(START - 1_000, accountRepository.balanceOf(konto));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM booking_line bl JOIN booking b ON b.id = bl.booking_id
                 WHERE b.type = 'FEE' AND bl.account_id = ?""", Integer.class, konto));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM notification WHERE user_id = ? AND title = 'Bestellung abgeschlossen'""",
                Integer.class, anna.userId()));
    }

    @Test
    void ohneDeckungKeineBestellung() throws Exception {
        RegisteredUser anna = registerAndVerify();
        Long konto = mainAccountId(anna.userId());
        bookingService.book(BookingType.INTERNAL, "Test: Konto leeren", "leer-" + konto, null,
                new Line(konto, -(START - 500), null), new Line(spielgeld(), START - 500, null));

        order(anna).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(CardControlService.NO_FUNDS));
        assertEquals(500, accountRepository.balanceOf(konto));
        mvc.perform(get("/api/card").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$.physicalOrdered").value(false));
    }

    private Long spielgeld() {
        return accountRepository.findFirstByTypeAndName(AccountType.SYSTEM, "SPIELGELD").orElseThrow().getId();
    }

    private ResultActions order(RegisteredUser user) throws Exception {
        return mvc.perform(post("/api/card/physical").header("Authorization", bearer(user.accessToken())));
    }

    private ResultActions limit(RegisteredUser user, long cents) throws Exception {
        return mvc.perform(put("/api/card/limit").header("Authorization", bearer(user.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"dailyLimitCents\":" + cents + "}"));
    }

    private ResultActions buy(RegisteredUser user, String key) throws Exception {
        long productId = jdbc.queryForObject("""
                SELECT p.id FROM product p JOIN merchant m ON m.id = p.merchant_id
                 WHERE m.name = 'REWE' AND p.name = 'Getränke'""", Long.class);
        return mvc.perform(post("/api/shop/purchases").header("Authorization", bearer(user.accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":" + productId + ",\"idempotencyKey\":\"" + key + "\"}"));
    }
}
