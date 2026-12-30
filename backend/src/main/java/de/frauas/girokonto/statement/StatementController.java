package de.frauas.girokonto.statement;

import de.frauas.girokonto.auth.AuthUser;
import de.frauas.girokonto.booking.BookingQueryService.Filter;
import de.frauas.girokonto.common.ApiException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;

// §7 Kontoauszüge (PDF) und CSV-Export – siehe docs/api-kontoauszug.md
@RestController
public class StatementController {

    private static final MediaType CSV = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8);

    private final StatementService statements;

    public StatementController(StatementService statements) {
        this.statements = statements;
    }

    // GET /api/accounts/5/statements → [{"month":"2026-12","label":"Dezember 2026","complete":false}, …]
    @GetMapping("/api/accounts/{accountId}/statements")
    public List<StatementService.StatementMonth> months(@AuthenticationPrincipal AuthUser me,
                                                        @PathVariable Long accountId) {
        return statements.months(me.id(), accountId);
    }

    // GET /api/accounts/5/statements/2026-12.pdf → Kontoauszug-2026-12.pdf
    @GetMapping("/api/accounts/{accountId}/statements/{month}.pdf")
    public ResponseEntity<byte[]> pdf(@AuthenticationPrincipal AuthUser me, @PathVariable Long accountId,
                                      @PathVariable String month) {
        YearMonth m = parseMonth(month);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Kontoauszug-" + m + ".pdf\"")
                .body(statements.statementPdf(me.id(), accountId, m));
    }

    // GET /api/accounts/5/bookings.csv?from=…&to=…&minCents=…&maxCents=…&q=… (alles optional, wie die Umsatzliste)
    @GetMapping("/api/accounts/{accountId}/bookings.csv")
    public ResponseEntity<byte[]> csv(
            @AuthenticationPrincipal AuthUser me,
            @PathVariable Long accountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long minCents,
            @RequestParam(required = false) Long maxCents,
            @RequestParam(required = false) String q) {
        return ResponseEntity.ok()
                .contentType(CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Umsaetze-" + accountId + ".csv\"")
                .body(statements.csv(me.id(), accountId, new Filter(from, to, minCents, maxCents, q)));
    }

    private static YearMonth parseMonth(String month) {
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest("Monat bitte als JJJJ-MM angeben, z. B. 2026-12");
        }
    }
}
