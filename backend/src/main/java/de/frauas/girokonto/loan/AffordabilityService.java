package de.frauas.girokonto.loan;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

// §3.4 Tragfähigkeitsprüfung:
//   frei verfügbar = Gehalt − (Fixausgaben + aktive Sparraten + bestehende Kreditraten + Sonstige)
//   tragbar nur, wenn frei verfügbar > 0 und die Rate höchstens 50 % davon ist.
// Einnahmen = nur das hinterlegte Monatsgehalt (keine Einmalzahlungen).
@Service
public class AffordabilityService {

    public record Affordability(long incomeCents, long fixedExpensesCents, long savingsRatesCents,
                                long loanRatesCents, long otherObligationsCents, long freeCents, long maxRateCents) {
    }

    private final JdbcTemplate jdbc;
    private final LoanRepository loans;

    public AffordabilityService(JdbcTemplate jdbc, LoanRepository loans) {
        this.jdbc = jdbc;
        this.loans = loans;
    }

    public Affordability check(Long userId, long fixedExpensesCents, long otherObligationsCents) {
        Long income = jdbc.queryForObject("SELECT monthly_salary_cents FROM app_user WHERE id = ?", Long.class, userId);
        Long savings = jdbc.queryForObject(
                "SELECT COALESCE(SUM(monthly_rate_cents), 0) FROM savings_plan WHERE user_id = ? AND status = 'ACTIVE'",
                Long.class, userId);
        long loanRates = loans.sumActiveRates(userId);
        long in = income == null ? 0 : income;
        long sav = savings == null ? 0 : savings;
        long free = in - (fixedExpensesCents + sav + loanRates + otherObligationsCents);
        return new Affordability(in, fixedExpensesCents, sav, loanRates, otherObligationsCents, free,
                Math.max(0, free / 2));
    }

    public static boolean affordable(Affordability a, long monthlyRateCents) {
        return a.freeCents() > 0 && monthlyRateCents * 2 <= a.freeCents();
    }
}
