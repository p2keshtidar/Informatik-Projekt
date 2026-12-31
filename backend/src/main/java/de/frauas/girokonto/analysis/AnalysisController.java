package de.frauas.girokonto.analysis;

import de.frauas.girokonto.analysis.AnalysisService.Analysis;
import de.frauas.girokonto.auth.AuthUser;
import de.frauas.girokonto.common.ApiException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;

// FA1 Finanzanalyse – Beispiel in docs/api-finanzanalyse.md
@RestController
public class AnalysisController {

    private final AnalysisService analysis;

    public AnalysisController(AnalysisService analysis) {
        this.analysis = analysis;
    }

    // GET /api/analysis?month=2026-12 (ohne month = laufender Simulationsmonat)
    @GetMapping("/api/analysis")
    public Analysis analysis(@AuthenticationPrincipal AuthUser me, @RequestParam(required = false) String month) {
        YearMonth m = null;
        if (month != null && !month.isBlank()) {
            try {
                m = YearMonth.parse(month.trim());
            } catch (DateTimeParseException e) {
                throw ApiException.badRequest("Monat bitte als JJJJ-MM angeben, z. B. 2026-12");
            }
        }
        return analysis.analyse(me.id(), m);
    }
}
