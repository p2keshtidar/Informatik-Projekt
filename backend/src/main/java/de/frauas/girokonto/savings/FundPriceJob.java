package de.frauas.girokonto.savings;

import de.frauas.girokonto.sim.MonthlyJob;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;

// §3.2 Monatslauf, am Ende: je Fonds neuer Kurs = Vormonat × (1 + Zufall −3 % … +5 %), auf Cent gerundet, mind. 0,01 €
@Component
public class FundPriceJob implements MonthlyJob {

    static final long MIN_PRICE_CENTS = 1;

    private final FundPriceRepository prices;
    private final PriceChange change;

    public FundPriceJob(FundPriceRepository prices, PriceChange change) {
        this.prices = prices;
        this.change = change;
    }

    @Override
    public String name() {
        return "FUND_PRICE";
    }

    @Override
    public int order() {
        return 50;
    }

    @Override
    @Transactional   // im Monatslauf läuft schon eine Transaktion, in Tests startet sie hier
    public void run(YearMonth period) {
        for (String code : prices.fundCodes()) {
            if (prices.existsById(new FundPrice.Key(code, period.toString()))) {
                continue;   // Kurs für diesen Monat gibt es schon
            }
            long last = prices.findFirstByFundCodeOrderByPeriodDesc(code).orElseThrow().getPriceCents();
            prices.save(new FundPrice(code, period.toString(), nextPrice(last, change.next())));
        }
    }

    static long nextPrice(long lastCents, double change) {
        long next = BigDecimal.valueOf(lastCents)
                .multiply(BigDecimal.ONE.add(BigDecimal.valueOf(change)))
                .setScale(0, RoundingMode.HALF_UP)
                .longValue();
        return Math.max(MIN_PRICE_CENTS, next);
    }
}
