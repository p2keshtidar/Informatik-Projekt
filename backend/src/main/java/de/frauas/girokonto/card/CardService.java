package de.frauas.girokonto.card;

import de.frauas.girokonto.account.Account;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.notification.NotificationService;
import de.frauas.girokonto.user.AppUser;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

// Digitale Karte (§1: wird bei der Kontoeröffnung ausgegeben) und Prüfung vor Kartenzahlungen (§3.1)
@Service
public class CardService {

    // fiktive Bankleitzahl der Karten (Issuer Identification Number), 6 Stellen
    static final String BIN = "540012";
    static final int VALID_YEARS = 4;
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");   // "heute" für das Tageslimit
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CardRepository cards;
    private final CardCrypto crypto;
    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;
    private final NotificationService notifications;

    public CardService(CardRepository cards, CardCrypto crypto, NamedParameterJdbcTemplate jdbc, Clock clock,
                       NotificationService notifications) {
        this.cards = cards;
        this.crypto = crypto;
        this.jdbc = jdbc;
        this.clock = clock;
        this.notifications = notifications;
    }

    // Bei der Kontoeröffnung: 16-stellige Nummer mit Luhn-Prüfziffer, 3-stelliger CVC, gültig 4 Jahre.
    // Hat der Nutzer schon eine Karte, bleibt es bei der einen.
    @Transactional
    public Card createFor(AppUser user, Account mainAccount) {
        return cards.findByUserId(user.getId()).orElseGet(() -> {
            String pan = newPan();
            String cvc = String.format("%03d", RANDOM.nextInt(1000));
            LocalDate expiry = LocalDate.now(clock.withZone(ZONE)).plusYears(VALID_YEARS);
            return cards.save(new Card(user.getId(), mainAccount.getId(), crypto.encrypt(pan), pan.substring(12),
                    crypto.encrypt(cvc), expiry.getMonthValue(), expiry.getYear()));
        });
    }

    @Transactional(readOnly = true)
    public CardDto cardOf(Long userId) {
        return cards.findByUserId(userId).map(CardDto::from)
                .orElseThrow(() -> ApiException.notFound("Du hast noch keine Karte"));
    }

    // Für Kartenzahlungen im Shop (David, DA2), vor dem Buchen aufrufen:
    // Karte gesperrt → 400 · Kartenzahlungen heute + dieser Betrag über dem Tageslimit → 400.
    // Die Deckung des Kontos prüft der Aufrufer selbst.
    @Transactional(readOnly = true)
    public Card requireUsable(Long userId, long amountCents) {
        Card card = cards.findByUserId(userId)
                .orElseThrow(() -> ApiException.badRequest("Du hast keine Karte"));
        if (card.getStatus() != Card.Status.ACTIVE) {
            throw ApiException.badRequest("Die Karte ist gesperrt");
        }
        long today = spentToday(card);
        if (today + amountCents > card.getDailyLimitCents()) {
            // §5 Sicherheitswarnung (NB1) – bleibt trotz Fehler gespeichert (eigene Transaktion)
            notifications.warnOncePerDay(userId, "LIMIT_EXCEEDED", "Tageslimit der Karte erreicht",
                    "Eine Kartenzahlung über " + euro(amountCents) + " € wurde abgelehnt. Tageslimit "
                            + euro(card.getDailyLimitCents()) + " €, heute schon " + euro(today) + " €.");
            throw ApiException.badRequest("Das Tageslimit der Karte ist erreicht (" + euro(card.getDailyLimitCents())
                    + " €, heute schon " + euro(today) + " €)");
        }
        return card;
    }

    // Summe der Kartenzahlungen (Typ CARD) vom Kartenkonto seit heute 0:00 Uhr deutscher Zeit
    long spentToday(Card card) {
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        Long sum = jdbc.queryForObject("""
                        SELECT COALESCE(SUM(-bl.amount_cents), 0)
                          FROM booking_line bl
                          JOIN booking b ON b.id = bl.booking_id
                         WHERE bl.account_id = :accountId
                           AND b.type = 'CARD'
                           AND bl.amount_cents < 0
                           AND b.booked_at >= :from
                        """,
                new MapSqlParameterSource("accountId", card.getAccountId())
                        .addValue("from", Timestamp.from(today.atStartOfDay(ZONE).toInstant())),
                Long.class);
        return sum == null ? 0 : sum;
    }

    // BIN + 9 Zufallsziffern + Luhn-Prüfziffer = 16 Stellen
    static String newPan() {
        StringBuilder sb = new StringBuilder(BIN);
        while (sb.length() < 15) {
            sb.append(RANDOM.nextInt(10));
        }
        return sb.append(luhnCheckDigit(sb.toString())).toString();
    }

    // Luhn: von rechts jede zweite Ziffer verdoppeln (über 9 → minus 9), alles summieren,
    // Prüfziffer ergänzt die Summe auf ein Vielfaches von 10
    static int luhnCheckDigit(String digitsWithoutCheck) {
        int sum = 0;
        boolean doubleIt = true;   // die Ziffer direkt links von der Prüfziffer wird verdoppelt
        for (int i = digitsWithoutCheck.length() - 1; i >= 0; i--) {
            int d = digitsWithoutCheck.charAt(i) - '0';
            if (doubleIt) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubleIt = !doubleIt;
        }
        return (10 - sum % 10) % 10;
    }

    static boolean luhnValid(String number) {
        return luhnCheckDigit(number.substring(0, number.length() - 1))
                == number.charAt(number.length() - 1) - '0';
    }

    private static String euro(long cents) {
        return String.format(java.util.Locale.GERMANY, "%,.2f", cents / 100.0);
    }
}
