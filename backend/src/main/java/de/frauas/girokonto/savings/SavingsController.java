package de.frauas.girokonto.savings;

import de.frauas.girokonto.auth.AuthUser;
import de.frauas.girokonto.savings.SavingsDtos.CreateRequest;
import de.frauas.girokonto.savings.SavingsDtos.ForecastDto;
import de.frauas.girokonto.savings.SavingsDtos.ForecastRequest;
import de.frauas.girokonto.savings.SavingsDtos.PayoutDto;
import de.frauas.girokonto.savings.SavingsDtos.PlanDto;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/savings")
public class SavingsController {

    private final SavingsService savings;

    public SavingsController(SavingsService savings) {
        this.savings = savings;
    }

    // nur rechnen, nichts speichern (für die Vorschau in der App)
    @PostMapping("/forecast")
    public ForecastDto forecast(@Valid @RequestBody ForecastRequest req) {
        return savings.forecast(req);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PlanDto create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody CreateRequest req) {
        return savings.create(me.id(), req);
    }

    @GetMapping
    public List<PlanDto> list(@AuthenticationPrincipal AuthUser me) {
        return savings.list(me.id());
    }

    @GetMapping("/{id}")
    public PlanDto get(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return savings.get(me.id(), id);
    }

    // auflösen: alles zurück aufs Girokonto
    @DeleteMapping("/{id}")
    public PayoutDto close(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return savings.close(me.id(), id);
    }
}
