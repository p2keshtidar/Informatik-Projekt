package de.frauas.girokonto.loan;

import de.frauas.girokonto.account.Account;
import de.frauas.girokonto.account.AccountRepository;
import de.frauas.girokonto.account.AccountType;
import de.frauas.girokonto.booking.Booking;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.common.Iban;
import de.frauas.girokonto.loan.AffordabilityService.Affordability;
import de.frauas.girokonto.loan.LoanDtos.ContractRequest;
import de.frauas.girokonto.loan.LoanDtos.InstallmentDto;
import de.frauas.girokonto.loan.LoanDtos.LoanDto;
import de.frauas.girokonto.loan.LoanDtos.OfferDto;
import de.frauas.girokonto.loan.LoanDtos.OfferRequest;
import de.frauas.girokonto.notification.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

// §3.4 Kredit: Angebot mit Tragfähigkeitsprüfung, Abschluss mit sofortiger Auszahlung, Tilgungsplan
@Service
public class LoanService {

    static final String CATEGORY = "Kredit";
    static final String INTEREST_ACCOUNT = "ZINSEN";
    static final String NOT_AFFORDABLE = "Nicht tragbar – der Kredit kann nicht abgeschlossen werden";
    static final String NOTHING_FREE = "Nicht tragbar: frei verfügbar ist 0,00 € oder weniger";
    static final String OVER_LIMIT = "Nicht tragbar: die Rate ist höher als 50 % des frei verfügbaren Betrags";
    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    private final LoanRepository loans;
    private final LoanInstallmentRepository installments;
    private final AffordabilityService affordability;
    private final AccountRepository accounts;
    private final BookingService bookingService;
    private final NotificationService notifications;
    private final LoanProperties props;
    private final Clock clock;

    public LoanService(LoanRepository loans, LoanInstallmentRepository installments, AffordabilityService affordability,
                       AccountRepository accounts, BookingService bookingService, NotificationService notifications,
                       LoanProperties props, Clock clock) {
        this.loans = loans;
        this.installments = installments;
        this.affordability = affordability;
        this.accounts = accounts;
        this.bookingService = bookingService;
        this.notifications = notifications;
        this.props = props;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ Angebot (bucht nichts)

    @Transactional(readOnly = true)
    public OfferDto offer(Long userId, OfferRequest req) {
        return offer(userId, req.purpose(), req.amountCents(), req.termMonths(), req.fixedExpensesCents(),
                req.otherObligationsCents());
    }

    private OfferDto offer(Long userId, LoanPurpose purpose, long amount, int months, long fixed, long other) {
        Affordability a = affordability.check(userId, fixed, other);
        long monthly = LoanCalculator.monthlyRate(amount, props.interestRate(), months);
        long interest = LoanCalculator.totalInterest(amount, props.interestRate(), months);
        boolean ok = AffordabilityService.affordable(a, monthly);
        String reason = ok ? null : a.freeCents() <= 0 ? NOTHING_FREE : OVER_LIMIT;
        return new OfferDto(props.bankName(), props.interestRate(), amount, months, monthly, interest, a, ok, reason);
    }

    // ------------------------------------------------------------------ Abschließen

    @Transactional
    public LoanDto contract(Long userId, ContractRequest req) {
        String key = "loan-payout-" + userId + "-" + req.idempotencyKey().trim();
        var existing = loans.findByPayoutKey(key);
        if (existing.isPresent()) {
            return dto(existing.get(), true);   // doppelt abgeschickt → derselbe Kredit, keine 2. Auszahlung
        }

        OfferDto offer = offer(userId, req.purpose(), req.amountCents(), req.termMonths(), req.fixedExpensesCents(),
                req.otherObligationsCents());
        if (!offer.affordable()) {
            throw ApiException.badRequest(offer.reason());
        }
        Long main = accounts.findByOwnerIdAndType(userId, AccountType.MAIN)
                .orElseThrow(() -> ApiException.notFound("Du hast noch kein Girokonto")).getId();

        // eigenes Kreditkonto mit IBAN (die App zeigt jedes Konto mit IBAN); Saldo im Minus = Restschuld
        Account loanAccount = accounts.save(new Account(userId, AccountType.LOAN, "Kredit " + req.purpose().label(),
                Iban.forAccountNumber(accounts.nextAccountNumber())));

        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        int dueDay = Math.min(today.getDayOfMonth(), 28);
        Loan loan = loans.save(new Loan(userId, loanAccount.getId(), req.purpose(), req.amountCents(),
                props.interestRate(), req.termMonths(), offer.monthlyRateCents(), dueDay, clock.instant(),
                offer.affordability()));

        // Tilgungsplan: erste Rate im nächsten Monat am Fälligkeitstag
        for (LoanCalculator.Installment i : LoanCalculator.plan(req.amountCents(), props.interestRate(), req.termMonths())) {
            installments.save(new LoanInstallment(loan.getId(), i.number(),
                    today.plusMonths(i.number()).withDayOfMonth(dueDay), i.principalCents(), i.interestCents()));
        }

        // Auszahlung (Buchungslogik): Kreditkonto −, Girokonto +
        Booking payout = bookingService.book(BookingType.LOAN_PAYOUT, "Kreditauszahlung " + props.bankName(), key,
                userId, new Line(loanAccount.getId(), -req.amountCents(), CATEGORY),
                new Line(main, req.amountCents(), CATEGORY));
        loan.setPayoutBookingId(payout.getId());

        notifications.notify(userId, "LOAN_PAYOUT", "Kredit ausgezahlt",
                String.format(Locale.GERMANY, "%,.2f € sind auf deinem Girokonto. Monatsrate: %,.2f €.",
                        req.amountCents() / 100.0, offer.monthlyRateCents() / 100.0));
        return dto(loan, true);
    }

    // ------------------------------------------------------------------ Lesen

    @Transactional(readOnly = true)
    public List<LoanDto> list(Long userId) {
        return loans.findByUserIdOrderById(userId).stream().map(l -> dto(l, false)).toList();
    }

    @Transactional(readOnly = true)
    public LoanDto get(Long userId, Long loanId) {
        Loan loan = loans.findById(loanId).orElseThrow(() -> ApiException.notFound("Kredit nicht gefunden"));
        if (!loan.getUserId().equals(userId)) {
            throw ApiException.forbidden("Das ist nicht dein Kredit");
        }
        return dto(loan, true);
    }

    private LoanDto dto(Loan loan, boolean withPlan) {
        List<InstallmentDto> plan = installments.findByLoanIdOrderByNumber(loan.getId()).stream()
                .map(i -> new InstallmentDto(i.getNumber(), i.getDueDate(), i.getPrincipalCents(),
                        i.getInterestCents(), i.isPaid()))
                .toList();
        int paid = (int) plan.stream().filter(InstallmentDto::paid).count();
        LocalDate next = plan.stream().filter(i -> !i.paid()).map(InstallmentDto::dueDate).findFirst().orElse(null);
        return new LoanDto(loan.getId(), loan.getAccountId(), props.bankName(), loan.getPurpose(),
                loan.getPrincipalCents(), loan.getInterestRate().stripTrailingZeros(), loan.getTermMonths(),
                loan.getMonthlyRateCents(), -accounts.balanceOf(loan.getAccountId()), paid, next, loan.getStatus(),
                withPlan ? plan : null);
    }

    Long interestAccountId() {
        return accounts.findFirstByTypeAndName(AccountType.SYSTEM, INTEREST_ACCOUNT).orElseThrow().getId();
    }
}
