package de.frauas.girokonto.analysis;

import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.loan.AffordabilityService;
import de.frauas.girokonto.loan.AffordabilityService.Affordability;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// FA1 Finanzanalyse: Einnahmen, Ausgaben nach Kategorie (mit Vormonat), feste Ausgaben, frei verfügbar
// und Empfehlungen für einen Monat. Grundlage ist nur das Girokonto (MAIN) des Nutzers.
// "Frei verfügbar" rechnet AffordabilityService – dieselbe Formel wie die Kreditprüfung (§3.4):
//   Gehalt − (Fixkosten + aktive Sparraten + Kreditraten + Abos als sonstige Verpflichtungen)
@Service
public class AnalysisService {

    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    static final double SAVINGS_SHARE = 0.20;           // empfohlene Sparrate = 20 % von frei verfügbar
    static final long MIN_SAVINGS_RATE = 1000;          // mindestens 10,00 €
    static final double CATEGORY_UP_FACTOR = 1.25;      // Hinweis ab +25 % …
    static final long CATEGORY_UP_MIN_CENTS = 2000;     // … und mindestens 20,00 € mehr
    static final int EMERGENCY_MONTHS = 3;              // Notgroschen = 3 × feste Ausgaben

    public record Income(long totalCents, long salaryCents, long loanPayoutCents, long otherCents) {
    }

    public record CategoryExpense(String category, long cents, double percent, long previousCents, Double changePercent) {
    }

    public record Expenses(long totalCents, long previousTotalCents, List<CategoryExpense> byCategory) {
    }

    public record Fixed(long ownCents, long subscriptionsCents, long savingsRatesCents, long loanRatesCents,
                        long totalCents) {
    }

    public record Suggestion(String type, Long cents, String category, String text) {
    }

    public record Analysis(String month, String label, boolean complete, long salaryCents, Income income,
                           Expenses expenses, Fixed fixed, long freeCents, Double savingsQuotePercent,
                           long balanceCents, List<Suggestion> suggestions) {
    }

    private record Line(String type, long cents, String category) {
    }

    private final JdbcTemplate jdbc;
    private final FixedCostService fixedCosts;
    private final AffordabilityService affordability;
    private final Clock clock;

