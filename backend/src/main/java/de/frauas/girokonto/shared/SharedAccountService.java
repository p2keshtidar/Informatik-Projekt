package de.frauas.girokonto.shared;

import de.frauas.girokonto.account.Account;
import de.frauas.girokonto.account.AccountRepository;
import de.frauas.girokonto.account.AccountType;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.common.Iban;
import de.frauas.girokonto.notification.NotificationService;
import de.frauas.girokonto.shared.SharedAccountDtos.CreateRequest;
import de.frauas.girokonto.shared.SharedAccountDtos.DepositRequest;
import de.frauas.girokonto.shared.SharedAccountDtos.InviteRequest;
import de.frauas.girokonto.shared.SharedAccountDtos.MemberDto;
import de.frauas.girokonto.shared.SharedAccountDtos.SharedAccountDto;
import de.frauas.girokonto.transfer.RecipientResolver;
import de.frauas.girokonto.transfer.TransferRequest;
import de.frauas.girokonto.transfer.TransferResultDto;
import de.frauas.girokonto.transfer.TransferService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

// §3.3 Gemeinschaftskonten (GK1): anlegen, einladen, annehmen, einzahlen, überweisen, Limit, auflösen.
// Zustimmungen bei Modell A mit mehreren Mitinhabern: ApprovalService (GK2).
@Service
public class SharedAccountService {

    static final String NEEDS_APPROVAL = "Bei mehreren Mitinhabern müssen alle zustimmen (Anfrage)";
    static final String ADMIN_ONLY = "Das darf nur ein Admin";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    private final AccountRepository accounts;
    private final JdbcTemplate jdbc;
    private final RecipientResolver resolver;
    private final BookingService bookingService;
    private final TransferService transferService;
    private final NotificationService notifications;
    private final Clock clock;

    public SharedAccountService(AccountRepository accounts, JdbcTemplate jdbc, RecipientResolver resolver,
                                BookingService bookingService, TransferService transferService,
                                NotificationService notifications, Clock clock) {
        this.accounts = accounts;
        this.jdbc = jdbc;
        this.resolver = resolver;
        this.bookingService = bookingService;
        this.transferService = transferService;
        this.notifications = notifications;
        this.clock = clock;
    }

    // Eine Zeile aus account_member
    record Member(Long userId, MemberRole role, String status, Long dailyLimitCents) {
        boolean active() {
            return "ACTIVE".equals(status);
        }
    }

    // ------------------------------------------------------------------ anlegen + lesen

    @Transactional
    public SharedAccountDto create(Long userId, CreateRequest req) {
        String iban = Iban.forAccountNumber(accounts.nextAccountNumber());
        Account account = accounts.save(Account.shared(userId, req.name().trim(), iban, req.model()));
        MemberRole role = "A".equals(req.model()) ? MemberRole.CO_OWNER : MemberRole.ADMIN;
        jdbc.update("""
                INSERT INTO account_member (account_id, user_id, role, status, joined_at)
                VALUES (?, ?, ?, 'ACTIVE', ?)""", account.getId(), userId, role.name(), now());
        return dto(account, userId);
    }

    // Alle Gemeinschaftskonten, in denen man Mitglied oder eingeladen ist
    @Transactional(readOnly = true)
    public List<SharedAccountDto> list(Long userId) {
        List<Long> ids = jdbc.queryForList("""
                SELECT m.account_id FROM account_member m JOIN account a ON a.id = m.account_id
                 WHERE m.user_id = ? AND a.status = 'ACTIVE' ORDER BY m.account_id""", Long.class, userId);
        return ids.stream().map(id -> dto(accounts.findById(id).orElseThrow(), userId)).toList();
    }

    @Transactional(readOnly = true)
    public SharedAccountDto get(Long userId, Long accountId) {
        Account account = requireShared(accountId);
        requireActiveMember(accountId, userId);
        return dto(account, userId);
    }

    // ------------------------------------------------------------------ Mitglieder

