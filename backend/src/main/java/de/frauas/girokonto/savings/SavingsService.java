package de.frauas.girokonto.savings;

import de.frauas.girokonto.account.Account;
import de.frauas.girokonto.account.AccountRepository;
import de.frauas.girokonto.account.AccountType;
import de.frauas.girokonto.booking.BookingService;
import de.frauas.girokonto.booking.BookingService.Line;
import de.frauas.girokonto.booking.BookingType;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.common.Iban;
import de.frauas.girokonto.savings.SavingsDtos.CreateRequest;
import de.frauas.girokonto.savings.SavingsDtos.ForecastDto;
import de.frauas.girokonto.savings.SavingsDtos.ForecastRequest;
import de.frauas.girokonto.savings.SavingsDtos.PayoutDto;
import de.frauas.girokonto.savings.SavingsDtos.PlanDto;
import de.frauas.girokonto.savings.SavingsDtos.PositionDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

// §3.2 Sparpläne mit Musterdepot: Prognose, anlegen, ansehen, auflösen
@Service
public class SavingsService {

    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    static final String CATEGORY = "Sparen";
    static final String DEPOT_ACCOUNT = "DEPOT";

    private final SavingsPlanRepository plans;
    private final DepotPositionRepository positions;
    private final FundPriceRepository prices;
    private final AccountRepository accounts;
    private final BookingService bookingService;
    private final Clock clock;

    public SavingsService(SavingsPlanRepository plans, DepotPositionRepository positions, FundPriceRepository prices,
                          AccountRepository accounts, BookingService bookingService, Clock clock) {
        this.plans = plans;
        this.positions = positions;
        this.prices = prices;
        this.accounts = accounts;
        this.bookingService = bookingService;
        this.clock = clock;
    }

    public ForecastDto forecast(ForecastRequest req) {
        int day = req.executionDay() == null ? 1 : req.executionDay();
        return forecast(req.targetCents(), req.monthlyRateCents(), req.riskLevel(), day);
    }

    // Erste Rate im nächsten Monat am Ausführungstag → Zieldatum = Tag der letzten nötigen Rate
    ForecastDto forecast(long targetCents, long rateCents, RiskLevel risk, int executionDay) {
        if (rateCents > targetCents) {
            throw ApiException.badRequest("Die Rate darf nicht größer als das Ziel sein");
        }
        var r = SavingsForecast.compute(targetCents, rateCents, risk);
        LocalDate targetDate = YearMonth.now(clock.withZone(ZONE)).plusMonths(r.months()).atDay(executionDay);
        return new ForecastDto(r.months(), targetDate, r.projectedCents(), r.paidInCents(), risk.depotPercent());
    }

    @Transactional
    public PlanDto create(Long userId, CreateRequest req) {
        accounts.findByOwnerIdAndType(userId, AccountType.MAIN)
                .orElseThrow(() -> ApiException.badRequest("Du hast noch kein Girokonto"));
        ForecastDto f = forecast(req.targetCents(), req.monthlyRateCents(), req.riskLevel(), req.executionDay());

        String name = req.name().trim();
        Account account = accounts.save(new Account(userId, AccountType.SAVINGS, "Sparplan " + name,
                Iban.forAccountNumber(accounts.nextAccountNumber())));
        SavingsPlan plan = plans.save(new SavingsPlan(userId, account.getId(), name, req.targetCents(),
                f.targetDate(), req.monthlyRateCents(), req.executionDay(), req.riskLevel(), clock.instant()));
        for (String code : prices.fundCodes()) {
            positions.save(new DepotPosition(plan.getId(), code));
        }
        return toDto(plan);
    }

    @Transactional(readOnly = true)
    public List<PlanDto> list(Long userId) {
        return plans.findByUserIdAndStatusOrderById(userId, SavingsPlan.ACTIVE).stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public PlanDto get(Long userId, Long planId) {
        return toDto(requireOwnPlan(userId, planId));
    }

    // Auflösen: Sparguthaben + Anteile × aktueller Kurs → Girokonto (SAVINGS_PAYOUT), Plan und Sparkonto schließen
    @Transactional
    public PayoutDto close(Long userId, Long planId) {
        SavingsPlan plan = requireOwnPlan(userId, planId);
        if (!SavingsPlan.ACTIVE.equals(plan.getStatus())) {
            throw ApiException.badRequest("Der Sparplan ist schon aufgelöst");
        }
        Long main = accounts.findByOwnerIdAndType(userId, AccountType.MAIN).orElseThrow().getId();
        Long depot = depotAccountId();
        bookingService.lockAccounts(List.of(main, plan.getAccountId(), depot));

        long saved = accounts.balanceOf(plan.getAccountId());
        long depotValue = 0;
        for (DepotPosition p : positions.findByPlanIdOrderByFundCode(plan.getId())) {
            depotValue += p.valueCents(currentPrice(p.getFundCode()));
            p.sellAll();
        }

        long total = saved + depotValue;
        if (total > 0) {
            List<Line> lines = new ArrayList<>();
            if (saved != 0) {
                lines.add(new Line(plan.getAccountId(), -saved, CATEGORY));
            }
            if (depotValue != 0) {
                lines.add(new Line(depot, -depotValue, null));
            }
            lines.add(new Line(main, total, CATEGORY));
            bookingService.book(BookingType.SAVINGS_PAYOUT, "Sparplan " + plan.getName() + " aufgelöst",
                    "savings-close-" + plan.getId(), userId, lines);
        }
        plan.close();
        accounts.findById(plan.getAccountId()).orElseThrow().close();
        return new PayoutDto(total, accounts.balanceOf(main));
    }

    // ---------------------------------------------------------------- intern

    SavingsPlan requireOwnPlan(Long userId, Long planId) {
        SavingsPlan plan = plans.findById(planId).orElseThrow(() -> ApiException.notFound("Sparplan nicht gefunden"));
        if (!plan.getUserId().equals(userId)) {
            throw ApiException.forbidden("Das ist nicht dein Sparplan");
        }
        return plan;
    }

    Long depotAccountId() {
        return accounts.findFirstByTypeAndName(AccountType.SYSTEM, DEPOT_ACCOUNT).orElseThrow().getId();
    }

    long currentPrice(String fundCode) {
        return prices.findFirstByFundCodeOrderByPeriodDesc(fundCode)
                .orElseThrow(() -> new IllegalStateException("Kein Kurs für " + fundCode))
                .getPriceCents();
    }

    private PlanDto toDto(SavingsPlan plan) {
        long saved = accounts.balanceOf(plan.getAccountId());
        long depotValue = 0;
        List<PositionDto> list = new ArrayList<>();
        for (DepotPosition p : positions.findByPlanIdOrderByFundCode(plan.getId())) {
            long price = currentPrice(p.getFundCode());
            long value = p.valueCents(price);
            depotValue += value;
            list.add(new PositionDto(p.getFundCode(), prices.fundName(p.getFundCode()), p.getUnits(), price, value,
                    p.getInvestedCents()));
        }
        long total = saved + depotValue;
        int progress = (int) Math.min(100, total * 100 / plan.getTargetCents());
        String iban = accounts.findById(plan.getAccountId()).map(Account::getIban).orElse(null);
        return new PlanDto(plan.getId(), plan.getName(), plan.getAccountId(), iban, plan.getTargetCents(),
                plan.getTargetDate(), plan.getMonthlyRateCents(), plan.getExecutionDay(), plan.getRiskLevel(),
                plan.getStatus(), saved, depotValue, total, progress, list);
    }
}
