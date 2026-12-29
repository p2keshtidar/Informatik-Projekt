package de.frauas.girokonto.shared;

import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.notification.NotificationService;
import de.frauas.girokonto.shared.ApprovalDtos.ApprovalDto;
import de.frauas.girokonto.shared.ApprovalDtos.CreateApprovalRequest;
import de.frauas.girokonto.transfer.RecipientResolver;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;

// §3.3 Modell A ab 2 Mitinhabern: Änderungen nur per Anfrage, alle aktiven Mitinhaber müssen zustimmen.
// Der Antragsteller stimmt mit dem Absenden zu. 1× ablehnen → REJECTED, zurücknehmen → CANCELLED,
// nach 7 Tagen → EXPIRED. Je Konto höchstens eine offene Anfrage (uq_approval_open, V3).
@Service
public class ApprovalService {

    static final String ALONE = "Allein brauchst du keine Anfrage – direkt ändern";
    static final String ONLY_MODEL_A = "Anfragen gibt es nur bei Modell A";
    static final String OPEN_EXISTS = "Es gibt schon eine offene Anfrage für dieses Konto";
    static final String NOT_EMPTY = "Das Konto muss leer sein (0,00 €)";
    static final String NOT_PENDING = "Die Anfrage ist nicht mehr offen";
    static final String ALREADY_VOTED = "Du hast schon abgestimmt";

    private final JdbcTemplate jdbc;
    private final RecipientResolver resolver;
    private final BookingService bookingService;
    private final NotificationService notifications;
    private final Clock clock;

    public ApprovalService(JdbcTemplate jdbc, RecipientResolver resolver, BookingService bookingService,
                           NotificationService notifications, Clock clock) {
        this.jdbc = jdbc;
        this.resolver = resolver;
        this.bookingService = bookingService;
        this.notifications = notifications;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ lesen

    @Transactional
    public List<ApprovalDto> list(Long userId, Long accountId) {
        requireActiveMember(accountId, userId);
        expireDue();
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM approval_request WHERE account_id = ? ORDER BY created_at DESC, id DESC",
                Long.class, accountId);
        return ids.stream().map(id -> dto(id, userId)).toList();
    }

    // Abgelaufene Anfragen schließen – beim Lesen/Abstimmen und regelmäßig im ApprovalExpiryJob
    @Transactional
    public int expireDue() {
        return jdbc.update("""
                UPDATE approval_request SET status = 'EXPIRED', decided_at = expires_at
                 WHERE status = 'PENDING' AND expires_at <= ?""", now());
    }

    // ------------------------------------------------------------------ Anfrage stellen

    @Transactional
    public ApprovalDto create(Long userId, Long accountId, CreateApprovalRequest req) {
        String model = model(accountId);
        requireActiveMember(accountId, userId);
        if (!"A".equals(model)) {
            throw ApiException.badRequest(ONLY_MODEL_A);
        }
        int owners = activeCount(accountId);
        if (owners < 2) {
            throw ApiException.badRequest(ALONE);
        }
        expireDue();

        Long target = null;
        String newModel = null;
        switch (req.action()) {
            case CHANGE_MODEL -> {
                if (!"B".equals(req.newModel())) {
                    throw ApiException.badRequest("Modell A kann nur zu Modell B geändert werden (newModel: \"B\")");
                }
                newModel = "B";
            }
            case ADD_MEMBER -> {
                if (req.recipient() == null || req.recipient().isBlank()) {
                    throw ApiException.badRequest("Wen einladen? recipient fehlt");
                }
                target = resolver.resolve(req.recipient()).user().getId();
                if (memberStatus(accountId, target) != null) {
                    throw ApiException.conflict("Diese Person ist schon Mitglied oder eingeladen");
                }
            }
            case REMOVE_MEMBER -> {
                target = req.targetUserId();
                if (target == null || !"ACTIVE".equals(memberStatus(accountId, target))) {
                    throw ApiException.badRequest("Wen entfernen? targetUserId ist kein aktiver Mitinhaber");
                }
                if (target.equals(userId)) {
                    throw ApiException.badRequest("Zum Austreten LEAVE benutzen");
                }
            }
            case LEAVE -> {
                target = userId;
                if (owners == 2) {
                    requireEmpty(accountId);   // danach bliebe 1 → Auflösung
                }
            }
            case CLOSE -> requireEmpty(accountId);
        }

        Long id;
        Timestamp created = now();
        try {
            id = jdbc.queryForObject("""
                            INSERT INTO approval_request (account_id, requested_by, action, target_user_id, new_model,
                                                          created_at, expires_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?::timestamptz + INTERVAL '7 days') RETURNING id""",
                    Long.class, accountId, userId, req.action().name(), target, newModel, created, created);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict(OPEN_EXISTS);
        }
        jdbc.update("INSERT INTO approval_vote (request_id, user_id, decision, voted_at) VALUES (?, ?, 'APPROVE', ?)",
                id, userId, now());

        String text = name(userId) + " möchte: " + label(req.action()) + " – bitte zustimmen oder ablehnen (7 Tage).";
        for (Long other : activeMembers(accountId)) {
            if (!other.equals(userId)) {
                notifications.notify(other, "APPROVAL_REQUEST", "Zustimmung nötig: " + accountName(accountId), text,
                        null, id);
            }
        }
        return dto(id, userId);
    }