    @Transactional
    public SharedAccountDto invite(Long userId, Long accountId, InviteRequest req) {
        Account account = requireShared(accountId);
        Member me = requireActiveMember(accountId, userId);

        MemberRole role;
        if ("A".equals(account.getShareModel())) {
            requireNoApprovalNeeded(accountId);
            role = MemberRole.CO_OWNER;
        } else {
            requireAdmin(me);
            role = req.role() == null ? MemberRole.RESTRICTED : req.role();
            if (role == MemberRole.CO_OWNER) {
                throw ApiException.badRequest("Bei Modell B gibt es nur ADMIN oder RESTRICTED");
            }
            if (role == MemberRole.RESTRICTED && req.dailyLimitCents() == null) {
                throw ApiException.badRequest("Für eingeschränkte Mitglieder ein Tageslimit angeben");
            }
        }
        Long limit = role == MemberRole.RESTRICTED ? req.dailyLimitCents() : null;

        RecipientResolver.Recipient invited = resolver.resolve(req.recipient());
        Long invitedId = invited.user().getId();
        if (invitedId.equals(userId)) {
            throw ApiException.badRequest("Du bist schon Mitglied");
        }
        if (member(accountId, invitedId) != null) {
            throw ApiException.conflict(invited.name() + " ist schon Mitglied oder eingeladen");
        }
        jdbc.update("""
                INSERT INTO account_member (account_id, user_id, role, status, daily_limit_cents)
                VALUES (?, ?, ?, 'INVITED', ?)""", accountId, invitedId, role.name(), limit);
        notifications.notify(invitedId, "SHARED_INVITATION", "Einladung zum Gemeinschaftskonto",
                "Du wurdest zum Gemeinschaftskonto „" + account.getName() + "“ eingeladen.");
        return dto(account, userId);
    }

    // Einladung annehmen (accept = true) oder ablehnen
    @Transactional
    public SharedAccountDto answer(Long userId, Long accountId, boolean accept) {
        Account account = requireShared(accountId);
        Member me = member(accountId, userId);
        if (me == null || me.active()) {
            throw ApiException.notFound("Keine offene Einladung");
        }
        if (accept) {
            jdbc.update("UPDATE account_member SET status = 'ACTIVE', joined_at = ? WHERE account_id = ? AND user_id = ?",
                    now(), accountId, userId);
            return dto(account, userId);
        }
        jdbc.update("DELETE FROM account_member WHERE account_id = ? AND user_id = ?", accountId, userId);
        return null;
    }

    // Modell B: Admin ändert das Tageslimit eines eingeschränkten Mitglieds
    @Transactional
    public SharedAccountDto setLimit(Long userId, Long accountId, Long memberId, long dailyLimitCents) {
        Account account = requireShared(accountId);
        requireAdmin(requireActiveMember(accountId, userId));
        Member target = member(accountId, memberId);
        if (target == null) {
            throw ApiException.notFound("Mitglied nicht gefunden");
        }
        if (target.role() != MemberRole.RESTRICTED) {
            throw ApiException.badRequest("Ein Tageslimit gibt es nur für eingeschränkte Mitglieder");
        }
        jdbc.update("UPDATE account_member SET daily_limit_cents = ? WHERE account_id = ? AND user_id = ?",
                dailyLimitCents, accountId, memberId);
        return dto(account, userId);
    }