    public AnalysisService(JdbcTemplate jdbc, FixedCostService fixedCosts, AffordabilityService affordability,
                           Clock clock) {
        this.jdbc = jdbc;
        this.fixedCosts = fixedCosts;
        this.affordability = affordability;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Analysis analyse(Long userId, YearMonth requested) {
        YearMonth current = YearMonth.now(clock.withZone(ZONE));
        YearMonth month = requested == null ? current : requested;
        if (month.isAfter(current)) {
            throw ApiException.badRequest("Dieser Monat liegt in der Zukunft");
        }
        Long account = mainAccount(userId);

        List<Line> lines = lines(account, month);
        List<Line> previous = lines(account, month.minusMonths(1));

        // Einnahmen
        long in = 0;
        long salaryIn = 0;
        long loanIn = 0;
        for (Line l : lines) {
            if (l.cents() > 0) {
                in += l.cents();
                if ("SALARY".equals(l.type())) {
                    salaryIn += l.cents();
                } else if ("LOAN_PAYOUT".equals(l.type())) {
                    loanIn += l.cents();
                }
            }
        }
        Income income = new Income(in, salaryIn, loanIn, in - salaryIn - loanIn);

        // Ausgaben nach Kategorie, größte zuerst
        Map<String, Long> now = byCategory(lines);
        Map<String, Long> before = byCategory(previous);
        long outTotal = now.values().stream().mapToLong(Long::longValue).sum();
        long prevTotal = before.values().stream().mapToLong(Long::longValue).sum();
        List<CategoryExpense> categories = new ArrayList<>();
        for (Map.Entry<String, Long> e : now.entrySet()) {
            long prev = before.getOrDefault(e.getKey(), 0L);
            categories.add(new CategoryExpense(e.getKey(), e.getValue(), percent(e.getValue(), outTotal), prev,
                    prev == 0 ? null : round1((e.getValue() - prev) * 100.0 / prev)));
        }
        categories.sort(Comparator.comparingLong(CategoryExpense::cents).reversed()
                .thenComparing(CategoryExpense::category));
        Expenses expenses = new Expenses(outTotal, prevTotal, categories);

        // feste Ausgaben + frei verfügbar (gleiche Formel wie die Kreditprüfung)
        long own = fixedCosts.total(userId);
        long subscriptions = subscriptions(userId);
        Affordability a = affordability.check(userId, own, subscriptions);
        Fixed fixed = new Fixed(own, subscriptions, a.savingsRatesCents(), a.loanRatesCents(),
                own + subscriptions + a.savingsRatesCents() + a.loanRatesCents());
        Double quote = a.incomeCents() == 0 ? null : round1(a.savingsRatesCents() * 100.0 / a.incomeCents());
        long balance = balance(account);

        List<Suggestion> suggestions = suggestions(a, fixed, balance, categories, month);
        return new Analysis(month.toString(), label(month), month.isBefore(current), a.incomeCents(), income,
                expenses, fixed, a.freeCents(), quote, balance, suggestions);
    }

    private List<Suggestion> suggestions(Affordability a, Fixed fixed, long balance, List<CategoryExpense> categories,
                                         YearMonth month) {
        List<Suggestion> list = new ArrayList<>();
        if (a.incomeCents() == 0) {
            list.add(new Suggestion("SET_SALARY", null, null,
                    "Trag dein Monatsgehalt im Profil ein – dann bekommst du Spar- und Kreditempfehlungen."));
        } else if (a.freeCents() <= 0) {
            list.add(new Suggestion("OVER_BUDGET", a.freeCents(), null,
                    "Deine festen Ausgaben sind " + euro(-a.freeCents()) + " höher als dein Gehalt. "
                            + "Prüfe Fixkosten und Abos, bevor du sparst oder einen Kredit aufnimmst."));
        } else {
            long rate = savingsRate(a.freeCents());
            list.add(new Suggestion("SAVINGS_RATE", rate, null,
                    "Du könntest " + euro(rate) + " im Monat sparen (20 % von dem, was frei bleibt)."));
            list.add(new Suggestion("MAX_LOAN_RATE", a.maxRateCents(), null,
                    "Eine Kreditrate bis " + euro(a.maxRateCents()) + " im Monat wäre für dich tragbar."));
        }
        for (CategoryExpense c : categories) {
            if (c.previousCents() > 0 && c.cents() >= Math.round(c.previousCents() * CATEGORY_UP_FACTOR)
                    && c.cents() - c.previousCents() >= CATEGORY_UP_MIN_CENTS) {
                list.add(new Suggestion("CATEGORY_UP", c.cents() - c.previousCents(), c.category(),
                        c.category() + ": " + euro(c.cents() - c.previousCents()) + " mehr als im "
                                + monthName(month.minusMonths(1)) + " (+" + format1(c.changePercent()) + " %)."));
            }
        }
        if (fixed.subscriptionsCents() > 0) {
            list.add(new Suggestion("SUBSCRIPTIONS", fixed.subscriptionsCents(), null,
                    "Deine Abos kosten " + euro(fixed.subscriptionsCents()) + " im Monat – im Shop kannst du sie kündigen."));
        }
        if (fixed.totalCents() > 0 && balance < EMERGENCY_MONTHS * fixed.totalCents()) {
            list.add(new Suggestion("EMERGENCY_FUND", EMERGENCY_MONTHS * fixed.totalCents(), null,
                    "Als Notgroschen empfehlen sich " + euro(EMERGENCY_MONTHS * fixed.totalCents())
                            + " (3 Monate feste Ausgaben) auf dem Girokonto."));
        }
        return list;
    }

    // 20 % von frei verfügbar, auf 5 € abgerundet, mindestens 10 €, höchstens frei verfügbar
    static long savingsRate(long freeCents) {
        long rate = (long) Math.floor(freeCents * SAVINGS_SHARE / 500.0) * 500;
        return Math.min(freeCents, Math.max(MIN_SAVINGS_RATE, rate));
    }

    private Long mainAccount(Long userId) {
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM account WHERE owner_id = ? AND type = 'MAIN' ORDER BY id LIMIT 1", Long.class, userId);
        if (ids.isEmpty()) {
            throw ApiException.notFound("Kein Girokonto gefunden");
        }
        return ids.get(0);
    }

    private List<Line> lines(Long account, YearMonth month) {
        return jdbc.query("""
                        SELECT b.type, bl.amount_cents, COALESCE(bl.category, 'Sonstiges') AS category
                          FROM booking_line bl JOIN booking b ON b.id = bl.booking_id
                         WHERE bl.account_id = ? AND b.booked_at >= ? AND b.booked_at < ?""",
                (rs, i) -> new Line(rs.getString("type"), rs.getLong("amount_cents"), rs.getString("category")),
                account, start(month), start(month.plusMonths(1)));
    }

    private static Map<String, Long> byCategory(List<Line> lines) {
        Map<String, Long> map = new LinkedHashMap<>();
        for (Line l : lines) {
            if (l.cents() < 0) {
                map.merge(l.category(), -l.cents(), Long::sum);
            }
        }
        return map;
    }

    private long subscriptions(Long userId) {
        Long sum = jdbc.queryForObject(
                "SELECT COALESCE(SUM(monthly_cents), 0) FROM subscription WHERE user_id = ? AND status = 'ACTIVE'",
                Long.class, userId);
        return sum == null ? 0 : sum;
    }

    private long balance(Long account) {
        Long sum = jdbc.queryForObject("SELECT COALESCE(SUM(amount_cents), 0) FROM booking_line WHERE account_id = ?",
                Long.class, account);
        return sum == null ? 0 : sum;
    }

    private static Timestamp start(YearMonth m) {
        return Timestamp.from(m.atDay(1).atStartOfDay(ZONE).toInstant());
    }

    static String label(YearMonth m) {
        return monthName(m) + " " + m.getYear();
    }

    private static String monthName(YearMonth m) {
        return m.getMonth().getDisplayName(TextStyle.FULL, Locale.GERMANY);
    }

    private static double percent(long part, long total) {
        return total == 0 ? 0 : round1(part * 100.0 / total);
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static String format1(Double v) {
        return String.format(Locale.GERMANY, "%.1f", v);
    }

    static String euro(long cents) {
        return String.format(Locale.GERMANY, "%,.2f €", cents / 100.0);
    }
}
