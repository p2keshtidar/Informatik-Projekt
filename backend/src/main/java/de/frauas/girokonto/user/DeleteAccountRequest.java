package de.frauas.girokonto.user;

import jakarta.validation.constraints.NotBlank;

// DELETE /api/users/me – Passwort zur Bestätigung
public record DeleteAccountRequest(@NotBlank String password) {
}