    // Modell B: Admin entfernt ein Mitglied (auch Eingeladene) · jedes Mitglied kann selbst austreten.
    // Der letzte Admin kann nicht gehen, solange andere da sind. Modell A: nur per Anfrage (ApprovalService).
    @Transactional
    public SharedAccountDto removeMember(Long userId, Long accountId, Long memberId) {
        Account account = requireShared(accountId);
        Member me = requireActiveMember(accountId, userId);
        if ("A".equals(account.getShareModel())) {
            throw ApiException.conflict("Bei Modell A per Anfrage: austreten (LEAVE) oder entfernen (REMOVE_MEMBER)");
        }
        boolean self = memberId.equals(userId);
        if (!self) {
            requireAdmin(me);
        }
        Member target = member(accountId, memberId);
        if (target == null) {
            throw ApiException.notFound("Mitglied nicht gefunden");
        }
        if (target.active() && target.role() == MemberRole.ADMIN) {
            Integer admins = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM account_member
                     WHERE account_id = ? AND status = 'ACTIVE' AND role = 'ADMIN'""", Integer.class, accountId);
            Integer active = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM account_member WHERE account_id = ? AND status = 'ACTIVE'", Integer.class,
                    accountId);
            if (admins != null && admins <= 1) {
                throw ApiException.badRequest(active != null && active <= 1
                        ? "Als Letzte(r) bitte das Konto auflösen"
                        : "Der letzte Admin kann nicht gehen – erst ein anderes Mitglied zum Admin machen");
            }
        }
        jdbc.update("DELETE FROM account_member WHERE account_id = ? AND user_id = ?", accountId, memberId);
        if (!self) {
            notifications.notify(memberId, "SHARED_REMOVED", "Aus Gemeinschaftskonto entfernt",
                    "Du bist nicht mehr Mitglied von „" + account.getName() + "“.");
        }
        return self ? null : dto(account, userId);
    }

    // Für den Shop (Händlerzahlung vom Gemeinschaftskonto): Mitglied? RESTRICTED nur bis zum Tageslimit.
    // Aufrufer hat das Konto schon gesperrt (lockAccounts) und prüft die Deckung selbst.
    @Transactional(readOnly = true)
    public void requireCanSpend(Long userId, Long accountId, long amountCents) {
        requireShared(accountId);
        Member me = requireActiveMember(accountId, userId);
        if (me.role() == MemberRole.RESTRICTED) {
            long spent = spentToday(accountId, userId);
            if (spent + amountCents > me.dailyLimitCents()) {
                warnLimit(userId, accountId, amountCents, me.dailyLimitCents(), spent);   // NB1
                throw ApiException.badRequest("Dein Tageslimit von " + euro(me.dailyLimitCents())
                        + " € ist überschritten (heute schon " + euro(spent) + " €)");
            }
        }
    }

    // §5 Sicherheitswarnung (NB1): eingeschränktes Mitglied über seinem Tageslimit.
    // Eigene Transaktion, weil danach die 400 kommt und alles andere zurückgerollt wird.
    private void warnLimit(Long userId, Long accountId, long amountCents, long limitCents, long spentCents) {
        notifications.warnOncePerDay(userId, "LIMIT_EXCEEDED", "Tageslimit im Gemeinschaftskonto erreicht",
                "Eine Zahlung über " + euro(amountCents) + " € von „" + accounts.findById(accountId)
                        .map(Account::getName).orElse("Gemeinschaftskonto") + "“ wurde abgelehnt. Dein Tageslimit "
                        + euro(limitCents) + " €, heute schon " + euro(spentCents) + " €.");
    }

    // ------------------------------------------------------------------ Geld

    // Vom eigenen Girokonto auf das Gemeinschaftskonto
    @Transactional
    public long deposit(Long userId, Long accountId, DepositRequest req) {
        requireShared(accountId);
        requireActiveMember(accountId, userId);
        if (req.amountCents() <= 0) {
            throw ApiException.badRequest("Der Betrag muss größer als 0 sein");
        }
        Account main = accounts.findByOwnerIdAndType(userId, AccountType.MAIN)
                .orElseThrow(() -> ApiException.notFound("Du hast noch kein Girokonto"));
        String key = "shared-deposit-" + userId + "-" + req.idempotencyKey().trim();

        bookingService.lockAccounts(List.of(main.getId(), accountId));
        if (accounts.balanceOf(main.getId()) < req.amountCents()) {
            throw ApiException.badRequest("Nicht genug Guthaben");
        }
        bookingService.book(BookingType.INTERNAL, "Einzahlung Gemeinschaftskonto", key, userId,
                new Line(main.getId(), -req.amountCents(), "Sonstiges"),
                new Line(accountId, req.amountCents(), "Sonstiges"));
        return accounts.balanceOf(accountId);
    }

    // Überweisung vom Gemeinschaftskonto. RESTRICTED nur bis zum eigenen Tageslimit.
    @Transactional
    public TransferResultDto transfer(Long userId, Long accountId, TransferRequest req) {
        requireShared(accountId);
        Member me = requireActiveMember(accountId, userId);
        if (me.role() == MemberRole.RESTRICTED) {
            bookingService.lockAccounts(List.of(accountId));   // zwei Überweisungen gleichzeitig: nacheinander prüfen
            long spent = spentToday(accountId, userId);
            if (spent + req.amountCents() > me.dailyLimitCents()) {
                warnLimit(userId, accountId, req.amountCents(), me.dailyLimitCents(), spent);   // NB1
                throw ApiException.badRequest("Dein Tageslimit von " + euro(me.dailyLimitCents())
                        + " € ist überschritten (heute schon " + euro(spent) + " €)");
            }
        }
        return transferService.transferFromShared(userId, accountId, req);
    }

    // Auflösen nur bei 0,00 €
    @Transactional
    public void close(Long userId, Long accountId) {
        Account account = requireShared(accountId);
        Member me = requireActiveMember(accountId, userId);
        if ("A".equals(account.getShareModel())) {
            requireNoApprovalNeeded(accountId);
        } else {
            requireAdmin(me);
        }
        bookingService.lockAccounts(List.of(accountId));
        if (accounts.balanceOf(accountId) != 0) {
            throw ApiException.badRequest("Das Konto muss leer sein (0,00 €)");
        }
        jdbc.update("DELETE FROM account_member WHERE account_id = ? AND status = 'INVITED'", accountId);
        account.close();
        accounts.save(account);
    }

    // ------------------------------------------------------------------ Hilfen

    private Account requireShared(Long accountId) {
        Account account = accounts.findById(accountId)
                .orElseThrow(() -> ApiException.notFound("Konto nicht gefunden"));
        if (account.getType() != AccountType.SUB || "CLOSED".equals(account.getStatus())) {
            throw ApiException.notFound("Gemeinschaftskonto nicht gefunden");
        }
        return account;
    }

    private Member requireActiveMember(Long accountId, Long userId) {
        Member m = member(accountId, userId);
        if (m == null || !m.active()) {
            throw ApiException.forbidden("Du bist kein Mitglied dieses Kontos");
        }
        return m;
    }

    private static void requireAdmin(Member m) {
        if (m.role() != MemberRole.ADMIN) {
            throw ApiException.forbidden(ADMIN_ONLY);
        }
    }

    // Modell A: allein darf man selbst entscheiden, ab 2 Mitinhabern nur per Anfrage (GK2)
    private void requireNoApprovalNeeded(Long accountId) {
        Integer owners = jdbc.queryForObject(
                "SELECT COUNT(*) FROM account_member WHERE account_id = ? AND status = 'ACTIVE'", Integer.class,
                accountId);
        if (owners != null && owners > 1) {
            throw ApiException.conflict(NEEDS_APPROVAL);
        }
    }

    private Member member(Long accountId, Long userId) {
        List<Member> rows = jdbc.query("""
                        SELECT user_id, role, status, daily_limit_cents FROM account_member
                         WHERE account_id = ? AND user_id = ?""",
                (rs, i) -> new Member(rs.getLong("user_id"), MemberRole.valueOf(rs.getString("role")),
                        rs.getString("status"), (Long) rs.getObject("daily_limit_cents", Long.class)),
                accountId, userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private SharedAccountDto dto(Account account, Long userId) {
        Member me = member(account.getId(), userId);
        boolean active = me != null && me.active();
        List<MemberDto> members = !active ? null : jdbc.query("""
                        SELECT m.user_id, u.first_name || ' ' || u.last_name AS name, m.role, m.status,
                               m.daily_limit_cents
                          FROM account_member m JOIN app_user u ON u.id = m.user_id
                         WHERE m.account_id = ? ORDER BY m.joined_at NULLS LAST, m.user_id""",
                (rs, i) -> new MemberDto(rs.getLong("user_id"), rs.getString("name"),
                        MemberRole.valueOf(rs.getString("role")), rs.getString("status"),
                        (Long) rs.getObject("daily_limit_cents", Long.class)),
                account.getId());
        return new SharedAccountDto(account.getId(), account.getName(), account.getIban(), account.getShareModel(),
                active ? accounts.balanceOf(account.getId()) : null,
                me == null ? null : me.role(), me == null ? null : me.status(), members);
    }

    // Was dieses Mitglied heute (deutsche Zeit) von diesem Konto überwiesen hat
    private long spentToday(Long accountId, Long userId) {
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        Long sum = jdbc.queryForObject("""
                        SELECT COALESCE(SUM(-bl.amount_cents), 0) FROM booking_line bl
                          JOIN booking b ON b.id = bl.booking_id
                         WHERE bl.account_id = ? AND b.created_by = ? AND bl.amount_cents < 0
                           AND b.booked_at >= ?""",
                Long.class, accountId, userId, Timestamp.from(today.atStartOfDay(ZONE).toInstant()));
        return sum == null ? 0 : sum;
    }

    private Timestamp now() {
        return Timestamp.from(Instant.now(clock));
    }

    private static String euro(long cents) {
        return String.format(Locale.GERMANY, "%,.2f", cents / 100.0);
    }
}
