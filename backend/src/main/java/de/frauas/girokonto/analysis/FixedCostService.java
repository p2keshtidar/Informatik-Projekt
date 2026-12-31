package de.frauas.girokonto.analysis;

import de.frauas.girokonto.category.CategoryService;
import de.frauas.girokonto.common.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// FA1 Fixkosten: eigene monatliche Fixkosten anlegen, ändern, löschen.
// Kategorie = eine Standard- oder eigene Kategorie des Nutzers (wie beim Umkategorisieren).
@Service
public class FixedCostService {

    public static final int MAX_ENTRIES = 30;
    public static final long MAX_CENTS = 1_000_000;   // 10.000,00 € pro Eintrag

    public record FixedCostDto(Long id, String name, long amountCents, String category) {
    }

    public record FixedCostList(List<FixedCostDto> items, long totalCents) {
    }

    private static final RowMapper<FixedCostDto> ROW = (rs, i) -> new FixedCostDto(
            rs.getLong("id"), rs.getString("name"), rs.getLong("amount_cents"), rs.getString("category"));

    private final JdbcTemplate jdbc;
    private final CategoryService categories;

    public FixedCostService(JdbcTemplate jdbc, CategoryService categories) {
        this.jdbc = jdbc;
        this.categories = categories;
    }

    @Transactional(readOnly = true)
    public FixedCostList list(Long userId) {
        List<FixedCostDto> items = jdbc.query(
                "SELECT id, name, amount_cents, category FROM fixed_cost WHERE user_id = ? ORDER BY amount_cents DESC, id",
                ROW, userId);
        return new FixedCostList(items, items.stream().mapToLong(FixedCostDto::amountCents).sum());
    }

    // Summe für Analyse und Kreditprüfung
    @Transactional(readOnly = true)
    public long total(Long userId) {
        Long sum = jdbc.queryForObject("SELECT COALESCE(SUM(amount_cents), 0) FROM fixed_cost WHERE user_id = ?",
                Long.class, userId);
        return sum == null ? 0 : sum;
    }

    @Transactional
    public FixedCostDto create(Long userId, String rawName, long amountCents, String rawCategory) {
        String name = validName(rawName);
        validAmount(amountCents);
        String category = validCategory(userId, rawCategory);
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM fixed_cost WHERE user_id = ?", Integer.class, userId);
        if (count != null && count >= MAX_ENTRIES) {
            throw ApiException.conflict("Höchstens " + MAX_ENTRIES + " Fixkosten möglich");
        }
        Long id = jdbc.queryForObject(
                "INSERT INTO fixed_cost (user_id, name, amount_cents, category) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class, userId, name, amountCents, category);
        return new FixedCostDto(id, name, amountCents, category);
    }

    @Transactional
    public FixedCostDto update(Long userId, Long id, String rawName, long amountCents, String rawCategory) {
        requireOwn(userId, id);
        String name = validName(rawName);
        validAmount(amountCents);
        String category = validCategory(userId, rawCategory);
        jdbc.update("UPDATE fixed_cost SET name = ?, amount_cents = ?, category = ? WHERE id = ?",
                name, amountCents, category, id);
        return new FixedCostDto(id, name, amountCents, category);
    }

    @Transactional
    public void delete(Long userId, Long id) {
        requireOwn(userId, id);
        jdbc.update("DELETE FROM fixed_cost WHERE id = ?", id);
    }

    private void requireOwn(Long userId, Long id) {
        List<Long> owner = jdbc.queryForList("SELECT user_id FROM fixed_cost WHERE id = ?", Long.class, id);
        if (owner.isEmpty()) {
            throw ApiException.notFound("Fixkosten nicht gefunden");
        }
        if (!owner.get(0).equals(userId)) {
            throw ApiException.forbidden("Das sind nicht deine Fixkosten");
        }
    }

    private static String validName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty() || name.length() > 60) {
            throw ApiException.badRequest("Der Name muss 1 bis 60 Zeichen lang sein");
        }
        return name;
    }

    private static void validAmount(long cents) {
        if (cents < 1 || cents > MAX_CENTS) {
            throw ApiException.badRequest("Der Betrag muss zwischen 0,01 € und 10.000,00 € liegen");
        }
    }

    private String validCategory(Long userId, String raw) {
        String name = raw == null || raw.isBlank() ? "Wohnen" : raw.trim();
        return categories.list(userId).stream()
                .map(CategoryService.CategoryDto::name)
                .filter(c -> c.equalsIgnoreCase(name))
                .findFirst()
                .orElseThrow(() -> ApiException.badRequest("Unbekannte Kategorie"));
    }
}
