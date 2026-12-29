package de.frauas.girokonto.shared;

import de.frauas.girokonto.auth.AuthUser;
import de.frauas.girokonto.shared.ApprovalDtos.ApprovalDto;
import de.frauas.girokonto.shared.ApprovalDtos.CreateApprovalRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// §3.3 Zustimmungen bei Modell A – Beispiele in docs/api-gemeinschaftskonten.md
@RestController
@RequestMapping("/api/shared-accounts/{id}/requests")
public class ApprovalController {

    private final ApprovalService approvals;

    public ApprovalController(ApprovalService approvals) {
        this.approvals = approvals;
    }

    @GetMapping
    public List<ApprovalDto> list(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return approvals.list(me.id(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApprovalDto create(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                              @Valid @RequestBody CreateApprovalRequest req) {
        return approvals.create(me.id(), id, req);
    }

    @PostMapping("/{requestId}/approve")
    public ApprovalDto approve(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @PathVariable Long requestId) {
        return approvals.approve(me.id(), id, requestId);
    }

    @PostMapping("/{requestId}/reject")
    public ApprovalDto reject(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @PathVariable Long requestId) {
        return approvals.reject(me.id(), id, requestId);
    }

    @PostMapping("/{requestId}/cancel")
    public ApprovalDto cancel(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @PathVariable Long requestId) {
        return approvals.cancel(me.id(), id, requestId);
    }
}
