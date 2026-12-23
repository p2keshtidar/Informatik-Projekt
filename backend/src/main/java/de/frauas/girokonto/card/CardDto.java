package de.frauas.girokonto.card;

import java.time.Instant;

// Was die App über die Karte sieht. Nie die ganze Nummer, nie den CVC.
public record CardDto(
        String maskedNumber,     // "•••• •••• •••• 1234"
        String last4,
        int expiryMonth,
        int expiryYear,
        Card.Status status,
        long dailyLimitCents,
        boolean onlineEnabled,
        boolean physicalOrdered,    // §4 physische Karte schon bestellt?
        Instant physicalOrderedAt   // wann (null = nicht bestellt)
) {
    public static CardDto from(Card c) {
        return new CardDto("•••• •••• •••• " + c.getPanLast4(), c.getPanLast4(), c.getExpiryMonth(),
                c.getExpiryYear(), c.getStatus(), c.getDailyLimitCents(), c.isOnlineEnabled(),
                c.isPhysicalOrdered(), c.getPhysicalOrderedAt());
    }
}
