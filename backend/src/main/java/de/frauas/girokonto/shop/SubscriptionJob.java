package de.frauas.girokonto.shop;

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

import java.sql.Timestamp;
import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;

// §3.1 Monatslauf (order 40): jedes aktive Abo einmal je Monat abbuchen.
// Nur Deckung prüfen (kein Kartenlimit, läuft automatisch). Keine Deckung → SKIPPED + Benachrichtigung.
@Component
public class SubscriptionJob implements MonthlyJob {

    record DueSubscription(Long id, Long userId, long monthlyCents, String merchant, String product,
                           String category) {
    }

    private final JdbcTemplate jdbc;
    private final AccountRepository accounts;
    private final BookingService bookingService;
    private final ShopService shop;
    private final NotificationService notifications;
    private final Clock clock;

    public SubscriptionJob(JdbcTemplate jdbc, AccountRepository accounts, BookingService bookingService,
                           ShopService shop, NotificationService notifications, Clock clock) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.bookingService = bookingService;
        this.shop = shop;
        this.notifications = notifications;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "SUBSCRIPTION";
    }

    @Override
    public int order() {
        return 40;
    }

    @Override
    @Transactional // im Monatslauf läuft schon eine Transaktion, in Tests startet sie hier
    public void run(YearMonth period) {
        Long merchant = shop.merchantAccountId();
        // aktive Abos, die für diesen Monat noch keine Zeile haben
        List<DueSubscription> due = jdbc.query("""
                SELECT s.id, s.user_id, s.monthly_cents, m.name AS merchant, p.name AS product, c.name AS category
                FROM subscription s
                JOIN product p ON p.id = s.product_id
                JOIN merchant m ON m.id = p.merchant_id
                JOIN category c ON c.id = m.category_id
                WHERE s.status = 'ACTIVE'
                  AND NOT EXISTS (SELECT 1 FROM subscription_execution e
                                  WHERE e.subscription_id = s.id AND e.period = ?)
                ORDER BY s.id""",
                (rs, i) -> new DueSubscription(rs.getLong("id"), rs.getLong("user_id"), rs.getLong("monthly_cents"),
                        rs.getString("merchant"), rs.getString("product"), rs.getString("category")),
                period.toString());
        for (DueSubscription s : due) {
            charge(s, period, merchant);
        }
    }

    private void charge(DueSubscription s, YearMonth period, Long merchant) {
        Long main = accounts.findByOwnerIdAndType(s.userId(), AccountType.MAIN).orElseThrow().getId();
        bookingService.lockAccounts(List.of(main, merchant));
        Timestamp now = Timestamp.from(clock.instant());
        if (accounts.balanceOf(main) < s.monthlyCents()) {
            jdbc.update("""
                    INSERT INTO subscription_execution (subscription_id, period, status, executed_at)
                    VALUES (?, ?, 'SKIPPED', ?)""",
                    s.id(), period.toString(), now);
            notifications.notify(s.userId(), "SUBSCRIPTION_SKIPPED", "Abo nicht bezahlt",
                    String.format(Locale.GERMANY, "%s %s: nicht genug Geld auf dem Girokonto (%,.2f € nötig).",
                            s.merchant(), s.product(), s.monthlyCents() / 100.0));
            return;
        }
        Booking booking = bookingService.book(BookingType.SUBSCRIPTION,
                s.merchant() + " · " + s.product() + " " + period,
                "sub-" + s.id() + "-" + period, s.userId(),
                new Line(main, -s.monthlyCents(), s.category()),
                new Line(merchant, s.monthlyCents(), null));
        jdbc.update("""
                INSERT INTO subscription_execution (subscription_id, period, status, booking_id, executed_at)
                VALUES (?, ?, 'EXECUTED', ?, ?)""",
                s.id(), period.toString(), booking.getId(), now);
    }
}
