package de.frauas.girokonto.shop;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

// Alle Anfragen und Antworten von /api/shop
public final class ShopDtos {

    private ShopDtos() {
    }

    public record MerchantDto(Long id, String name, String category) {
    }

    public record ProductDto(Long id, Long merchantId, String name, long priceCents, boolean subscription) {
    }

    // idempotencyKey: doppelt tippen kauft nicht doppelt
    // accountId fehlt = Girokonto (mit Karte). accountId = Gemeinschaftskonto → Händlerzahlung von dort (§3.3)
    public record PurchaseRequest(@NotNull Long productId, @NotBlank @Size(max = 60) String idempotencyKey,
                                  Long accountId) {
    }

    // subscriptionId nur bei Abo-Produkten (sonst null)
    public record PurchaseDto(Long bookingId, long newBalanceCents, Long subscriptionId) {
    }

    public record SubscriptionDto(Long id, String merchant, String product, long monthlyCents, String status,
                                  Instant startedAt) {
    }
}
