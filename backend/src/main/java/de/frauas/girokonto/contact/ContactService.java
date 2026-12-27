package de.frauas.girokonto.contact;

import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.common.Iban;
import de.frauas.girokonto.transfer.RecipientResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// §2 Adressbuch: gespeicherte Empfänger (Tabelle contact, V1). Hinzufügen per IBAN, E-Mail oder Telefon –
// gefunden wird der Empfänger wie bei der Überweisung über den RecipientResolver.
@Service
public class ContactService {

    // iban = zum Überweisen (recipient), maskedIban = zum Anzeigen
    public record ContactDto(Long id, String name, String nickname, String iban, String maskedIban) {
    }

    static final String DUPLICATE = "Dieser Empfänger ist schon im Adressbuch";
    static final String SELF = "Du kannst dich nicht selbst speichern";

    private final JdbcTemplate jdbc;
    private final RecipientResolver resolver;

    public ContactService(JdbcTemplate jdbc, RecipientResolver resolver) {
        this.jdbc = jdbc;
        this.resolver = resolver;
    }

    // alphabetisch nach Spitzname, sonst Name; gelöschte Nutzer erscheinen nicht
    @Transactional(readOnly = true)
    public List<ContactDto> list(Long userId) {
        return jdbc.query("""
                        SELECT c.id, u.first_name || ' ' || u.last_name AS name, c.nickname, a.iban
                          FROM contact c
                          JOIN app_user u ON u.id = c.contact_user_id
                          JOIN account a ON a.owner_id = u.id AND a.type = 'MAIN'
                         WHERE c.owner_id = ? AND u.deleted_at IS NULL
                         ORDER BY lower(COALESCE(c.nickname, u.first_name || ' ' || u.last_name))""",
                (rs, i) -> new ContactDto(rs.getLong("id"), rs.getString("name"), rs.getString("nickname"),
                        rs.getString("iban"), Iban.mask(rs.getString("iban"))), userId);
    }

    @Transactional
    public ContactDto add(Long userId, String recipient, String nickname) {
        RecipientResolver.Recipient r = resolver.resolve(recipient);   // unbekannt → 404
        Long other = r.user().getId();
        if (other.equals(userId)) {
            throw ApiException.badRequest(SELF);
        }
        String nick = nickname == null || nickname.isBlank() ? null : nickname.trim();
        Long id = jdbc.query("""
                        INSERT INTO contact (owner_id, contact_user_id, nickname) VALUES (?, ?, ?)
                        ON CONFLICT (owner_id, contact_user_id) DO NOTHING RETURNING id""",
                rs -> rs.next() ? rs.getLong(1) : null, userId, other, nick);
        if (id == null) {
            throw ApiException.conflict(DUPLICATE);
        }
        String iban = r.account().getIban();
        return new ContactDto(id, r.name(), nick, iban, Iban.mask(iban));
    }

    // Beim Überweisen mit "Empfänger speichern": schon drin ist kein Fehler
    @Transactional
    public void addQuietly(Long userId, Long contactUserId) {
        jdbc.update("""
                INSERT INTO contact (owner_id, contact_user_id) VALUES (?, ?)
                ON CONFLICT (owner_id, contact_user_id) DO NOTHING""", userId, contactUserId);
    }

    @Transactional
    public void delete(Long userId, Long contactId) {
        if (jdbc.update("DELETE FROM contact WHERE id = ? AND owner_id = ?", contactId, userId) == 0) {
            throw ApiException.notFound("Kontakt nicht gefunden");
        }
    }
}
