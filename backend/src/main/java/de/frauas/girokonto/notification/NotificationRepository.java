package de.frauas.girokonto.notification;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable page);

    long countByUserIdAndReadFalse(Long userId);

    Optional<Notification> findByIdAndUserId(Long id, Long userId);

    boolean existsByUserIdAndTypeAndBookingId(Long userId, String type, Long bookingId);

    // NB1: gleiche Warnung heute schon verschickt?
    boolean existsByUserIdAndTypeAndTitleAndCreatedAtGreaterThanEqual(Long userId, String type, String title,
                                                                      Instant from);
}
