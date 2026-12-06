package de.frauas.girokonto.savings;

import de.frauas.girokonto.common.ApiException;

import java.math.BigDecimal;
import java.math.RoundingMode;

// Prognose: Monat für Monat die Rate einzahlen, nur der Depotanteil wird mit 3,0 % p. a. (0,25 % je Monat) verzinst
final class SavingsForecast {

    static final BigDecimal MONTHLY_FACTOR = new BigDecimal("1.0025");
    static final int MAX_MONTHS = 600;   // 50 Jahre

    record Result(int months, long projectedCents, long paidInCents) {
    }

    private SavingsForecast() {
    }

    static Result compute(long targetCents, long rateCents, RiskLevel risk) {
        long depotRate = risk.depotCents(rateCents);
        long cashRate = rateCents - depotRate;
        long depot = 0;
        long cash = 0;
        for (int month = 1; month <= MAX_MONTHS; month++) {
            // erst den Bestand verzinsen, dann die neue Rate dazu
            depot = BigDecimal.valueOf(depot).multiply(MONTHLY_FACTOR).setScale(0, RoundingMode.HALF_UP).longValueExact();
            depot += depotRate;
            cash += cashRate;
            if (depot + cash >= targetCents) {
                return new Result(month, depot + cash, rateCents * month);
            }
        }
        throw ApiException.badRequest("Mit dieser Rate ist das Ziel nicht in 50 Jahren erreichbar");
    }
}
