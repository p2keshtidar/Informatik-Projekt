package de.frauas.girokonto.loan;

import de.frauas.girokonto.account.AccountType;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §3.4 Abschluss, Auszahlung, Tilgung bis Restschuld 0
class LoanTest extends LoanTestSupport {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    @Autowired
    private LoanRateJob loanRateJob;

    @Autowired
    private LoanService loanService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void abschlussZahltSofortAusUndNurEinmal() throws Exception {
        RegisteredUser anna = mitGehalt(300_000);
        String key = UUID.randomUUID().toString();
        long id = idAus(abschliessen(anna, "CAR", 600_000, 12, 50_000, 0, key)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.remainingCents").value(600_000))
                .andExpect(jsonPath("$.installments.length()").value(12))
                .andExpect(jsonPath("$.paidInstallments").value(0)));
        assertEquals(id, idAus(abschliessen(anna, "CAR", 600_000, 12, 50_000, 0, key)));   // doppelt abgeschickt
        assertEquals(START + 600_000, accountRepository.balanceOf(mainAccountId(anna.userId())));

        mvc.perform(get("/api/accounts").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$[*].name", hasItem("Kredit Auto")))
                .andExpect(jsonPath("$[?(@.type == 'LOAN')].iban", everyItem(startsWith("DE"))));
        mvc.perform(get("/api/loans").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].installments").doesNotExist());
    }

    @Test
    void summeDerTilgungenIstDieKreditsumme() throws Exception {
        RegisteredUser anna = mitGehalt(500_000);
        long id = idAus(abschliessen(anna, "HOME", 2_345_678, 60));
        long summe = loanService.get(anna.userId(), id).installments().stream()
                .mapToLong(LoanDtos.InstallmentDto::principalCents).sum();
        assertEquals(2_345_678, summe);
    }

    @Test
    void fremderKredit403UnbekannterKredit404() throws Exception {
        RegisteredUser anna = mitGehalt(300_000);
        RegisteredUser ben = registerAndVerify();
        long id = idAus(abschliessen(anna, "OTHER", 100_000, 12));
        mvc.perform(get("/api/loans/" + id).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/loans/999999").header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isNotFound());
    }

    @Test
    void jedeRateGenauEinmalBisRestschuldNull() throws Exception {
        RegisteredUser anna = mitGehalt(300_000);
        long id = idAus(abschliessen(anna, "OTHER", 120_000, 6));
        Long main = mainAccountId(anna.userId());
        YearMonth jetzt = YearMonth.from(LocalDate.now(ZONE));

        loanRateJob.run(jetzt.plusMonths(3));   // einmal 3 Monate nachholen → Raten 1–3
        assertEquals(3, loanService.get(anna.userId(), id).paidInstallments());
        for (int m = 1; m <= 6; m++) {          // danach monatsweise und doppelt → keine Rate doppelt
            loanRateJob.run(jetzt.plusMonths(m));
            loanRateJob.run(jetzt.plusMonths(m));
        }

        LoanDtos.LoanDto loan = loanService.get(anna.userId(), id);
        assertEquals("PAID_OFF", loan.status());
        assertEquals(0, loan.remainingCents());
        long gezahlt = loan.installments().stream().mapToLong(i -> i.principalCents() + i.interestCents()).sum();
        long zinsen = loan.installments().stream().mapToLong(LoanDtos.InstallmentDto::interestCents).sum();
        assertEquals(START + 120_000 - gezahlt, accountRepository.balanceOf(main));
        assertEquals(6, jdbc.queryForObject("SELECT COUNT(*) FROM booking WHERE idempotency_key LIKE ?",
                Integer.class, "LOAN_RATE:" + id + ":%"));
        assertEquals(zinsen, jdbc.queryForObject("""
                        SELECT COALESCE(SUM(bl.amount_cents), 0) FROM booking_line bl JOIN booking b ON b.id = bl.booking_id
                         WHERE b.idempotency_key LIKE ? AND bl.account_id = ?""", Long.class,
                "LOAN_RATE:" + id + ":%", loanService.interestAccountId()));
        mvc.perform(get("/api/notifications").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$[*].title", hasItem("Kredit getilgt")));
    }

    @Test
    void ohneDeckungKeineBuchungAberBenachrichtigung() throws Exception {
        RegisteredUser anna = mitGehalt(300_000);
        long id = idAus(abschliessen(anna, "OTHER", 60_000, 6));
        Long main = mainAccountId(anna.userId());
        Long haendler = accountRepository.findFirstByTypeAndName(AccountType.SYSTEM, "HAENDLER").orElseThrow().getId();
        long alles = accountRepository.balanceOf(main);
        bookingService.book(BookingType.INTERNAL, "Test leer", "test-leer-" + id, null,
                new Line(main, -alles, null), new Line(haendler, alles, null));

        YearMonth naechster = YearMonth.from(LocalDate.now(ZONE)).plusMonths(1);
        loanRateJob.run(naechster);
        assertEquals(0, loanService.get(anna.userId(), id).paidInstallments());
        assertEquals(0, accountRepository.balanceOf(main));
        mvc.perform(get("/api/notifications").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$[*].title", hasItem("Kreditrate nicht gedeckt")));

        bookingService.book(BookingType.INTERNAL, "Test zurück", "test-zurueck-" + id, null,
                new Line(haendler, -alles, null), new Line(main, alles, null));
        loanRateJob.run(naechster);             // nächster Lauf holt die Rate nach
        assertEquals(1, loanService.get(anna.userId(), id).paidInstallments());
    }
}
