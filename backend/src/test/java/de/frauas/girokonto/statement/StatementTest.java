package de.frauas.girokonto.statement;

import com.fasterxml.jackson.databind.JsonNode;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §7 Kontoauszug (PDF: Anfangssaldo, Einzelbuchungen, Endsaldo) + CSV-Export + Nachricht im Monatslauf
class StatementTest extends IntegrationTestBase {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Clock clock;

    @Autowired
    private StatementJob statementJob;

    @Test
    void listeZeigtAktuellenMonatVorlaeufigUndVormonatFertig() throws Exception {
        RegisteredUser anna = registerAndVerify();
        Long account = mainAccountId(anna.userId());
        YearMonth now = YearMonth.now(clock.withZone(ZONE));

        mvc.perform(get("/api/accounts/{id}/statements", account).header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].month").value(now.toString()))
                .andExpect(jsonPath("$[0].label").value(StatementService.label(now)))
                .andExpect(jsonPath("$[0].complete").value(false));

        // Startguthaben in den Vormonat verlegen → zwei Monate, der ältere ist fertig
        moveStartCreditToPreviousMonth(account);
        mvc.perform(get("/api/accounts/{id}/statements", account).header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].month").value(now.minusMonths(1).toString()))
                .andExpect(jsonPath("$[1].complete").value(true));
    }

    @Test
    void pdfMitAnfangssaldoEinzelbuchungenUndEndsaldo() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        Long account = mainAccountId(anna.userId());
        moveStartCreditToPreviousMonth(account);
        transfer(anna, ben, 1250, "Geburtstag");
        YearMonth now = YearMonth.now(clock.withZone(ZONE));

        // Vormonat: 0,00 → +10.000,00 Startguthaben → 10.000,00
        String before = text(pdf(anna, account, now.minusMonths(1)));
        assertTrue(before.contains("Kontoauszug " + StatementService.label(now.minusMonths(1))));
        assertTrue(before.contains("Anfangssaldo"));
        assertTrue(before.contains("0,00 €"));
        assertTrue(before.contains("10.000,00 €"));
        assertFalse(before.contains("Geburtstag"));

