package de.frauas.girokonto.sim;

import de.frauas.girokonto.auth.AuthUser;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.user.Role;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Nur für die Rolle ADMIN (Demo-Admin aus V5): Simulationszeit ansehen und vorspulen
@RestController
@RequestMapping("/api/admin/sim")
public class AdminController {

    private final MonthlyRunService monthlyRun;

    public AdminController(MonthlyRunService monthlyRun) {
        this.monthlyRun = monthlyRun;
    }

    // {"date":"2026-12-04","offsetDays":0,"jobsRun":[]}
    @GetMapping
    public MonthlyRunService.SimState state(@AuthenticationPrincipal AuthUser me) {
        requireAdmin(me);
        return monthlyRun.state();
    }

    // Uhr +1 Monat, dann Gehalt, Sparraten, Kreditraten, Abos, Kurse
    @PostMapping("/advance-month")
    public MonthlyRunService.SimState advanceMonth(@AuthenticationPrincipal AuthUser me) {
        requireAdmin(me);
        return monthlyRun.advanceMonth();
    }

    // Falls ein Job abgebrochen ist: die fehlenden für das aktuelle Datum nachholen
    @PostMapping("/run-jobs")
    public MonthlyRunService.SimState runJobs(@AuthenticationPrincipal AuthUser me) {
        requireAdmin(me);
        return monthlyRun.runDueJobs();
    }

    private static void requireAdmin(AuthUser me) {
        if (me.role() != Role.ADMIN) {
            throw ApiException.forbidden("Nur für Administratoren");
        }
    }
}
