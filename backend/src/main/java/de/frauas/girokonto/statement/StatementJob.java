package de.frauas.girokonto.statement;

import de.frauas.girokonto.notification.NotificationService;
import de.frauas.girokonto.sim.MonthlyJob;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.util.List;

// §7 "Am Ende jedes simulierten Monats": beim Monatslauf in den neuen Monat ist der Auszug des
// Vormonats fertig → jeder aktive Nutzer mit Girokonto bekommt eine Nachricht. Das PDF selbst wird
// erst beim Abruf erzeugt (StatementService), gespeichert wird nichts.
@Component
public class StatementJob implements MonthlyJob {

    static final String TYPE = "STATEMENT";

    private final JdbcTemplate jdbc;
    private final NotificationService notifications;

    public StatementJob(JdbcTemplate jdbc, NotificationService notifications) {
        this.jdbc = jdbc;
        this.notifications = notifications;
    }

    @Override
    public String name() {
        return "STATEMENT";
    }

    // nach allen Buchungsläufen (Gehalt 10 … Fondskurse 50)
    @Override
    public int order() {
        return 60;
    }

    @Override
    public void run(YearMonth period) {
        YearMonth done = period.minusMonths(1);
        String title = "Kontoauszug " + StatementService.label(done);
        List<Long> users = jdbc.queryForList("""
                SELECT u.id FROM app_user u
                 WHERE u.deleted_at IS NULL
                   AND EXISTS (SELECT 1 FROM account a WHERE a.owner_id = u.id AND a.type = 'MAIN')
                 ORDER BY u.id""", Long.class);
        for (Long userId : users) {
            // doppelt aufgerufen → keine zweite Nachricht für denselben Monat
            Integer exists = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM notification WHERE user_id = ? AND type = ? AND title = ?",
                    Integer.class, userId, TYPE, title);
            if (exists != null && exists > 0) {
                continue;
            }
            notifications.notify(userId, TYPE, title,
                    "Dein Kontoauszug für " + StatementService.label(done) + " ist bereit (Konten → Kontoauszüge).");
        }
    }
}
