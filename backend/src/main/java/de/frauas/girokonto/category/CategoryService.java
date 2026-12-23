package de.frauas.girokonto.category;

import de.frauas.girokonto.common.ApiException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// §3.1 Kategorisierung: Standardkategorien (owner_id NULL) + eigene Kategorien je Nutzer (Tabelle category, V3).
// In booking_line.category steht der Name – so bleiben Umsatzliste und Buchungen unverändert.
@Service
public class CategoryService {

    public record CategoryDto(Long id, String name, boolean own) {
    }

    static final String DUPLICATE = "Diese Kategorie gibt es schon";
    static final String NOT_YOURS = "Diese Buchung betrifft keines deiner Konten";
    static final String UNKNOWN = "Unbekannte Kategorie";

    private final JdbcTemplate jdbc;

    public CategoryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // erst die Standardkategorien, dann die eigenen, jeweils alphabetisch
    @Transactional(readOnly = true)
    public List<CategoryDto> list(Long userId) {
        return jdbc.query("""
                        SELECT id, name, owner_id IS NOT NULL AS own FROM category
                         WHERE owner_id IS NULL OR owner_id = ?
                         ORDER BY own, lower(name)""",
                (rs, i) -> new CategoryDto(rs.getLong("id"), rs.getString("name"), rs.getBoolean("own")), userId);
    }

    @Transactional
    public CategoryDto create(Long userId, String rawName) {
        String name = rawName.trim();
        if (name.isEmpty() || name.length() > 30) {   // booking_line.category ist VARCHAR(30)
            throw ApiException.badRequest("Der Name muss 1 bis 30 Zeichen lang sein");
        }
        if (exists(userId, name)) {
            throw ApiException.conflict(DUPLICATE);
        }
        try {
            Long id = jdbc.queryForObject("INSERT INTO category (owner_id, name) VALUES (?, ?) RETURNING id",
                    Long.class, userId, name);
            return new CategoryDto(id, name, true);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict(DUPLICATE);   // gleichzeitig doppelt angelegt
        }
    }

    // Umsatz umkategorisieren: nur die eigene(n) Zeile(n) dieser Buchung, die andere Seite bleibt
    @Transactional
    public void setCategory(Long userId, Long bookingId, String rawName) {
        String name = rawName.trim();
        Integer bookings = jdbc.queryForObject("SELECT COUNT(*) FROM booking WHERE id = ?", Integer.class, bookingId);
        if (bookings == null || bookings == 0) {
            throw ApiException.notFound("Buchung nicht gefunden");
        }
        String existing = jdbc.query("""
                        SELECT name FROM category WHERE (owner_id IS NULL OR owner_id = ?) AND lower(name) = lower(?)
                         ORDER BY owner_id NULLS FIRST LIMIT 1""",
                rs -> rs.next() ? rs.getString(1) : null, userId, name);
        if (existing == null) {
            throw ApiException.badRequest(UNKNOWN);
        }
        int updated = jdbc.update("""
                UPDATE booking_line SET category = ?
                 WHERE booking_id = ? AND account_id IN (SELECT id FROM account WHERE owner_id = ?)""",
                existing, bookingId, userId);
        if (updated == 0) {
            throw ApiException.forbidden(NOT_YOURS);
        }
    }

    private boolean exists(Long userId, String name) {
        Integer n = jdbc.queryForObject("""
                SELECT COUNT(*) FROM category WHERE (owner_id IS NULL OR owner_id = ?) AND lower(name) = lower(?)""",
                Integer.class, userId, name);
        return n != null && n > 0;
    }
}
