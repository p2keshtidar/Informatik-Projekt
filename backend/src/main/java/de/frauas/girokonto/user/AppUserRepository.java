package de.frauas.girokonto.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByPhone(String phone);

    Optional<AppUser> findByPhone(String phone);

    // Profil ändern: gehört die Telefonnummer schon jemand anderem?
    boolean existsByPhoneAndIdNot(String phone, Long id);
}
