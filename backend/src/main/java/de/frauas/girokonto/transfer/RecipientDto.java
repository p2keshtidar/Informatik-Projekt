package de.frauas.girokonto.transfer;

// Antwort auf /api/transfers/check: wer bekommt das Geld? IBAN nur maskiert.
public record RecipientDto(String name, String maskedIban) {
}
