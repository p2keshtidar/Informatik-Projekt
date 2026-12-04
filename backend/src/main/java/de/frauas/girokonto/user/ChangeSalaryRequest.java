package de.frauas.girokonto.user;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

// PUT /api/users/me/salary – monatliches fiktives Gehalt in Cent (0 = kein Gehalt, höchstens 10.000,00 €)
public record ChangeSalaryRequest(
        @NotNull @Min(0) @Max(1_000_000) Long monthlySalaryCents
) {
}
