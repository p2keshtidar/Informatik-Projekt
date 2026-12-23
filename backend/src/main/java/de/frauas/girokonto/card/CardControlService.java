package de.frauas.girokonto.card;

import de.frauas.girokonto.account.AccountRepository;
import de.frauas.girokonto.account.AccountType;
import de.frauas.girokonto.booking.Booking;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.notification.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

// §4 Kartensteuerung: sperren/entsperren (sofort), Tageslimit ändern, physische Karte bestellen (10 €, nur 1×).
// Eigener Service, damit CardService (Kontoeröffnung, Shop-Prüfung) unverändert bleibt.
@Service
public class CardControlService {

    static final long PHYSICAL_FEE_CENTS = 1_000;          // 10,00 €
    static final long MAX_LIMIT_CENTS = 200_000;           // 2.000,00 € (ck_card_limit in V1)
    static final String FEE_ACCOUNT = "GEBUEHREN";
    static final String ALREADY_ORDERED = "Die physische Karte ist schon bestellt";
    static final String NO_FUNDS = "Nicht genug Guthaben für die Gebühr von 10,00 €";

    private final CardRepository cards;
    private final AccountRepository accounts;
    private final BookingService bookingService;
    private final NotificationService notifications;
    private final Clock clock;

    public CardControlService(CardRepository cards, AccountRepository accounts, BookingService bookingService,
                              NotificationService notifications, Clock clock) {
        this.cards = cards;
        this.accounts = accounts;
        this.bookingService = bookingService;
        this.notifications = notifications;
        this.clock = clock;
    }

    // Notfall: sofort sperren – der nächste Kauf im Shop wird abgelehnt (CardService.requireUsable)
    @Transactional
    public CardDto lock(Long userId) {
        Card card = card(userId);
        card.setStatus(Card.Status.LOCKED);
        notifications.notify(userId, "CARD_LOCKED", "Karte gesperrt", "Deine Karte ist gesperrt. Zahlungen werden abgelehnt.");
        return CardDto.from(card);
    }

    @Transactional
    public CardDto unlock(Long userId) {
        Card card = card(userId);
        card.setStatus(Card.Status.ACTIVE);
        notifications.notify(userId, "CARD_UNLOCKED", "Karte entsperrt", "Deine Karte ist wieder aktiv.");
        return CardDto.from(card);
    }

    @Transactional
    public CardDto setLimit(Long userId, long dailyLimitCents) {
        if (dailyLimitCents < 0 || dailyLimitCents > MAX_LIMIT_CENTS) {
            throw ApiException.badRequest("Das Tageslimit muss zwischen 0,00 € und 2.000,00 € liegen");
        }
        Card card = card(userId);
        card.setDailyLimitCents(dailyLimitCents);
        return CardDto.from(card);
    }

    // §4: 10 € Gebühr vom Girokonto an GEBUEHREN (Buchung FEE), nur einmal möglich
    @Transactional
    public CardDto orderPhysical(Long userId) {
        Card card = card(userId);
        if (card.isPhysicalOrdered()) {
            throw ApiException.conflict(ALREADY_ORDERED);
        }
        Long main = card.getAccountId();
        Long fees = accounts.findFirstByTypeAndName(AccountType.SYSTEM, FEE_ACCOUNT).orElseThrow().getId();
        bookingService.lockAccounts(List.of(main, fees));
        if (accounts.balanceOf(main) < PHYSICAL_FEE_CENTS) {
            throw ApiException.badRequest(NO_FUNDS);
        }
        Booking fee = bookingService.book(BookingType.FEE, "Gebühr physische Karte", "card-physical-" + card.getId(),
                userId, new Line(main, -PHYSICAL_FEE_CENTS, "Sonstiges"), new Line(fees, PHYSICAL_FEE_CENTS, null));
        card.physicalOrdered(clock.instant(), fee.getId());
        notifications.notify(userId, "CARD_ORDERED", "Bestellung abgeschlossen",
                "Deine physische Karte ist bestellt. Die Gebühr von 10,00 € wurde abgebucht.");
        return CardDto.from(card);
    }

    private Card card(Long userId) {
        return cards.findByUserId(userId).orElseThrow(() -> ApiException.notFound("Du hast noch keine Karte"));
    }
}
