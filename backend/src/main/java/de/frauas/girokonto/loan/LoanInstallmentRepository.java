package de.frauas.girokonto.loan;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface LoanInstallmentRepository extends JpaRepository<LoanInstallment, LoanInstallment.Key> {

    List<LoanInstallment> findByLoanIdOrderByNumber(Long loanId);

    // alle offenen Raten aktiver Kredite, die vor dem Stichtag fällig sind – älteste zuerst
    @Query("""
            SELECT i FROM LoanInstallment i, Loan l
             WHERE l.id = i.loanId AND l.status = 'ACTIVE' AND i.bookingId IS NULL AND i.dueDate < :before
             ORDER BY i.loanId, i.number""")
    List<LoanInstallment> findDueBefore(@Param("before") LocalDate before);

    long countByLoanIdAndBookingIdIsNull(Long loanId);
}
