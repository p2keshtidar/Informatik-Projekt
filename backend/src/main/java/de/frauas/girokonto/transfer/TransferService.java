package de.frauas.girokonto.transfer;

import de.frauas.girokonto.account.Account;
import de.frauas.girokonto.account.AccountRepository;
import de.frauas.girokonto.account.AccountService;
import de.frauas.girokonto.account.AccountType;
import de.frauas.girokonto.booking.Booking;
import de.frauas.girokonto.booking.BookingRepository;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.config.SecurityProperties;
import de.frauas.girokonto.contact.ContactService;
import de.frauas.girokonto.notification.NotificationService;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// Systeminterne Überweisung (§2) mit Sicherheitscheck: Betrag > 0, nicht an dasselbe Konto,
// Deckung, Tageslimit. Kategorie "Sonstiges" (§3.1).
@Service
public class TransferService {

    static final String CATEGORY = "Sonstiges";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");   // "heute" für das Tageslimit

    private final RecipientResolver resolver;
    private final AccountService accountService;
    private final AccountRepository accounts;
    private final BookingService bookingService;
    private final BookingRepository bookings;
    private final NamedParameterJdbcTemplate jdbc;
    private final SecurityProperties.Transfer props;
    private final Clock clock;
    private final ContactService contacts;
    private final NotificationService notifications;

    public TransferService(RecipientResolver resolver, AccountService accountService, AccountRepository accounts,
                           BookingService bookingService, BookingRepository bookings,
                           NamedParameterJdbcTemplate jdbc, SecurityProperties.Transfer props, Clock clock,
                           ContactService contacts, NotificationService notifications) {
        this.resolver = resolver;
        this.accountService = accountService;
        this.accounts = accounts;
        this.bookingService = bookingService;
        this.bookings = bookings;
        this.jdbc = jdbc;
        this.props = props;
        this.clock = clock;
        this.contacts = contacts;
        this.notifications = notifications;
    }

    // Nur prüfen, wer das Geld bekommt (Schritt 1 in der App)
    @Transactional(readOnly = true)
    public RecipientDto check(Long userId, String recipient) {
        RecipientResolver.Recipient r = resolver.resolve(recipient);
        if (r.user().getId().equals(userId)) {
            throw ApiException.badRequest("Du kannst nicht an dich selbst überweisen");
        }
        return new RecipientDto(r.name(), RecipientResolver.maskIban(r.account().getIban()));
    }

    // Vom Girokonto des Nutzers (POST /api/transfers)
    @Transactional
    public TransferResultDto transferFromMain(Long userId, TransferRequest req) {
        Account main = accounts.findByOwnerIdAndType(userId, AccountType.MAIN)
                .orElseThrow(() -> ApiException.notFound("Du hast noch kein Girokonto"));
        return transfer(userId, main.getId(), req);
    }

    @Transactional
    public TransferResultDto transfer(Long userId, Long fromAccountId, TransferRequest req) {
        accountService.requireOwnAccount(userId, fromAccountId);
        return transferChecked(userId, fromAccountId, req, false);
    }

    // Von einem Gemeinschaftskonto: die Berechtigung hat der SharedAccountService schon geprüft.
    // Auch an das eigene Girokonto erlaubt (Geld aus dem Gemeinschaftskonto nehmen).
    @Transactional
    public TransferResultDto transferFromShared(Long userId, Long sharedAccountId, TransferRequest req) {
        return transferChecked(userId, sharedAccountId, req, true);
    }

