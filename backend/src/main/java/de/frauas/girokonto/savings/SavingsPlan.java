package de.frauas.girokonto.savings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "savings_plan")
public class SavingsPlan {

    public static final String ACTIVE = "ACTIVE";
    public static final String CLOSED = "CLOSED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    // eigenes Sparkonto (Typ SAVINGS) für das Sparguthaben
    @Column(name = "account_id", nullable = false, unique = true)
    private Long accountId;

    @Column(nullable = false)
    private String name;

    @Column(name = "target_cents", nullable = false)
    private long targetCents;

    // aus der Prognose: wann das Ziel voraussichtlich erreicht ist
    @Column(name = "target_date", nullable = false)
    private LocalDate targetDate;

    @Column(name = "monthly_rate_cents", nullable = false)
    private long monthlyRateCents;

    @Column(name = "execution_day", nullable = false)
    private int executionDay;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false)
    private RiskLevel riskLevel;

    @Column(nullable = false)
    private String status = ACTIVE;

    // Simulationszeit: die erste Rate kommt im Monat danach
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SavingsPlan() {
        // für JPA
    }

    public SavingsPlan(Long userId, Long accountId, String name, long targetCents, LocalDate targetDate,
                       long monthlyRateCents, int executionDay, RiskLevel riskLevel, Instant createdAt) {
        this.userId = userId;
        this.accountId = accountId;
        this.name = name;
        this.targetCents = targetCents;
        this.targetDate = targetDate;
        this.monthlyRateCents = monthlyRateCents;
        this.executionDay = executionDay;
        this.riskLevel = riskLevel;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public Long getAccountId() { return accountId; }
    public String getName() { return name; }
    public long getTargetCents() { return targetCents; }
    public LocalDate getTargetDate() { return targetDate; }
    public long getMonthlyRateCents() { return monthlyRateCents; }
    public int getExecutionDay() { return executionDay; }
    public RiskLevel getRiskLevel() { return riskLevel; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }

    public void close() {
        this.status = CLOSED;
    }
}
