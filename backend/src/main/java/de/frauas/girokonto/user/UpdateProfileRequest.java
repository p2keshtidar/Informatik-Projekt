package de.frauas.girokonto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

// PUT /api/users/me – immer alle vier Felder schicken (auch die unveränderten).
// Die E-Mail wird hier nicht geändert, dafür gibt es später PUT /api/users/me/email (P1b).
public record UpdateProfileRequest(
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @NotBlank @Size(max = 30) String phone,
        @NotNull @Past LocalDate birthDate
) {
}
