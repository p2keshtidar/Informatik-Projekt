package de.frauas.girokonto.card;

import de.frauas.girokonto.auth.AuthUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CardController {

    private final CardService cardService;

    public CardController(CardService cardService) {
        this.cardService = cardService;
    }

    // GET /api/card → maskierte Nummer, Ablauf, Status, Tageslimit
    @GetMapping("/api/card")
    public CardDto myCard(@AuthenticationPrincipal AuthUser me) {
        return cardService.cardOf(me.id());
    }
}
