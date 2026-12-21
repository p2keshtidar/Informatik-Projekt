package de.frauas.girokonto.loan;

import de.frauas.girokonto.auth.AuthUser;
import de.frauas.girokonto.loan.LoanDtos.ContractRequest;
import de.frauas.girokonto.loan.LoanDtos.LoanDto;
import de.frauas.girokonto.loan.LoanDtos.OfferDto;
import de.frauas.girokonto.loan.LoanDtos.OfferRequest;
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

// §3.4 Kreditkonto – Beispiele mit JSON in docs/api-kredit.md
@RestController
@RequestMapping("/api/loans")
public class LoanController {

    private final LoanService loans;

    public LoanController(LoanService loans) {
        this.loans = loans;
    }

    // Tragfähigkeit prüfen + Angebot berechnen (bucht nichts)
    @PostMapping("/offer")
    public OfferDto offer(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody OfferRequest req) {
        return loans.offer(me.id(), req);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LoanDto contract(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody ContractRequest req) {
        return loans.contract(me.id(), req);
    }

    @GetMapping
    public List<LoanDto> list(@AuthenticationPrincipal AuthUser me) {
        return loans.list(me.id());
    }

    @GetMapping("/{id}")
    public LoanDto get(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return loans.get(me.id(), id);
    }
}
