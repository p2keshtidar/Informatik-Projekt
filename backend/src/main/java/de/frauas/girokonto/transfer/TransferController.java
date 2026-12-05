package de.frauas.girokonto.transfer;

import de.frauas.girokonto.auth.AuthUser;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    // Schritt 1 in der App: Empfänger prüfen → Name + maskierte IBAN
    @PostMapping("/api/transfers/check")
    public RecipientDto check(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody CheckRecipientRequest req) {
        return transferService.check(me.id(), req.recipient());
    }

    // Schritt 3 in der App: überweisen (vom Girokonto)
    @PostMapping("/api/transfers")
    public TransferResultDto transfer(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody TransferRequest req) {
        return transferService.transferFromMain(me.id(), req);
    }
}
