package de.frauas.girokonto.transfer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// POST /api/transfers – siehe docs/api-buchungen.md, Abschnitt 3
// recipient = IBAN, E-Mail oder Telefonnummer des Empfängers
// idempotencyKey = UUID, die die App einmal pro Überweisung erzeugt (doppelt senden = 1 Buchung)
public record TransferRequest(
        @NotBlank @Size(max = 100) String recipient,
        @NotNull Long amountCents,
        @NotBlank @Size(max = 140) String purpose,
        @NotBlank @Size(max = 60) String idempotencyKey
) {
}
