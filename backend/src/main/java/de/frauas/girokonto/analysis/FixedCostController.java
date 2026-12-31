package de.frauas.girokonto.analysis;

import de.frauas.girokonto.analysis.FixedCostService.FixedCostDto;
import de.frauas.girokonto.analysis.FixedCostService.FixedCostList;
import de.frauas.girokonto.auth.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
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

// FA1 Fixkosten – Beispiele in docs/api-finanzanalyse.md
@RestController
@RequestMapping("/api/fixed-costs")
public class FixedCostController {

    public record FixedCostRequest(@NotBlank @Size(max = 60) String name, @NotNull Long amountCents,
                                   @Size(max = 30) String category) {
    }

    private final FixedCostService fixedCosts;

    public FixedCostController(FixedCostService fixedCosts) {
        this.fixedCosts = fixedCosts;
    }

    @GetMapping
    public FixedCostList list(@AuthenticationPrincipal AuthUser me) {
        return fixedCosts.list(me.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FixedCostDto create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody FixedCostRequest req) {
        return fixedCosts.create(me.id(), req.name(), req.amountCents(), req.category());
    }

    @PutMapping("/{id}")
    public FixedCostDto update(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                               @Valid @RequestBody FixedCostRequest req) {
        return fixedCosts.update(me.id(), id, req.name(), req.amountCents(), req.category());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        fixedCosts.delete(me.id(), id);
    }
}
