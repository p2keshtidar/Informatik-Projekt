package de.frauas.girokonto.savings;

import de.frauas.girokonto.account.AccountRepository;
import de.frauas.girokonto.account.AccountType;
import de.frauas.girokonto.booking.Booking;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import de.frauas.girokonto.notification.NotificationService;
import de.frauas.girokonto.sim.MonthlyJob;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// §3.2 Monatslauf, nach dem Gehalt: Sparrate vom Girokonto einziehen und den Depotanteil in Fonds anlegen.
// Nicht gedeckt → SKIPPED (keine Teilabbuchung) + Benachrichtigung, im nächsten Monat wird es wieder versucht.
@Component
public class SavingsRateJob implements MonthlyJob {

    private final SavingsPlanRepository plans;
    private final DepotPositionRepository positions;
    private final SavingsService savings;
    private final AccountRepository accounts;
    private final BookingService bookingService;
    private final NotificationService notifications;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public SavingsRateJob(SavingsPlanRepository plans, DepotPositionRepository positions, SavingsService savings,
                          AccountRepository accounts, BookingService bookingService,
                          NotificationService notifications, JdbcTemplate jdbc, Clock clock) {
        this.plans = plans;
        this.positions = positions;
        this.savings = savings;
        this.accounts = accounts;
        this.bookingService = bookingService;
        this.notifications = notifications;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "SAVINGS_RATE";
    }

    @Override
    public int order() {
        return 20;
    }

    @Override
    @Transactional   // im Monatslauf läuft schon eine Transaktion, in Tests startet sie hier
    public void run(YearMonth period) {
        Long depot = savings.depotAccountId();
        for (SavingsPlan plan : plans.findByStatusOrderById(SavingsPlan.ACTIVE)) {
            // erste Rate erst im Monat nach dem Anlegen, und je Monat nur einmal
            if (!YearMonth.from(plan.getCreatedAt().atZone(SavingsService.ZONE)).isBefore(period)
                    || alreadyDone(plan.getId(), period)) {
                continue;
            }
            runPlan(plan, period, depot);
        }
    }

    private void runPlan(SavingsPlan plan, YearMonth period, Long depot) {
        Long main = accounts.findByOwnerIdAndType(plan.getUserId(), AccountType.MAIN).orElseThrow().getId();
        bookingService.lockAccounts(List.of(main, plan.getAccountId(), depot));

        long rate = plan.getMonthlyRateCents();
        if (accounts.balanceOf(main) < rate) {
            jdbc.update("INSERT INTO savings_execution (plan_id, period, status, executed_at) VALUES (?, ?, 'SKIPPED', ?)",
                    plan.getId(), period.toString(), java.sql.Timestamp.from(clock.instant()));
            notifications.notify(plan.getUserId(), "SAVINGS_SKIPPED", "Sparrate ausgesetzt",
                    String.format(Locale.GERMANY, "Für \"%s\" war nicht genug Geld auf dem Girokonto (%,.2f € nötig).",
                            plan.getName(), rate / 100.0));
            return;
        }

        long depotCents = plan.getRiskLevel().depotCents(rate);
        long cashCents = rate - depotCents;
        List<Line> lines = new ArrayList<>();
        lines.add(new Line(main, -rate, SavingsService.CATEGORY));
        lines.add(new Line(plan.getAccountId(), cashCents, SavingsService.CATEGORY));
        if (depotCents > 0) {
            lines.add(new Line(depot, depotCents, null));
        }
        Booking booking = bookingService.book(BookingType.SAVINGS_RATE, "Sparrate " + plan.getName() + " " + period,
                "savings-" + plan.getId() + "-" + period, null, lines);

        buyFunds(plan.getId(), depotCents);
        jdbc.update("""
                        INSERT INTO savings_execution (plan_id, period, status, booking_id, executed_at)
                        VALUES (?, ?, 'EXECUTED', ?, ?)""",
                plan.getId(), period.toString(), booking.getId(), java.sql.Timestamp.from(clock.instant()));
    }

    // Depotanteil gleichmäßig auf alle Fonds verteilen (ein Rest-Cent geht an den ersten)
    private void buyFunds(Long planId, long depotCents) {
        List<DepotPosition> list = positions.findByPlanIdOrderByFundCode(planId);
        if (depotCents <= 0 || list.isEmpty()) {
            return;
        }
        long each = depotCents / list.size();
        long rest = depotCents - each * list.size();
        for (int i = 0; i < list.size(); i++) {
            long cents = each + (i == 0 ? rest : 0);
            if (cents > 0) {
                DepotPosition p = list.get(i);
                p.buy(cents, savings.currentPrice(p.getFundCode()));
            }
        }
    }

    private boolean alreadyDone(Long planId, YearMonth period) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM savings_execution WHERE plan_id = ? AND period = ?",
                Integer.class, planId, period.toString());
        return n != null && n > 0;
    }
}
