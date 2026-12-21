package de.frauas.girokonto.loan;

import de.frauas.girokonto.account.AccountRepository;
import de.frauas.girokonto.account.AccountType;
import de.frauas.girokonto.booking.Booking;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import de.frauas.girokonto.notification.NotificationService;
import de.frauas.girokonto.sim.MonthlyJob;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

// §3.4 + §8: Monatslauf nach Gehalt (10) und Sparraten (20) – fällige Annuitätenraten abbuchen:
// Girokonto −, Kreditkonto + Tilgung, ZINSEN + Zins. Schlüssel LOAN_RATE:<Kredit>:<Rate> → jede Rate genau 1×,
// auch beim Nachholen mehrerer Monate. Nicht gedeckt → keine Buchung, Benachrichtigung, nächster Lauf versucht es wieder.
@Component
public class LoanRateJob implements MonthlyJob {

    private final LoanRepository loans;
    private final LoanInstallmentRepository installments;
    private final AccountRepository accounts;
    private final BookingService bookingService;
    private final LoanService loanService;
    private final NotificationService notifications;
    private final Clock clock;

    public LoanRateJob(LoanRepository loans, LoanInstallmentRepository installments, AccountRepository accounts,
                       BookingService bookingService, LoanService loanService, NotificationService notifications,
                       Clock clock) {
        this.loans = loans;
        this.installments = installments;
        this.accounts = accounts;
        this.bookingService = bookingService;
        this.loanService = loanService;
        this.notifications = notifications;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "LOAN_RATE";
    }

    @Override
    public int order() {
        return 30;
    }

    @Override
    @Transactional
    public void run(YearMonth period) {
        Long interestAccount = loanService.interestAccountId();
        Set<Long> blocked = new HashSet<>();   // eine Rate fehlt → spätere Raten dieses Kredits auch nicht
        for (LoanInstallment rate : installments.findDueBefore(period.plusMonths(1).atDay(1))) {
            if (!blocked.contains(rate.getLoanId()) && !pay(rate, interestAccount)) {
                blocked.add(rate.getLoanId());
            }
        }
    }

    private boolean pay(LoanInstallment rate, Long interestAccount) {
        Loan loan = loans.findById(rate.getLoanId()).orElseThrow();
        Long main = accounts.findByOwnerIdAndType(loan.getUserId(), AccountType.MAIN).orElseThrow().getId();
        bookingService.lockAccounts(List.of(main, loan.getAccountId(), interestAccount));
        if (accounts.balanceOf(main) < rate.getTotalCents()) {
            notifications.notify(loan.getUserId(), "LOAN_RATE_FAILED", "Kreditrate nicht gedeckt",
                    String.format(Locale.GERMANY,
                            "Rate %d (%,.2f €) konnte nicht abgebucht werden – nächster Versuch beim nächsten Monatslauf.",
                            rate.getNumber(), rate.getTotalCents() / 100.0));
            return false;
        }
        List<Line> lines = new ArrayList<>();
        lines.add(new Line(main, -rate.getTotalCents(), LoanService.CATEGORY));
        lines.add(new Line(loan.getAccountId(), rate.getPrincipalCents(), LoanService.CATEGORY));
        if (rate.getInterestCents() > 0) {
            lines.add(new Line(interestAccount, rate.getInterestCents(), null));
        }
        Booking b = bookingService.book(BookingType.LOAN_RATE, "Kreditrate " + rate.getNumber(),
                "LOAN_RATE:" + loan.getId() + ":" + rate.getNumber(), null, lines);
        rate.paid(b.getId(), clock.instant());
        installments.save(rate);

        if (installments.countByLoanIdAndBookingIdIsNull(loan.getId()) == 0) {
            loan.paidOff();
            loans.save(loan);
            notifications.notify(loan.getUserId(), "LOAN_PAID_OFF", "Kredit getilgt",
                    "Die letzte Rate ist bezahlt – Restschuld 0,00 €.");
        }
        return true;
    }
}
