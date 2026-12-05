package de.frauas.girokonto.transfer;

// Antwort auf /api/transfers: die Buchung und der neue Kontostand des Senders
public record TransferResultDto(Long bookingId, long newBalanceCents) {
}
