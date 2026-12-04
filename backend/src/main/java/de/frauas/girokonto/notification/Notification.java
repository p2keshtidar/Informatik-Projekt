package de.frauas.girokonto.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

// In-App-Benachrichtigung (Tabelle notification aus V1, approval_request_id aus V3)
@Entity
@Table(name = "notification")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    // z. B. SALARY, TRANSFER_IN, SAVINGS_SKIPPED, APPROVAL_REQUEST
    @Column(nullable = false, length = 30)
    private String type;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, length = 300)
    private String body;

    @Column(name = "booking_id")
    private Long bookingId;

    @Column(name = "approval_request_id")
    private Long approvalRequestId;

    @Column(name = "is_read", nullable = false)
    private boolean read;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Notification() {
        // für JPA
    }

    public Notification(Long userId, String type, String title, String body, Long bookingId,
                        Long approvalRequestId, Instant createdAt) {
        this.userId = userId;
        this.type = type;
        this.title = title;
        this.body = body;
        this.bookingId = bookingId;
        this.approvalRequestId = approvalRequestId;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public String getType() { return type; }
    public String getTitle() { return title; }
    public String getBody() { return body; }
    public Long getBookingId() { return bookingId; }
    public Long getApprovalRequestId() { return approvalRequestId; }
    public boolean isRead() { return read; }
    public Instant getCreatedAt() { return createdAt; }

    public void setRead(boolean read) { this.read = read; }
}