    // ------------------------------------------------------------------ abstimmen

    @Transactional
    public ApprovalDto approve(Long userId, Long accountId, Long requestId) {
        Pending p = requirePending(userId, accountId, requestId);
        vote(p, userId, "APPROVE");
        int approvals = approvals(requestId, accountId);
        if (approvals >= activeCount(accountId)) {
            execute(p);
            decide(requestId, "APPROVED");
            notifyAll(accountId, "APPROVAL_DONE", "Anfrage angenommen: " + accountName(accountId),
                    "Alle haben zugestimmt: " + label(p.action()) + ".", requestId);
        }
        return dto(requestId, userId);
    }

    @Transactional
    public ApprovalDto reject(Long userId, Long accountId, Long requestId) {
        Pending p = requirePending(userId, accountId, requestId);
        vote(p, userId, "REJECT");
        decide(requestId, "REJECTED");
        notifyAll(accountId, "APPROVAL_DONE", "Anfrage abgelehnt: " + accountName(accountId),
                name(userId) + " hat abgelehnt: " + label(p.action()) + ".", requestId);
        return dto(requestId, userId);
    }

    // nur der Antragsteller
    @Transactional
    public ApprovalDto cancel(Long userId, Long accountId, Long requestId) {
        Pending p = requirePending(userId, accountId, requestId);
        if (!p.requestedBy().equals(userId)) {
            throw ApiException.forbidden("Nur wer die Anfrage gestellt hat, kann sie zurücknehmen");
        }
        decide(requestId, "CANCELLED");
        return dto(requestId, userId);
    }

    // ------------------------------------------------------------------ ausführen

    private void execute(Pending p) {
        Long accountId = p.accountId();
        switch (p.action()) {
            case CHANGE_MODEL -> {
                jdbc.update("UPDATE account SET share_model = 'B' WHERE id = ?", accountId);
                jdbc.update("UPDATE account_member SET role = 'ADMIN', daily_limit_cents = NULL WHERE account_id = ?",
                        accountId);
            }
            case ADD_MEMBER -> {
                jdbc.update("""
                        INSERT INTO account_member (account_id, user_id, role, status) VALUES (?, ?, 'CO_OWNER', 'INVITED')
                        ON CONFLICT DO NOTHING""", accountId, p.targetUserId());
                notifications.notify(p.targetUserId(), "SHARED_INVITATION", "Einladung zum Gemeinschaftskonto",
                        "Du wurdest zum Gemeinschaftskonto „" + accountName(accountId) + "“ eingeladen.");
            }
            case REMOVE_MEMBER -> jdbc.update("DELETE FROM account_member WHERE account_id = ? AND user_id = ?",
                    accountId, p.targetUserId());
            case LEAVE -> {
                if (activeCount(accountId) <= 2) {
                    close(accountId);
                } else {
                    jdbc.update("DELETE FROM account_member WHERE account_id = ? AND user_id = ?",
                            accountId, p.targetUserId());
                }
            }
            case CLOSE -> close(accountId);
        }
    }

    private void close(Long accountId) {
        requireEmpty(accountId);
        jdbc.update("DELETE FROM account_member WHERE account_id = ? AND status = 'INVITED'", accountId);
        jdbc.update("UPDATE account SET status = 'CLOSED' WHERE id = ?", accountId);
    }

    // ------------------------------------------------------------------ Hilfen

    private record Pending(Long id, Long accountId, Long requestedBy, ApprovalAction action, Long targetUserId) {
    }

    private Pending requirePending(Long userId, Long accountId, Long requestId) {
        requireActiveMember(accountId, userId);
        expireDue();
        List<Pending> rows = jdbc.query("""
                        SELECT id, account_id, requested_by, action, target_user_id, status FROM approval_request
                         WHERE id = ? AND account_id = ? FOR UPDATE""",
                (rs, i) -> "PENDING".equals(rs.getString("status"))
                        ? new Pending(rs.getLong("id"), rs.getLong("account_id"), rs.getLong("requested_by"),
                        ApprovalAction.valueOf(rs.getString("action")), (Long) rs.getObject("target_user_id", Long.class))
                        : null,
                requestId, accountId);
        if (rows.isEmpty()) {
            throw ApiException.notFound("Anfrage nicht gefunden");
        }
        if (rows.get(0) == null) {
            throw ApiException.conflict(NOT_PENDING);
        }
        return rows.get(0);
    }

    private void vote(Pending p, Long userId, String decision) {
        try {
            jdbc.update("INSERT INTO approval_vote (request_id, user_id, decision, voted_at) VALUES (?, ?, ?, ?)",
                    p.id(), userId, decision, now());
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict(ALREADY_VOTED);
        }
    }

