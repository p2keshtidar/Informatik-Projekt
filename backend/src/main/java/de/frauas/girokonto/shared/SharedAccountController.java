package de.frauas.girokonto.shared;

import de.frauas.girokonto.auth.AuthUser;
import de.frauas.girokonto.shared.SharedAccountDtos.CreateRequest;
import de.frauas.girokonto.shared.SharedAccountDtos.DepositRequest;
import de.frauas.girokonto.shared.SharedAccountDtos.InvitationAnswer;
import de.frauas.girokonto.shared.SharedAccountDtos.InviteRequest;
import de.frauas.girokonto.shared.SharedAccountDtos.LimitRequest;
import de.frauas.girokonto.shared.SharedAccountDtos.SharedAccountDto;
import de.frauas.girokonto.transfer.TransferRequest;
import de.frauas.girokonto.transfer.TransferResultDto;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

// §3.3 Gemeinschaftskonten
@RestController
@RequestMapping("/api/shared-accounts")
public class SharedAccountController {

    private final SharedAccountService shared;

    public SharedAccountController(SharedAccountService shared) {
        this.shared = shared;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SharedAccountDto create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody CreateRequest req) {
        return shared.create(me.id(), req);
    }

    @GetMapping
    public List<SharedAccountDto> list(@AuthenticationPrincipal AuthUser me) {
        return shared.list(me.id());
    }

    @GetMapping("/{id}")
    public SharedAccountDto get(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return shared.get(me.id(), id);
    }

    @PostMapping("/{id}/members")
    public SharedAccountDto invite(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                   @Valid @RequestBody InviteRequest req) {
        return shared.invite(me.id(), id, req);
    }

    // Antwort auf eine Einladung: {"accept": true} oder {"accept": false} (abgelehnt → 204)
    @PostMapping("/{id}/invitation")
    public ResponseEntity<SharedAccountDto> answer(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                                   @Valid @RequestBody InvitationAnswer req) {
        SharedAccountDto dto = shared.answer(me.id(), id, req.accept());
        return dto == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(dto);
    }

    @PutMapping("/{id}/members/{userId}/limit")
    public SharedAccountDto limit(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                  @PathVariable Long userId, @Valid @RequestBody LimitRequest req) {
        return shared.setLimit(me.id(), id, userId, req.dailyLimitCents());
    }

    // Modell B: Admin entfernt Mitglied, oder man tritt selbst aus (eigene userId) → 200 bzw. 204
    @DeleteMapping("/{id}/members/{userId}")
    public ResponseEntity<SharedAccountDto> removeMember(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                                         @PathVariable Long userId) {
        SharedAccountDto dto = shared.removeMember(me.id(), id, userId);
        return dto == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(dto);
    }

    @PostMapping("/{id}/deposit")
    public Map<String, Long> deposit(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                     @Valid @RequestBody DepositRequest req) {
        return Map.of("balanceCents", shared.deposit(me.id(), id, req));
    }

    @PostMapping("/{id}/transfers")
    public TransferResultDto transfer(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                      @Valid @RequestBody TransferRequest req) {
        return shared.transfer(me.id(), id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void close(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        shared.close(me.id(), id);
    }
}
