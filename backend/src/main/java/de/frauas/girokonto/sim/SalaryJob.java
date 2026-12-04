package de.frauas.girokonto.sim;

import de.frauas.girokonto.account.AccountRepository;
import de.frauas.girokonto.account.AccountType;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import de.frauas.girokonto.notification.NotificationService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.Locale;

// §3.1 monatliches fiktives Gehalt: SPIELGELD → Girokonto, für jeden aktiven Nutzer mit Gehalt > 0
@Component
public class SalaryJob implements MonthlyJob {

    static final String CATEGORY = "Einnahmen";

    private final JdbcTemplate jdbc;
    private final AccountRepository accounts;
    private final BookingService bookingService;
    private final NotificationService notifications;

    public SalaryJob(JdbcTemplate jdbc, AccountRepository accounts, BookingService bookingService,
                     NotificationService notifications) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.bookingService = bookingService;
        this.notifications = notifications;
    }

    @Override
    public String name() {
        return "SALARY";
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public void run(YearMonth period) {
        Long spielgeld = accounts.findFirstByTypeAndName(AccountType.SYSTEM, "SPIELGELD").orElseThrow().getId();
        String month = period.getMonth().getDisplayName(TextStyle.FULL, Locale.GERMANY) + " " + period.getYear();

        record Payee(Long userId, Long accountId, long cents) {
        }
        var payees = jdbc.query("""
                        SELECT u.id, a.id AS account_id, u.monthly_salary_cents
                          FROM app_user u JOIN account a ON a.owner_id = u.id AND a.type = 'MAIN'
                         WHERE u.monthly_salary_cents > 0 AND u.deleted_at IS NULL
                         ORDER BY u.id""",
                (rs, i) -> new Payee(rs.getLong("id"), rs.getLong("account_id"), rs.getLong("monthly_salary_cents")));

        for (Payee p : payees) {
            // gleicher Monat noch einmal → gleicher Key → keine zweite Buchung
            String key = "salary-" + p.userId() + "-" + period;
            var booking = bookingService.book(BookingType.SALARY, "Gehalt " + month, key, null,
                    new Line(spielgeld, -p.cents(), null),
                    new Line(p.accountId(), p.cents(), CATEGORY));
            notifications.notifyOnce(p.userId(), "SALARY", "Gehalt eingegangen",
                    String.format(Locale.GERMANY, "Dein Gehalt für %s (%,.2f €) ist da.", month, p.cents() / 100.0),
                    booking.getId());
        }
    }
}
