package de.frauas.girokonto.loan;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

// §3.4 Annuitätenkredit: gleiche Monatsrate, Zins auf die Restschuld, Rest ist Tilgung.
// Alles in Cent; die letzte Rate gleicht Rundungscents aus, damit die Restschuld genau 0 wird.
public final class LoanCalculator {

    private static final MathContext MC = MathContext.DECIMAL64;

    private LoanCalculator() {
    }

    public record Installment(int number, long principalCents, long interestCents) {
        public long totalCents() {
            return principalCents + interestCents;
        }
    }

    // Monatsrate = P · r / (1 − (1 + r)^−n), r = Jahreszins / 12 / 100
    public static long monthlyRate(long principalCents, BigDecimal ratePercent, int months) {
        BigDecimal p = BigDecimal.valueOf(principalCents);
        BigDecimal r = monthlyFactor(ratePercent);
        if (r.signum() == 0) {
            return p.divide(BigDecimal.valueOf(months), 0, RoundingMode.CEILING).longValueExact();
        }
        BigDecimal discount = BigDecimal.ONE.subtract(BigDecimal.ONE.add(r).pow(-months, MC), MC);
        return p.multiply(r, MC).divide(discount, 0, RoundingMode.HALF_UP).longValueExact();
    }

    public static List<Installment> plan(long principalCents, BigDecimal ratePercent, int months) {
        long rate = monthlyRate(principalCents, ratePercent, months);
        BigDecimal r = monthlyFactor(ratePercent);
        List<Installment> list = new ArrayList<>();
        long rest = principalCents;
        for (int n = 1; n <= months; n++) {
            long interest = BigDecimal.valueOf(rest).multiply(r, MC).setScale(0, RoundingMode.HALF_UP).longValueExact();
            long principal = n == months ? rest : Math.min(rate - interest, rest);
            list.add(new Installment(n, principal, interest));
            rest -= principal;
        }
        return list;
    }

    public static long totalInterest(long principalCents, BigDecimal ratePercent, int months) {
        return plan(principalCents, ratePercent, months).stream().mapToLong(Installment::interestCents).sum();
    }

    private static BigDecimal monthlyFactor(BigDecimal ratePercent) {
        return ratePercent.divide(BigDecimal.valueOf(1200), MC);
    }
}
