package de.frauas.girokonto.loan;

import de.frauas.girokonto.loan.AffordabilityService.Affordability;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// §3.4 Kredit: Anfragen und Antworten
public final class LoanDtos {

    private LoanDtos() {
    }

    // Selbstauskunft + Wunschkredit. Grenzen: 500 € – 100.000 €, 6 – 120 Monate, Angaben 0 – 10.000 € im Monat
    public record OfferRequest(@NotNull LoanPurpose purpose,
                               @NotNull @Min(50_000) @Max(10_000_000) Long amountCents,
                               @NotNull @Min(6) @Max(120) Integer termMonths,
                               @NotNull @Min(0) @Max(1_000_000) Long fixedExpensesCents,
                               @NotNull @Min(0) @Max(1_000_000) Long otherObligationsCents) {
    }

    public record ContractRequest(@NotNull LoanPurpose purpose,
                                  @NotNull @Min(50_000) @Max(10_000_000) Long amountCents,
                                  @NotNull @Min(6) @Max(120) Integer termMonths,
                                  @NotNull @Min(0) @Max(1_000_000) Long fixedExpensesCents,
                                  @NotNull @Min(0) @Max(1_000_000) Long otherObligationsCents,
                                  @NotBlank @Size(max = 60) String idempotencyKey) {
    }

    // affordable = false → reason sagt warum ("frei verfügbar ≤ 0" oder "Rate über 50 %")
    public record OfferDto(String bankName, BigDecimal interestRate, long amountCents, int termMonths,
                           long monthlyRateCents, long totalInterestCents, Affordability affordability,
                           boolean affordable, String reason) {
    }

    public record InstallmentDto(int number, LocalDate dueDate, long principalCents, long interestCents,
                                 boolean paid) {
    }

    // installments nur bei GET /api/loans/{id} und nach dem Abschluss, in der Liste null
    public record LoanDto(Long id, Long accountId, String bankName, LoanPurpose purpose, long principalCents,
                          BigDecimal interestRate, int termMonths, long monthlyRateCents, long remainingCents,
                          int paidInstallments, LocalDate nextDueDate, String status,
                          List<InstallmentDto> installments) {
    }
}
