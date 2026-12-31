package de.frauas.girokonto.user;

import de.frauas.girokonto.common.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// §1 Kontolöschung: erst prüfen, dann anonymisieren. Buchungen bleiben (Buchführung), zeigen aber
// beim Partner nur noch "Gelöschter Nutzer", weil Vor- und Nachname überschrieben werden.
@Service
public class AccountDeletionService {

    public record Check(boolean possible, List<String> reasons) {
    }

    static final String WRONG_PASSWORD = "Das Passwort ist falsch";
    static final String LOANS = "Erst alle Kredite abbezahlen";
    static final String SHARED = "Erst aus allen Gemeinschaftskonten austreten";
    static final String SAVINGS = "Erst alle Sparpläne auflösen";

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public AccountDeletionService(AppUserRepository users, PasswordEncoder passwordEncoder, JdbcTemplate jdbc,
                                  Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // Für die App (LO2): Voraussetzungen anzeigen, bevor der Nutzer das Passwort eingibt
    @Transactional(readOnly = true)
    public Check check(Long userId) {
        List<String> reasons = new ArrayList<>();
        if (count("SELECT COUNT(*) FROM loan WHERE user_id = ? AND status <> 'PAID_OFF'", userId) > 0) {
            reasons.add(LOANS);
        }
        if (count("""
                SELECT COUNT(*) FROM account_member m JOIN account a ON a.id = m.account_id
                 WHERE m.user_id = ? AND m.status = 'ACTIVE' AND a.status = 'ACTIVE'""", userId) > 0) {
            reasons.add(SHARED);
        }
        if (count("SELECT COUNT(*) FROM savings_plan WHERE user_id = ? AND status IN ('ACTIVE', 'PAUSED')", userId) > 0) {
            reasons.add(SAVINGS);
        }
        // Girokonto genau 0 €, und kein Geld auf Tagesgeld/Sparkonten (sonst wäre es weg)
        jdbc.query("""
                        SELECT a.type, a.name, COALESCE(SUM(bl.amount_cents), 0) AS balance
                          FROM account a LEFT JOIN booking_line bl ON bl.account_id = a.id
                         WHERE a.owner_id = ? AND a.status = 'ACTIVE' AND a.type IN ('MAIN', 'CALL', 'SAVINGS')
                         GROUP BY a.id, a.type, a.name ORDER BY a.id""",
                rs -> {
                    long balance = rs.getLong("balance");
                    if (balance != 0) {
                        reasons.add("MAIN".equals(rs.getString("type"))
                                ? "Das Girokonto muss genau 0,00 € haben (jetzt " + euro(balance) + " €)"
                                : "Auf „" + rs.getString("name") + "“ sind noch " + euro(balance) + " €");
                    }
                }, userId);
        return new Check(reasons.isEmpty(), reasons);
    }

    @Transactional
    public void delete(Long userId, String password) {
        AppUser user = users.findById(userId).orElseThrow(() -> ApiException.notFound("Nutzer nicht gefunden"));
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw ApiException.badRequest(WRONG_PASSWORD);   // 400, nicht 401 – sonst meldet die App ab
        }
        Check check = check(userId);
        if (!check.possible()) {
            throw ApiException.badRequest(String.join(" · ", check.reasons()));
        }
        Timestamp now = Timestamp.from(clock.instant());

        // Person anonymisieren. E-Mail und Telefon sind UNIQUE → Platzhalter, damit beide wieder frei sind.
        // Neues token_version → alle Access-Tokens ungültig; Passwort-Hash "!" passt zu keinem Passwort.
        jdbc.update("""
                UPDATE app_user
                   SET first_name = 'Gelöschter', last_name = 'Nutzer',
                       email = 'geloescht-' || id || '@phd-kontor.invalid', phone = 'geloescht-' || id,
                       pending_email = NULL, birth_date = NULL, password_hash = '!', monthly_salary_cents = 0,
                       failed_logins = 0, locked_until = NULL, token_version = token_version + 1, deleted_at = ?
                 WHERE id = ?""", now, userId);
        jdbc.update("DELETE FROM refresh_token WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM mail_code WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM card WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM notification WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM fixed_cost WHERE user_id = ?", userId);                               // FA1 Fixkosten
        jdbc.update("DELETE FROM contact WHERE owner_id = ? OR contact_user_id = ?", userId, userId);  // eigene + bei anderen
        jdbc.update("DELETE FROM account_member WHERE user_id = ?", userId);                           // offene Einladungen
        jdbc.update("UPDATE subscription SET status = 'CANCELLED', cancelled_at = ? WHERE user_id = ? AND status = 'ACTIVE'",
                now, userId);
        jdbc.update("UPDATE account SET status = 'CLOSED' WHERE owner_id = ?", userId);
    }

    private int count(String sql, Long userId) {
        Integer n = jdbc.queryForObject(sql, Integer.class, userId);
        return n == null ? 0 : n;
    }

    private static String euro(long cents) {
        return String.format(Locale.GERMANY, "%,.2f", cents / 100.0);
    }
}
