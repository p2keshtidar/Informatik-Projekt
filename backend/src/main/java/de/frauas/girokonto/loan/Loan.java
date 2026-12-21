package de.frauas.girokonto.loan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

// §3.4 Ein Kredit (Tabelle loan, V1 + V3). Die Selbstauskunft beim Abschluss wird festgehalten.
@Entity
@Table(name = "loan")
public class Loan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Column(name = "bank_code", nullable = false)
    private String bankCode = "PHD";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LoanPurpose purpose;

    @Column(name = "principal_cents", nullable = false)
    private long principalCents;

    @Column(name = "equity_cents", nullable = false)
    private long equityCents = 0;

    @Column(name = "interest_rate", nullable = false, precision = 6, scale = 4)
    private BigDecimal interestRate;

    @Column(name = "term_months", nullable = false)
    private int termMonths;

    @Column(name = "monthly_rate_cents", nullable = false)
    private long monthlyRateCents;

    @Column(name = "due_day", nullable = false)
    private int dueDay;

    @Column(nullable = false)
    private String status = "ACTIVE";

    @Column(name = "payout_booking_id")
    private Long payoutBookingId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "income_cents", nullable = false)
    private long incomeCents;

    @Column(name = "fixed_expenses_cents", nullable = false)
    private long fixedExpensesCents;

    @Column(name = "savings_rates_cents", nullable = false)
    private long savingsRatesCents;

    @Column(name = "loan_rates_cents", nullable = false)
    private long loanRatesCents;

    @Column(name = "other_obligations_cents", nullable = false)
    private long otherObligationsCents;

    protected Loan() {
    }

    public Loan(Long userId, Long accountId, LoanPurpose purpose, long principalCents, BigDecimal interestRate,
                int termMonths, long monthlyRateCents, int dueDay, Instant createdAt,
                AffordabilityService.Affordability a) {
        this.userId = userId;
        this.accountId = accountId;
        this.purpose = purpose;
        this.principalCents = principalCents;
        this.interestRate = interestRate;
        this.termMonths = termMonths;
        this.monthlyRateCents = monthlyRateCents;
        this.dueDay = dueDay;
        this.createdAt = createdAt;
        this.incomeCents = a.incomeCents();
        this.fixedExpensesCents = a.fixedExpensesCents();
        this.savingsRatesCents = a.savingsRatesCents();
        this.loanRatesCents = a.loanRatesCents();
        this.otherObligationsCents = a.otherObligationsCents();
    }

    public void paidOff() {
        this.status = "PAID_OFF";
    }

    public void setPayoutBookingId(Long id) {
        this.payoutBookingId = id;
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public Long getAccountId() { return accountId; }
    public LoanPurpose getPurpose() { return purpose; }
    public long getPrincipalCents() { return principalCents; }
    public BigDecimal getInterestRate() { return interestRate; }
    public int getTermMonths() { return termMonths; }
    public long getMonthlyRateCents() { return monthlyRateCents; }
    public int getDueDay() { return dueDay; }
    public String getStatus() { return status; }
    public Long getPayoutBookingId() { return payoutBookingId; }
}
