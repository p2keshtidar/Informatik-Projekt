package de.frauas.girokonto.shared;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

// §3.3 Gemeinschaftskonten – alle Anfragen und Antworten
public final class SharedAccountDtos {

    private SharedAccountDtos() {
    }

    // model: "A" = alle gleichberechtigt (Mitinhaber), "B" = Admin + eingeschränkte Mitglieder
    public record CreateRequest(@NotBlank @Size(max = 100) String name,
                                @NotNull @Pattern(regexp = "[AB]") String model) {
    }

    // recipient = IBAN, E-Mail oder Telefon (wie bei der Überweisung)
    // role nur bei Modell B: ADMIN oder RESTRICTED (dann dailyLimitCents Pflicht)
    public record InviteRequest(@NotBlank @Size(max = 100) String recipient, MemberRole role,
                                @Min(0) Long dailyLimitCents) {
    }

    public record InvitationAnswer(@NotNull Boolean accept) {
    }

    public record DepositRequest(@NotNull Long amountCents, @NotBlank @Size(max = 60) String idempotencyKey) {
    }

    public record LimitRequest(@NotNull @Min(0) Long dailyLimitCents) {
    }

    public record MemberDto(Long userId, String name, MemberRole role, String status, Long dailyLimitCents) {
    }

    // balanceCents und members sind null, solange man nur eingeladen ist
    public record SharedAccountDto(Long id, String name, String iban, String model, Long balanceCents,
                                   MemberRole myRole, String myStatus, List<MemberDto> members) {
    }
}
