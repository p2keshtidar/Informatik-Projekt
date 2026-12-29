package de.frauas.girokonto.shared;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

// GK2 Zustimmungen – Beispiele in docs/api-gemeinschaftskonten.md, Abschnitt "Zustimmungen"
public final class ApprovalDtos {

    private ApprovalDtos() {
    }

    // recipient nur bei ADD_MEMBER (IBAN, E-Mail, Telefon), targetUserId nur bei REMOVE_MEMBER,
    // newModel nur bei CHANGE_MODEL ("B")
    public record CreateApprovalRequest(@NotNull ApprovalAction action,
                                        @Size(max = 100) String recipient,
                                        Long targetUserId,
                                        @Pattern(regexp = "[AB]") String newModel) {
    }

    // approvals/needed: wie viele aktive Mitinhaber schon zugestimmt haben / zustimmen müssen
    // myVote: APPROVE, REJECT oder null · canVote/canCancel: welche Knöpfe die App zeigt
    public record ApprovalDto(Long id, Long accountId, ApprovalAction action, String status,
                              Long requestedBy, String requestedByName, Long targetUserId, String targetName,
                              String newModel, Instant createdAt, Instant expiresAt,
                              int approvals, int needed, String myVote, boolean canVote, boolean canCancel) {
    }
}
