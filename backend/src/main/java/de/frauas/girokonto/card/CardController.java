package de.frauas.girokonto.card;

import de.frauas.girokonto.auth.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// §4 Karte – Beispiele in docs/api-karte-kategorien.md
@RestController
public class CardController {

    public record LimitRequest(@NotNull Long dailyLimitCents) {
    }

    private final CardService cardService;
    private final CardControlService control;

    public CardController(CardService cardService, CardControlService control) {
        this.cardService = cardService;
        this.control = control;
    }

    // GET /api/card → maskierte Nummer, Ablauf, Status, Tageslimit, physische Karte bestellt?
    @GetMapping("/api/card")
    public CardDto myCard(@AuthenticationPrincipal AuthUser me) {
        return cardService.cardOf(me.id());
    }

    @PutMapping("/api/card/lock")
    public CardDto lock(@AuthenticationPrincipal AuthUser me) {
        return control.lock(me.id());
    }

    @PutMapping("/api/card/unlock")
    public CardDto unlock(@AuthenticationPrincipal AuthUser me) {
        return control.unlock(me.id());
    }

    @PutMapping("/api/card/limit")
    public CardDto limit(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody LimitRequest req) {
        return control.setLimit(me.id(), req.dailyLimitCents());
    }

    @PostMapping("/api/card/physical")
    public CardDto orderPhysical(@AuthenticationPrincipal AuthUser me) {
        return control.orderPhysical(me.id());
    }
}
