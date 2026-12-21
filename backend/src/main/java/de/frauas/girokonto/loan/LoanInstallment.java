package de.frauas.girokonto.loan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;

// Eine Zeile im Tilgungsplan. bookingId == null → Rate noch offen.
@Entity
@Table(name = "loan_installment")
@IdClass(LoanInstallment.Key.class)
public class LoanInstallment {

    public record Key(Long loanId, Integer number) implements Serializable {
        public Key() {
            this(null, null);
        }
    }

    @Id
    @Column(name = "loan_id")
    private Long loanId;

    @Id
    @Column(name = "number")
    private Integer number;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "principal_cents", nullable = false)
    private long principalCents;

    @Column(name = "interest_cents", nullable = false)
    private long interestCents;

    @Column(name = "booking_id")
    private Long bookingId;

    @Column(name = "paid_at")
    private Instant paidAt;

    protected LoanInstallment() {
    }

    public LoanInstallment(Long loanId, int number, LocalDate dueDate, long principalCents, long interestCents) {
        this.loanId = loanId;
        this.number = number;
        this.dueDate = dueDate;
        this.principalCents = principalCents;
        this.interestCents = interestCents;
    }

    public void paid(Long bookingId, Instant at) {
        this.bookingId = bookingId;
        this.paidAt = at;
    }

    public boolean isPaid() {
        return bookingId != null;
    }

    public Long getLoanId() { return loanId; }
    public Integer getNumber() { return number; }
    public LocalDate getDueDate() { return dueDate; }
    public long getPrincipalCents() { return principalCents; }
    public long getInterestCents() { return interestCents; }
    public long getTotalCents() { return principalCents + interestCents; }
}
