package de.frauas.girokonto.savings;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SavingsPlanRepository extends JpaRepository<SavingsPlan, Long> {

    List<SavingsPlan> findByUserIdAndStatusOrderById(Long userId, String status);

    List<SavingsPlan> findByStatusOrderById(String status);
}
