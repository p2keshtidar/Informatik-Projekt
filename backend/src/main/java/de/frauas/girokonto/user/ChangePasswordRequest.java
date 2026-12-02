package de.frauas.girokonto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// PUT /api/users/me/password – Regeln für das neue Passwort prüft PasswordPolicy im UserService
public record ChangePasswordRequest(
        @NotBlank @Size(max = 100) String currentPassword,
        @NotBlank @Size(max = 100) String newPassword
) {
}
