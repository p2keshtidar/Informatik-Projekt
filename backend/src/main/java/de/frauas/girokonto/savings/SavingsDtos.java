package de.frauas.girokonto.savings;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// Alle Anfragen und Antworten von /api/savings an einer Stelle
public final class SavingsDtos {

    private SavingsDtos() {
    }

    // POST /api/savings/forecast – nur rechnen, nichts anlegen
    public record ForecastRequest(
            @NotNull @Min(5000) @Max(10_000_000) Long targetCents,
            @NotNull @Min(100) Long monthlyRateCents,
            @NotNull RiskLevel riskLevel,
            @Min(1) @Max(28) Integer executionDay) {
    }

    // POST /api/savings – anlegen
    public record CreateRequest(
            @NotBlank @Size(max = 60) String name,
            @NotNull @Min(5000) @Max(10_000_000) Long targetCents,
            @NotNull @Min(100) Long monthlyRateCents,
            @NotNull @Min(1) @Max(28) Integer executionDay,
            @NotNull RiskLevel riskLevel) {
    }

    // months = Anzahl Raten bis zum Ziel, projectedCents = Sparguthaben + Depotwert im letzten Monat
    public record ForecastDto(int months, LocalDate targetDate, long projectedCents, long paidInCents,
                              int depotPercent) {
    }

    public record PositionDto(String fundCode, String fundName, BigDecimal units, long priceCents,
                              long valueCents, long investedCents) {
    }

    // savedCents = Sparguthaben auf dem Sparkonto, depotValueCents = Anteile × aktueller Kurs
    public record PlanDto(Long id, String name, Long accountId, String iban, long targetCents,
                          LocalDate targetDate, long monthlyRateCents, int executionDay, RiskLevel riskLevel,
                          String status, long savedCents, long depotValueCents, long totalCents,
                          int progressPercent, List<PositionDto> positions) {
    }

    public record PayoutDto(long paidOutCents, long newMainBalanceCents) {
    }
}