    private void decide(Long requestId, String status) {
        jdbc.update("UPDATE approval_request SET status = ?, decided_at = ? WHERE id = ?", status, now(), requestId);
    }

    private int approvals(Long requestId, Long accountId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM approval_vote v
                  JOIN account_member m ON m.user_id = v.user_id AND m.account_id = ? AND m.status = 'ACTIVE'
                 WHERE v.request_id = ? AND v.decision = 'APPROVE'""", Integer.class, accountId, requestId);
    }

    private void requireEmpty(Long accountId) {
        bookingService.lockAccounts(List.of(accountId));
        Long balance = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount_cents), 0) FROM booking_line WHERE account_id = ?", Long.class, accountId);
        if (balance != null && balance != 0) {
            throw ApiException.badRequest(NOT_EMPTY);
        }
    }

    private String model(Long accountId) {
        List<String> rows = jdbc.queryForList(
                "SELECT share_model FROM account WHERE id = ? AND type = 'SUB' AND status = 'ACTIVE'", String.class,
                accountId);
        if (rows.isEmpty()) {
            throw ApiException.notFound("Gemeinschaftskonto nicht gefunden");
        }
        return rows.get(0);
    }

    private void requireActiveMember(Long accountId, Long userId) {
        model(accountId);
        if (!"ACTIVE".equals(memberStatus(accountId, userId))) {
            throw ApiException.forbidden("Du bist kein Mitglied dieses Kontos");
        }
    }

    private String memberStatus(Long accountId, Long userId) {
        List<String> rows = jdbc.queryForList(
                "SELECT status FROM account_member WHERE account_id = ? AND user_id = ?", String.class, accountId, userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private List<Long> activeMembers(Long accountId) {
        return jdbc.queryForList("SELECT user_id FROM account_member WHERE account_id = ? AND status = 'ACTIVE'",
                Long.class, accountId);
    }

    private int activeCount(Long accountId) {
        return activeMembers(accountId).size();
    }

    private void notifyAll(Long accountId, String type, String title, String body, Long requestId) {
        for (Long member : activeMembers(accountId)) {
            notifications.notify(member, type, title, body, null, requestId);
        }
    }

    private String name(Long userId) {
        return jdbc.queryForObject("SELECT first_name || ' ' || last_name FROM app_user WHERE id = ?", String.class, userId);
    }

    private String accountName(Long accountId) {
        return jdbc.queryForObject("SELECT name FROM account WHERE id = ?", String.class, accountId);
    }

    private static String label(ApprovalAction action) {
        return switch (action) {
            case CHANGE_MODEL -> "zu Modell B wechseln";
            case ADD_MEMBER -> "Mitinhaber hinzufügen";
            case REMOVE_MEMBER -> "Mitinhaber entfernen";
            case LEAVE -> "austreten";
            case CLOSE -> "Konto auflösen";
        };
    }

    private ApprovalDto dto(Long id, Long userId) {
        return jdbc.queryForObject("""
                        SELECT r.id, r.account_id, r.action, r.status, r.requested_by,
                               ru.first_name || ' ' || ru.last_name AS requested_by_name,
                               r.target_user_id, tu.first_name || ' ' || tu.last_name AS target_name,
                               r.new_model, r.created_at, r.expires_at,
                               (SELECT COUNT(*) FROM approval_vote v
                                  JOIN account_member m ON m.user_id = v.user_id AND m.account_id = r.account_id
                                                       AND m.status = 'ACTIVE'
                                 WHERE v.request_id = r.id AND v.decision = 'APPROVE') AS approvals,
                               (SELECT COUNT(*) FROM account_member m
                                 WHERE m.account_id = r.account_id AND m.status = 'ACTIVE') AS needed,
                               (SELECT decision FROM approval_vote v WHERE v.request_id = r.id AND v.user_id = ?) AS my_vote
                          FROM approval_request r
                          JOIN app_user ru ON ru.id = r.requested_by
                          LEFT JOIN app_user tu ON tu.id = r.target_user_id
                         WHERE r.id = ?""",
                (rs, i) -> {
                    boolean pending = "PENDING".equals(rs.getString("status"));
                    String myVote = rs.getString("my_vote");
                    return new ApprovalDto(rs.getLong("id"), rs.getLong("account_id"),
                            ApprovalAction.valueOf(rs.getString("action")), rs.getString("status"),
                            rs.getLong("requested_by"), rs.getString("requested_by_name"),
                            (Long) rs.getObject("target_user_id", Long.class), rs.getString("target_name"),
                            rs.getString("new_model"), rs.getTimestamp("created_at").toInstant(),
                            rs.getTimestamp("expires_at").toInstant(), rs.getInt("approvals"), rs.getInt("needed"),
                            myVote, pending && myVote == null, pending && rs.getLong("requested_by") == userId);
                }, userId, id);
    }

    private Timestamp now() {
        return Timestamp.from(clock.instant());
    }
}
