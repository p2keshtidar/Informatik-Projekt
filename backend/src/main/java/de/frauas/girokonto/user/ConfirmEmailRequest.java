package de.frauas.girokonto.user;

import jakarta.validation.constraints.NotBlank;

// POST /api/users/me/email/confirm – 6-stelliger Code aus der Mail an die neue Adresse
public record ConfirmEmailRequest(
        @NotBlank String code
) {
}
