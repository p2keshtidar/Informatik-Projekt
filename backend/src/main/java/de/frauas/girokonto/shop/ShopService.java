package de.frauas.girokonto.shop;

import de.frauas.girokonto.account.AccountRepository;
import de.frauas.girokonto.account.AccountType;
import de.frauas.girokonto.booking.Booking;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import de.frauas.girokonto.card.CardService;
import de.frauas.girokonto.shared.SharedAccountService;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.notification.NotificationService;
import de.frauas.girokonto.shop.ShopDtos.MerchantDto;
import de.frauas.girokonto.shop.ShopDtos.ProductDto;
import de.frauas.girokonto.shop.ShopDtos.PurchaseDto;
import de.frauas.girokonto.shop.ShopDtos.PurchaseRequest;
import de.frauas.girokonto.shop.ShopDtos.SubscriptionDto;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

// §3.1 Online-Shop: Händler, Produkte, Kartenzahlung, Abo
@Service
public class ShopService {

    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    static final String MERCHANT_ACCOUNT = "HAENDLER";

    // Produkt mit Händler und Kategorie des Händlers
    record Product(Long id, String name, long priceCents, boolean subscription, String merchant, String category) {
    }

    private final JdbcTemplate jdbc;
    private final AccountRepository accounts;
    private final BookingService bookingService;
    private final CardService cardService;
    private final SharedAccountService sharedAccounts;
    private final Clock clock;
    private final NotificationService notifications;