    private TransferResultDto transferChecked(Long userId, Long fromAccountId, TransferRequest req,
                                              boolean toOwnMainAllowed) {

        // Gleiche Anfrage noch einmal (Doppelklick, Netzfehler): das Ergebnis der ersten zurückgeben,
        // ohne erneut zu prüfen – sonst käme z. B. "nicht genug Guthaben", obwohl schon gebucht ist.
        String key = "transfer-" + userId + "-" + req.idempotencyKey().trim();
        Optional<Booking> done = bookings.findByIdempotencyKey(key);
        if (done.isPresent()) {
            return new TransferResultDto(done.get().getId(), accounts.balanceOf(fromAccountId));
        }

        long amount = req.amountCents();
        if (amount <= 0) {
            throw ApiException.badRequest("Der Betrag muss größer als 0 sein");
        }
        RecipientResolver.Recipient to = resolver.resolve(req.recipient());
        if (to.account().getId().equals(fromAccountId) || (!toOwnMainAllowed && to.user().getId().equals(userId))) {
            throw ApiException.badRequest("Du kannst nicht an dich selbst überweisen");
        }

        // Beide Konten sperren, dann prüfen und buchen – so kann keine zweite Überweisung dazwischen
        bookingService.lockAccounts(List.of(fromAccountId, to.account().getId()));

        if (accounts.balanceOf(fromAccountId) < amount) {
            throw ApiException.badRequest("Nicht genug Guthaben");
        }
        long today = sentToday(fromAccountId);
        if (today + amount > props.dailyLimitCents()) {
            // §5 Sicherheitswarnung (NB1) – bleibt trotz Fehler gespeichert (eigene Transaktion)
            notifications.warnOncePerDay(userId, "LIMIT_EXCEEDED", "Tageslimit für Überweisungen erreicht",
                    "Eine Überweisung über " + euro(amount) + " € wurde abgelehnt. Tageslimit "
                            + euro(props.dailyLimitCents()) + " €, heute schon " + euro(today) + " € überwiesen.");
            throw ApiException.badRequest("Tageslimit von " + euro(props.dailyLimitCents())
                    + " € überschritten (heute schon " + euro(today) + " €)");
        }

        Booking booking = bookingService.book(BookingType.TRANSFER, req.purpose().trim(), key, userId,
                new Line(fromAccountId, -amount, CATEGORY),
                new Line(to.account().getId(), amount, CATEGORY));
        if (Boolean.TRUE.equals(req.saveContact()) && !to.user().getId().equals(userId)) {
            contacts.addQuietly(userId, to.user().getId());
        }
        notifyBoth(userId, to, amount, req.purpose().trim(), booking.getId());
        return new TransferResultDto(booking.getId(), accounts.balanceOf(fromAccountId));
    }

    // §5 Benachrichtigungen (NB1): Absender "ausgeführt", Empfänger "Geldeingang" – beide mit Buchung.
    // Geht das Geld vom Gemeinschaftskonto aufs eigene Girokonto, reicht die eine Nachricht.
    private void notifyBoth(Long senderId, RecipientResolver.Recipient to, long amount, String purpose, Long bookingId) {
        String betrag = euro(amount) + " €";
        notifications.notify(senderId, "TRANSFER_SENT", "Überweisung ausgeführt",
                betrag + " an " + to.name() + ": „" + purpose + "“", bookingId, null);
        if (!to.user().getId().equals(senderId)) {
            notifications.notify(to.user().getId(), "MONEY_IN", "Geldeingang: +" + betrag,
                    nameOf(senderId) + " hat dir " + betrag + " überwiesen: „" + purpose + "“", bookingId, null);
        }
    }

    private String nameOf(Long userId) {
        return jdbc.queryForObject("SELECT first_name || ' ' || last_name FROM app_user WHERE id = :id",
                new MapSqlParameterSource("id", userId), String.class);
    }

    // Summe der Überweisungen von diesem Konto seit heute 0:00 Uhr (deutsche Zeit)
    private long sentToday(Long accountId) {
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        Long sum = jdbc.queryForObject("""
                        SELECT COALESCE(SUM(-bl.amount_cents), 0)
                          FROM booking_line bl
                          JOIN booking b ON b.id = bl.booking_id
                         WHERE bl.account_id = :accountId
                           AND b.type = 'TRANSFER'
                           AND bl.amount_cents < 0
                           AND b.booked_at >= :from
                        """,
                new MapSqlParameterSource("accountId", accountId)
                        .addValue("from", Timestamp.from(today.atStartOfDay(ZONE).toInstant())),
                Long.class);
        return sum == null ? 0 : sum;
    }

    private static String euro(long cents) {
        return String.format(Locale.GERMANY, "%,.2f", cents / 100.0);
    }
}
