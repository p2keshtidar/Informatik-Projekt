package de.frauas.girokonto.savings;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface FundPriceRepository extends JpaRepository<FundPrice, FundPrice.Key> {

    // aktueller Kurs = der neueste Monat
    Optional<FundPrice> findFirstByFundCodeOrderByPeriodDesc(String fundCode);

    @Query(value = "SELECT code FROM fund ORDER BY code DESC", nativeQuery = true)
    List<String> fundCodes();

    @Query(value = "SELECT name FROM fund WHERE code = ?1", nativeQuery = true)
    String fundName(String code);
}
