package de.frauas.girokonto.savings;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DepotPositionRepository extends JpaRepository<DepotPosition, DepotPosition.Key> {

    List<DepotPosition> findByPlanIdOrderByFundCode(Long planId);
}