    public ShopService(JdbcTemplate jdbc, AccountRepository accounts, BookingService bookingService,
                       CardService cardService, SharedAccountService sharedAccounts, Clock clock,
                       NotificationService notifications) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.bookingService = bookingService;
        this.cardService = cardService;
        this.sharedAccounts = sharedAccounts;
        this.clock = clock;
        this.notifications = notifications;
    }

    public List<MerchantDto> merchants() {
        return jdbc.query("""
                SELECT m.id, m.name, c.name AS category
                FROM merchant m JOIN category c ON c.id = m.category_id
                ORDER BY m.id""",
                (rs, i) -> new MerchantDto(rs.getLong("id"), rs.getString("name"), rs.getString("category")));
    }

    public List<ProductDto> products(Long merchantId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM merchant WHERE id = ?", Integer.class, merchantId);
        if (n == null || n == 0) {
            throw ApiException.notFound("Händler nicht gefunden");
        }
        return jdbc.query("""
                SELECT id, merchant_id, name, price_cents, is_subscription
                FROM product WHERE merchant_id = ? ORDER BY id""",
                (rs, i) -> new ProductDto(rs.getLong("id"), rs.getLong("merchant_id"), rs.getString("name"),
                        rs.getLong("price_cents"), rs.getBoolean("is_subscription")),
                merchantId);
    }

    // Kaufen mit der Karte vom Girokonto: Händler-Kategorie auf der Kundenzeile, HAENDLER bekommt das Geld.
    // Mit accountId vom Gemeinschaftskonto (ohne Karte, RESTRICTED nur bis Tageslimit, keine Abos).
    // Abo-Produkt: Abo anlegen + erste Monatsrate sofort (dieser Monat ist damit bezahlt).
    @Transactional
    public PurchaseDto purchase(Long userId, PurchaseRequest req) {
        Product p = product(req.productId());
        Long main = accounts.findByOwnerIdAndType(userId, AccountType.MAIN)
                .orElseThrow(() -> ApiException.badRequest("Du hast noch kein Girokonto")).getId();
        boolean shared = req.accountId() != null && !req.accountId().equals(main);
        Long from = shared ? req.accountId() : main;
        Long merchant = merchantAccountId();
        String key = "shop-" + userId + "-" + req.idempotencyKey();

        if (shared && p.subscription()) {
            throw ApiException.badRequest("Abos nur vom Girokonto");
        }
        if (p.subscription() && hasActive(userId, p.id())) {
            throw ApiException.conflict("Dieses Abo hast du schon");
        }
        bookingService.lockAccounts(List.of(from, merchant));
        if (shared) {
            sharedAccounts.requireCanSpend(userId, from, p.priceCents()); // kein Mitglied 403 · RESTRICTED-Limit 400
        }
        if (accounts.balanceOf(from) < p.priceCents()) {
            throw ApiException.badRequest("Nicht genug Guthaben");
        }
        if (!shared) {
            cardService.requireUsable(userId, p.priceCents()); // Karte gesperrt / Tageslimit → 400
        }

        BookingType type = p.subscription() ? BookingType.SUBSCRIPTION : BookingType.CARD;
        Booking booking = bookingService.book(type, p.merchant() + " · " + p.name(), key, userId,
                new Line(from, -p.priceCents(), p.category()),
                new Line(merchant, p.priceCents(), null));

        Long subscriptionId = null;
        if (p.subscription()) {
            subscriptionId = jdbc.queryForObject("""
                    INSERT INTO subscription (user_id, product_id, monthly_cents, started_at)
                    VALUES (?, ?, ?, ?) RETURNING id""",
                    Long.class, userId, p.id(), p.priceCents(), Timestamp.from(clock.instant()));
            jdbc.update("""
                    INSERT INTO subscription_execution (subscription_id, period, status, booking_id, executed_at)
                    VALUES (?, ?, 'EXECUTED', ?, ?)""",
                    subscriptionId, YearMonth.now(clock.withZone(ZONE)).toString(), booking.getId(),
                    Timestamp.from(clock.instant()));
        }
        // §5 ausgeführte Transaktion (NB1)
        notifications.notify(userId, "PAYMENT", shared ? "Zahlung vom Gemeinschaftskonto" : "Kartenzahlung",
                euro(p.priceCents()) + " € bei " + p.merchant() + " · " + p.name(), booking.getId(), null);
        return new PurchaseDto(booking.getId(), accounts.balanceOf(from), subscriptionId);
    }

    public List<SubscriptionDto> subscriptions(Long userId) {
        return jdbc.query("""
                SELECT s.id, m.name AS merchant, p.name AS product, s.monthly_cents, s.status, s.started_at
                FROM subscription s
                JOIN product p ON p.id = s.product_id
                JOIN merchant m ON m.id = p.merchant_id
                WHERE s.user_id = ?
                ORDER BY s.id""",
                (rs, i) -> new SubscriptionDto(rs.getLong("id"), rs.getString("merchant"), rs.getString("product"),
                        rs.getLong("monthly_cents"), rs.getString("status"),
                        rs.getTimestamp("started_at").toInstant()),
                userId);
    }

    // Kündigen: ab dem nächsten Monatslauf keine Abbuchung mehr
    @Transactional
    public SubscriptionDto cancel(Long userId, Long subscriptionId) {
        Long owner;
        try {
            owner = jdbc.queryForObject("SELECT user_id FROM subscription WHERE id = ?", Long.class, subscriptionId);
        } catch (EmptyResultDataAccessException e) {
            throw ApiException.notFound("Abo nicht gefunden");
        }
        if (!userId.equals(owner)) {
            throw ApiException.forbidden("Das ist nicht dein Abo");
        }
        int changed = jdbc.update("""
                UPDATE subscription SET status = 'CANCELLED', cancelled_at = ?
                WHERE id = ? AND status = 'ACTIVE'""",
                Timestamp.from(clock.instant()), subscriptionId);
        if (changed == 0) {
            throw ApiException.badRequest("Das Abo ist schon gekündigt");
        }
        return subscriptions(userId).stream().filter(s -> s.id().equals(subscriptionId)).findFirst().orElseThrow();
    }

    // ---------------------------------------------------------------- intern

    Long merchantAccountId() {
        return accounts.findFirstByTypeAndName(AccountType.SYSTEM, MERCHANT_ACCOUNT).orElseThrow().getId();
    }

    private Product product(Long productId) {
        try {
            return jdbc.queryForObject("""
                    SELECT p.id, p.name, p.price_cents, p.is_subscription, m.name AS merchant, c.name AS category
                    FROM product p
                    JOIN merchant m ON m.id = p.merchant_id
                    JOIN category c ON c.id = m.category_id
                    WHERE p.id = ?""",
                    (rs, i) -> new Product(rs.getLong("id"), rs.getString("name"), rs.getLong("price_cents"),
                            rs.getBoolean("is_subscription"), rs.getString("merchant"),
                            rs.getString("category")),
                    productId);
        } catch (EmptyResultDataAccessException e) {
            throw ApiException.notFound("Produkt nicht gefunden");
        }
    }

    private boolean hasActive(Long userId, Long productId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM subscription WHERE user_id = ? AND product_id = ? AND status = 'ACTIVE'",
                Integer.class, userId, productId);
        return n != null && n > 0;
    }

    private static String euro(long cents) {
        return String.format(java.util.Locale.GERMANY, "%,.2f", cents / 100.0);
    }
}
