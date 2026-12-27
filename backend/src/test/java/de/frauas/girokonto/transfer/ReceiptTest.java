package de.frauas.girokonto.transfer;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §2 PDF-Beleg: nur Beteiligte, IBAN maskiert, gelöschter Partner = "Gelöschter Nutzer"
class ReceiptTest extends IntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void belegFuerSenderUndEmpfaengerMitMaskierterIban() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        long booking = transfer(anna, ben);
        String annaIban = iban(anna);

        byte[] pdf = mvc.perform(get("/api/bookings/{id}/receipt.pdf", booking)
                        .header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"Beleg-" + booking + ".pdf\""))
                .andReturn().getResponse().getContentAsByteArray();
        String text = text(pdf);
        assertTrue(text.contains("Buchungsbeleg"));
        assertTrue(text.contains("Geburtstag"));
        assertTrue(text.contains("-12,50 €"));
        assertTrue(text.contains(annaIban.substring(0, 4) + " **** " + annaIban.substring(annaIban.length() - 4)));
        assertFalse(text.contains(annaIban));   // auch die eigene IBAN nur gekürzt

        mvc.perform(get("/api/bookings/{id}/receipt.pdf", booking).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isOk());
    }

    @Test
    void fremdeBuchung403UnbekannteBuchung404() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        RegisteredUser carl = registerAndVerify();
        long booking = transfer(anna, ben);

        mvc.perform(get("/api/bookings/{id}/receipt.pdf", booking).header("Authorization", bearer(carl.accessToken())))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/bookings/{id}/receipt.pdf", 999_999_999L).header("Authorization", bearer(carl.accessToken())))
                .andExpect(status().isNotFound());
    }

    @Test
    void geloeschterPartnerErscheintAlsGeloeschterNutzer() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        long booking = transfer(anna, ben);
        // wie nach LO1: Name überschrieben, deleted_at gesetzt
        jdbc.update("UPDATE app_user SET first_name = 'Gelöschter', last_name = 'Nutzer', deleted_at = now() WHERE id = ?",
                ben.userId());

        byte[] pdf = mvc.perform(get("/api/bookings/{id}/receipt.pdf", booking)
                        .header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertTrue(text(pdf).contains("Gelöschter Nutzer"));
    }

    private long transfer(RegisteredUser from, RegisteredUser to) throws Exception {
        String body = mvc.perform(post("/api/transfers").header("Authorization", bearer(from.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipient\":\"" + to.email() + "\",\"amountCents\":1250,\"purpose\":\"Geburtstag\","
                                + "\"idempotencyKey\":\"r-" + from.userId() + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("bookingId").asLong();
    }

    private String iban(RegisteredUser user) {
        return jdbc.queryForObject("SELECT iban FROM account WHERE id = ?", String.class, mainAccountId(user.userId()));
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
