package de.frauas.girokonto.loan;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface LoanRepository extends JpaRepository<Loan, Long> {

    List<Loan> findByUserIdOrderById(Long userId);

    // bestehende Kreditraten für die Tragfähigkeitsprüfung
    @Query("SELECT COALESCE(SUM(l.monthlyRateCents), 0) FROM Loan l WHERE l.userId = :userId AND l.status = 'ACTIVE'")
    long sumActiveRates(@Param("userId") Long userId);

    // doppelt abgeschickt? → derselbe Kredit (Idempotenz-Schlüssel der Auszahlung)
    @Query(value = """
            SELECT l.* FROM loan l JOIN booking b ON b.id = l.payout_booking_id
             WHERE b.idempotency_key = :key""", nativeQuery = true)
    Optional<Loan> findByPayoutKey(@Param("key") String key);
}
