package de.frauas.girokonto.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// PUT /api/users/me/email – neue Adresse, an die der Bestätigungscode geht
public record ChangeEmailRequest(
        @NotBlank @Email @Size(max = 255) String email
) {
}
