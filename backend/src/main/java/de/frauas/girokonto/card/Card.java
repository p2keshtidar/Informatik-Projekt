package de.frauas.girokonto.card;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

// Digitale Karte, eine je Nutzer (Tabelle card aus V1).
// Kartennummer und CVC stehen nur verschlüsselt in der Datenbank (AES-256-GCM, siehe CardCrypto).
// Die Spalten der physischen Karte (physical_ordered_at, physical_booking_id) kommen mit V3 und §4 dazu.
@Entity
@Table(name = "card")
public class Card {

    public enum Status { ACTIVE, LOCKED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Column(name = "pan_encrypted", nullable = false, length = 200)
    private String panEncrypted;

    @JdbcTypeCode(SqlTypes.CHAR)   // Spalte ist CHAR(4), nicht VARCHAR
    @Column(name = "pan_last4", nullable = false, length = 4)
    private String panLast4;

    @Column(name = "cvc_encrypted", nullable = false, length = 200)
    private String cvcEncrypted;

    @Column(name = "expiry_month", nullable = false)
    private int expiryMonth;

    @Column(name = "expiry_year", nullable = false)
    private int expiryYear;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status = Status.ACTIVE;

    @Column(name = "daily_limit_cents", nullable = false)
    private long dailyLimitCents = 100_000L;   // 1.000,00 € wie in der Datenbank

    @Column(name = "online_enabled", nullable = false)
    private boolean onlineEnabled = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    // §4 physische Karte: beide null = nicht bestellt (ck_card_physical, V3)
    @Column(name = "physical_ordered_at")
    private Instant physicalOrderedAt;

    @Column(name = "physical_booking_id")
    private Long physicalBookingId;

    protected Card() {
        // für JPA
    }

    public Card(Long userId, Long accountId, String panEncrypted, String panLast4, String cvcEncrypted,
                int expiryMonth, int expiryYear) {
        this.userId = userId;
        this.accountId = accountId;
        this.panEncrypted = panEncrypted;
        this.panLast4 = panLast4;
        this.cvcEncrypted = cvcEncrypted;
        this.expiryMonth = expiryMonth;
        this.expiryYear = expiryYear;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public Long getAccountId() { return accountId; }
    public String getPanEncrypted() { return panEncrypted; }
    public String getPanLast4() { return panLast4; }
    public String getCvcEncrypted() { return cvcEncrypted; }
    public int getExpiryMonth() { return expiryMonth; }
    public int getExpiryYear() { return expiryYear; }
    public Status getStatus() { return status; }
    public long getDailyLimitCents() { return dailyLimitCents; }
    public boolean isOnlineEnabled() { return onlineEnabled; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPhysicalOrderedAt() { return physicalOrderedAt; }
    public boolean isPhysicalOrdered() { return physicalOrderedAt != null; }

    public void physicalOrdered(Instant at, Long bookingId) {
        this.physicalOrderedAt = at;
        this.physicalBookingId = bookingId;
    }

    public void setStatus(Status status) { this.status = status; }
    public void setDailyLimitCents(long dailyLimitCents) { this.dailyLimitCents = dailyLimitCents; }
}
