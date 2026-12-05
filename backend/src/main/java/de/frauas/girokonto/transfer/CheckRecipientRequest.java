package de.frauas.girokonto.transfer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// POST /api/transfers/check – nur den Empfänger prüfen, noch nichts buchen
public record CheckRecipientRequest(
        @NotBlank @Size(max = 100) String recipient
) {
}
