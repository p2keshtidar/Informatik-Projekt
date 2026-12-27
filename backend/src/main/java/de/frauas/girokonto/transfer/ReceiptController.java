package de.frauas.girokonto.transfer;

import de.frauas.girokonto.auth.AuthUser;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

// §2 PDF-Beleg: GET /api/bookings/{id}/receipt.pdf → application/pdf (Datei Beleg-{id}.pdf)
@RestController
public class ReceiptController {

    private final ReceiptService receipts;

    public ReceiptController(ReceiptService receipts) {
        this.receipts = receipts;
    }

    @GetMapping("/api/bookings/{id}/receipt.pdf")
    public ResponseEntity<byte[]> receipt(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Beleg-" + id + ".pdf\"")
                .body(receipts.receipt(me.id(), id));
    }
}