        // aktueller Monat: 10.000,00 → -12,50 Geburtstag → 9.987,50 (vorläufig)
        byte[] pdf = mvc.perform(get("/api/accounts/{id}/statements/{m}.pdf", account, now.toString())
                        .header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"Kontoauszug-" + now + ".pdf\""))
                .andReturn().getResponse().getContentAsByteArray();
        String text = text(pdf);
        assertTrue(text.contains("Anfangssaldo"));
        assertTrue(text.contains("10.000,00 €"));
        assertTrue(text.contains("Geburtstag"));
        assertTrue(text.contains("-12,50 €"));
        assertTrue(text.contains("Endsaldo"));
        assertTrue(text.contains("9.987,50 €"));
        assertTrue(text.contains("vorläufig"));
        String iban = jdbc.queryForObject("SELECT iban FROM account WHERE id = ?", String.class, account);
        assertFalse(text.contains(iban));   // IBAN nur gekürzt
    }

    @Test
    void zukunft400VorEroeffnung404FalschesFormat400Fremd403() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser carl = registerAndVerify();
        Long account = mainAccountId(anna.userId());
        YearMonth now = YearMonth.now(clock.withZone(ZONE));

        mvc.perform(get("/api/accounts/{id}/statements/{m}.pdf", account, now.plusMonths(1).toString())
                        .header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Dieser Monat liegt in der Zukunft"));
        mvc.perform(get("/api/accounts/{id}/statements/{m}.pdf", account, now.minusMonths(1).toString())
                        .header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/accounts/{id}/statements/{m}.pdf", account, "Dezember")
                        .header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/accounts/{id}/statements/{m}.pdf", account, now.toString())
                        .header("Authorization", bearer(carl.accessToken())))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/accounts/{id}/statements", account).header("Authorization", bearer(carl.accessToken())))
                .andExpect(status().isForbidden());
    }

    @Test
    void csvMitFilterUndExcelFormat() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        Long account = mainAccountId(anna.userId());
        transfer(anna, ben, 1250, "Pizza; mit \"Extra\"");
        transfer(anna, ben, 300, "=SUMME(A1)");

        byte[] bytes = mvc.perform(get("/api/accounts/{id}/bookings.csv", account)
                        .header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"Umsaetze-" + account + ".csv\""))
                .andReturn().getResponse().getContentAsByteArray();
        String csv = new String(bytes, StandardCharsets.UTF_8);
        String[] lines = csv.split("\r\n");
        assertTrue(csv.startsWith("\uFEFFDatum;Buchungsnummer;Art;Verwendungszweck;Gegenseite;Kategorie;Betrag (EUR)"));
        assertEquals(4, lines.length);                       // Kopf + Startguthaben + 2 Überweisungen
        assertTrue(lines[1].endsWith(";10000,00"));          // älteste zuerst
        assertTrue(lines[2].contains(";\"Pizza; mit \"\"Extra\"\"\";"));   // ; und " sauber maskiert
        assertTrue(lines[2].endsWith(";-12,50"));
        assertTrue(lines[3].contains(";'=SUMME(A1);"));     // keine Formel in Excel
        assertTrue(lines[3].endsWith(";-3,00"));

        // gleiche Filter wie die Umsatzliste
        String pizza = mvc.perform(get("/api/accounts/{id}/bookings.csv", account).param("q", "pizza")
                        .header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertEquals(2, pizza.split("\r\n").length);
        mvc.perform(get("/api/accounts/{id}/bookings.csv", account).param("minCents", "-1")
                        .header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void csvFuerFremdesKonto403() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser carl = registerAndVerify();
        mvc.perform(get("/api/accounts/{id}/bookings.csv", mainAccountId(anna.userId()))
                        .header("Authorization", bearer(carl.accessToken())))
                .andExpect(status().isForbidden());
    }

    @Test
    void monatslaufSchicktEineNachrichtProMonat() throws Exception {
        RegisteredUser anna = registerAndVerify();
        YearMonth period = YearMonth.of(2031, 3);   // Lauf in den März → Auszug Februar
        statementJob.run(period);
        statementJob.run(period);                   // doppelt → trotzdem nur eine Nachricht

        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE user_id = ? AND type = 'STATEMENT' AND title = ?",
                Integer.class, anna.userId(), "Kontoauszug Februar 2031"));
        mvc.perform(get("/api/notifications").header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.title == 'Kontoauszug Februar 2031')]").exists());
    }

    // ---------------------------------------------------------------- Hilfen

    private byte[] pdf(RegisteredUser user, Long account, YearMonth month) throws Exception {
        return mvc.perform(get("/api/accounts/{id}/statements/{m}.pdf", account, month.toString())
                        .header("Authorization", bearer(user.accessToken())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    }

    // Startguthaben-Buchung und Kontoeröffnung einen Monat zurückdatieren (wie nach "Monat vorspulen")
    private void moveStartCreditToPreviousMonth(Long account) {
        jdbc.update("""
                UPDATE booking SET booked_at = booked_at - INTERVAL '1 month'
                 WHERE id IN (SELECT booking_id FROM booking_line WHERE account_id = ?)""", account);
        jdbc.update("UPDATE account SET created_at = created_at - INTERVAL '1 month' WHERE id = ?", account);
    }

    private void transfer(RegisteredUser from, RegisteredUser to, long cents, String purpose) throws Exception {
        mvc.perform(post("/api/transfers").header("Authorization", bearer(from.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of("recipient", to.email(), "amountCents", cents,
                                "purpose", purpose, "idempotencyKey", "st-" + from.userId() + "-" + cents))))
                .andExpect(status().isOk());
    }

    private static String text(byte[] pdf) throws Exception {
        PdfReader reader = new PdfReader(pdf);
        StringBuilder sb = new StringBuilder();
        PdfTextExtractor extractor = new PdfTextExtractor(reader);
        for (int i = 1; i <= reader.getNumberOfPages(); i++) {
            sb.append(extractor.getTextFromPage(i)).append('\n');
        }
        return sb.toString();
    }
}
