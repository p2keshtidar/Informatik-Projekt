package de.frauas.girokonto.account;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Long> {

    List<Account> findByOwnerIdOrderById(Long ownerId);

    boolean existsByOwnerIdAndType(Long ownerId, AccountType type);

    // z. B. das System-Konto für das Startguthaben (BookingService.OPENING_ACCOUNT_NAME)
    Optional<Account> findFirstByTypeAndName(AccountType type, String name);

    // Sperrt die Konten bis zum Ende der Transaktion, nach ID aufsteigend (keine Deadlocks).
    // Gibt die gefundenen IDs zurück; fehlt eine, gibt es das Konto nicht.
    @Query(value = "SELECT id FROM account WHERE id IN (:ids) ORDER BY id FOR UPDATE", nativeQuery = true)
    List<Long> lockByIdsOrderById(@Param("ids") Collection<Long> ids);

    @Query(value = "SELECT nextval('account_number_seq')", nativeQuery = true)
    long nextAccountNumber();

    // Kontostand = Summe aller Buchungszeilen, wird nicht gespeichert
    @Query(value = "SELECT COALESCE(SUM(amount_cents), 0) FROM booking_line WHERE account_id = :accountId",
            nativeQuery = true)
    long balanceOf(@Param("accountId") Long accountId);

    // Überweisung: das Girokonto eines Nutzers
    Optional<Account> findByOwnerIdAndType(Long ownerId, AccountType type);

    Optional<Account> findByIban(String iban);

    // Überweisung: Girokonto eines aktiven (bestätigten, nicht gelöschten) Nutzers finden
    @Query(value = """
            SELECT a.* FROM account a JOIN app_user u ON u.id = a.owner_id
             WHERE a.type = 'MAIN' AND u.deleted_at IS NULL AND u.email_verified_at IS NOT NULL
               AND a.iban = :iban""", nativeQuery = true)
    Optional<Account> findActiveMainByIban(@Param("iban") String iban);

    @Query(value = """
            SELECT a.* FROM account a JOIN app_user u ON u.id = a.owner_id
             WHERE a.type = 'MAIN' AND u.deleted_at IS NULL AND u.email_verified_at IS NOT NULL
               AND lower(u.email) = :email""", nativeQuery = true)
    Optional<Account> findActiveMainByEmail(@Param("email") String email);

    @Query(value = """
            SELECT a.* FROM account a JOIN app_user u ON u.id = a.owner_id
             WHERE a.type = 'MAIN' AND u.deleted_at IS NULL AND u.email_verified_at IS NOT NULL
               AND u.phone = :phone""", nativeQuery = true)
    Optional<Account> findActiveMainByPhone(@Param("phone") String phone);

    // Dashboard: eigene Konten (ohne Gemeinschaftskonten) + Gemeinschaftskonten, in denen man aktives Mitglied ist
    @Query(value = """
            SELECT a.* FROM account a
             WHERE a.status = 'ACTIVE'
               AND ((a.owner_id = :userId AND a.type <> 'SUB')
                    OR (a.type = 'SUB' AND EXISTS (SELECT 1 FROM account_member m
                                                    WHERE m.account_id = a.id AND m.user_id = :userId AND m.status = 'ACTIVE')))
             ORDER BY a.id""", nativeQuery = true)
    List<Account> findVisibleForUser(@Param("userId") Long userId);

    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM account_member
                            WHERE account_id = :accountId AND user_id = :userId AND status = 'ACTIVE')""",
            nativeQuery = true)
    boolean isActiveMember(@Param("accountId") Long accountId, @Param("userId") Long userId);
}
