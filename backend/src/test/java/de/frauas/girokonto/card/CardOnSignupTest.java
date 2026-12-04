package de.frauas.girokonto.card;

import de.frauas.girokonto.IntegrationTestBase;
import de.frauas.girokonto.account.AccountRepository;
import de.frauas.girokonto.account.AccountType;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.user.AppUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.UUID;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §1: bei der E-Mail-Bestätigung gibt es eine digitale Karte · §3.1: Kartenlimit vor Kartenzahlung
class CardOnSignupTest extends IntegrationTestBase {

    @Autowired
    private CardRepository cards;

    @Autowired
    private CardCrypto crypto;

    @Autowired
    private CardService cardService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private AccountRepository accounts;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AppUserRepository users;

    private RegisteredUser anna;

    @BeforeEach
    void nutzer() throws Exception {
        anna = registerAndVerify();
    }

    @Test
    void neuerNutzerHatGenauEineKarteZumGirokonto() {
        Card card = cards.findByUserId(anna.userId()).orElseThrow();
        assertEquals(mainAccountId(anna.userId()), card.getAccountId());
        assertEquals(Card.Status.ACTIVE, card.getStatus());
        assertEquals(100_000L, card.getDailyLimitCents());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM card WHERE user_id = ?", Integer.class,
                anna.userId()));
    }

    @Test
    void nummerIstVerschluesseltUndLuhnStimmt() {
        Card card = cards.findByUserId(anna.userId()).orElseThrow();
        String pan = crypto.decrypt(card.getPanEncrypted());

        assertEquals(16, pan.length());
        assertTrue(CardService.luhnValid(pan), pan);
        assertEquals(pan.substring(12), card.getPanLast4());
        assertTrue(!card.getPanEncrypted().contains(pan));
        assertTrue(crypto.decrypt(card.getCvcEncrypted()).matches("\\d{3}"));

        LocalDate inVierJahren = LocalDate.now().plusYears(CardService.VALID_YEARS);
        assertEquals(inVierJahren.getYear(), card.getExpiryYear());
    }

    @Test
    void antwortZeigtNieDieGanzeNummer() throws Exception {
        Card card = cards.findByUserId(anna.userId()).orElseThrow();
        String pan = crypto.decrypt(card.getPanEncrypted());
        String cvc = crypto.decrypt(card.getCvcEncrypted());

        mvc.perform(get("/api/card").header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.last4").value(card.getPanLast4()))
                .andExpect(jsonPath("$.maskedNumber").value("•••• •••• •••• " + card.getPanLast4()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.dailyLimitCents").value(100_000))
                .andExpect(jsonPath("$.panEncrypted").doesNotExist())
                .andExpect(jsonPath("$.cvcEncrypted").doesNotExist())
                .andExpect(content().string(not(containsString(pan))))
                .andExpect(content().string(not(containsString("\"" + cvc + "\""))));
    }

    @Test
    void ohneTokenGibt401() throws Exception {
        mvc.perform(get("/api/card")).andExpect(status().isUnauthorized());
    }

    @Test
    void zweitesCreateForBleibtBeiEinerKarte() {
        Card vorher = cards.findByUserId(anna.userId()).orElseThrow();
        Card nochmal = cardService.createFor(users.findById(anna.userId()).orElseThrow(),
                accounts.findById(mainAccountId(anna.userId())).orElseThrow());
        assertEquals(vorher.getId(), nochmal.getId());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM card WHERE user_id = ?", Integer.class,
                anna.userId()));
    }

    // ---------------------------------------------------------------- requireUsable (für den Shop)

    @Test
    void requireUsableInnerhalbDesLimitsOk() {
        cardService.requireUsable(anna.userId(), 100_000L);   // genau 1.000 € geht
    }

    @Test
    void gesperrteKarteGibt400() {
        jdbc.update("UPDATE card SET status = 'LOCKED' WHERE user_id = ?", anna.userId());
        ApiException e = assertThrows(ApiException.class, () -> cardService.requireUsable(anna.userId(), 100));
        assertEquals(400, e.getStatus().value());
        assertEquals("Die Karte ist gesperrt", e.getMessage());
    }

    @Test
    void ueberTageslimitGibt400() {
        kartenzahlung(90_000L);   // heute schon 900 €

        cardService.requireUsable(anna.userId(), 10_000L);   // 900 + 100 = 1.000 → ok
        ApiException e = assertThrows(ApiException.class, () -> cardService.requireUsable(anna.userId(), 10_001L));
        assertEquals(400, e.getStatus().value());
        assertTrue(e.getMessage().contains("Tageslimit"), e.getMessage());
    }

    @Test
    void kartenzahlungVonGesternZaehltNicht() {
        Long id = kartenzahlung(90_000L);
        jdbc.update("UPDATE booking SET booked_at = booked_at - INTERVAL '2 days' WHERE id = ?", id);

        cardService.requireUsable(anna.userId(), 100_000L);
    }

    // Kartenzahlung wie später im Shop: Girokonto → System-Konto HAENDLER
    private Long kartenzahlung(long cents) {
        Long haendler = accounts.findFirstByTypeAndName(AccountType.SYSTEM, "HAENDLER").orElseThrow().getId();
        return bookingService.book(BookingType.CARD, "Testkauf", "test-" + UUID.randomUUID(), anna.userId(),
                new Line(mainAccountId(anna.userId()), -cents, "Shopping"),
                new Line(haendler, cents, null)).getId();
    }
}
