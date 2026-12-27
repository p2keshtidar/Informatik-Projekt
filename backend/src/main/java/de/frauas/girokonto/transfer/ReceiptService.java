package de.frauas.girokonto.transfer;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import de.frauas.girokonto.booking.BookingQueryService;
import de.frauas.girokonto.booking.BookingQueryService.Detail;
import de.frauas.girokonto.booking.BookingQueryService.DetailLine;
import de.frauas.girokonto.common.Iban;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

// §2 PDF-Beleg einer Buchung. Wird bei jedem Aufruf neu erzeugt, nichts gespeichert.
// Wer ihn sehen darf (nur Beteiligte, sonst 403) und die Namen ("Gelöschter Nutzer") liefert BookingQueryService.
@Service
public class ReceiptService {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm 'Uhr'");
    private static final Color GREEN = new Color(0x1B, 0x6B, 0x4F);

    private final BookingQueryService bookings;

    public ReceiptService(BookingQueryService bookings) {
        this.bookings = bookings;
    }

    public byte[] receipt(Long userId, Long bookingId) {
        Detail d = bookings.booking(userId, bookingId);   // 404 / 403
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 56, 56, 56, 56);
        PdfWriter.getInstance(doc, out);
        doc.open();

        Font title = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 20, GREEN);
        Font bold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11);
        Font normal = FontFactory.getFont(FontFactory.HELVETICA, 11);
        Font small = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.GRAY);

        doc.add(new Paragraph("PHD Kontor – Buchungsbeleg", title));
        doc.add(new Paragraph(" "));

        PdfPTable head = new PdfPTable(new float[]{1.3f, 3f});
        head.setWidthPercentage(100);
        row(head, "Buchungsnummer", String.valueOf(d.id()), bold, normal);
        row(head, "Datum", TIME.format(d.bookedAt().atZone(ZONE)), bold, normal);
        row(head, "Art", typeLabel(d.type().name()), bold, normal);
        row(head, "Verwendungszweck", d.description(), bold, normal);
        doc.add(head);
        doc.add(new Paragraph(" "));

        PdfPTable lines = new PdfPTable(new float[]{2.4f, 2f, 1.4f});
        lines.setWidthPercentage(100);
        header(lines, "Konto", bold);
        header(lines, "IBAN", bold);
        header(lines, "Betrag", bold);
        for (DetailLine l : d.lines()) {
            lines.addCell(cell(l.name(), normal, Element.ALIGN_LEFT));
            lines.addCell(cell(l.iban() == null ? "–" : Iban.mask(l.iban()), normal, Element.ALIGN_LEFT));
            lines.addCell(cell(euro(l.amountCents()) + " €", normal, Element.ALIGN_RIGHT));
        }
        doc.add(lines);
        doc.add(new Paragraph(" "));
        doc.add(new Paragraph("Dieser Beleg wurde automatisch erstellt und ist ohne Unterschrift gültig. "
                + "IBANs sind aus Datenschutzgründen gekürzt.", small));
        doc.close();
        return out.toByteArray();
    }

    private static void row(PdfPTable t, String label, String value, Font bold, Font normal) {
        PdfPCell l = cell(label, bold, Element.ALIGN_LEFT);
        PdfPCell v = cell(value, normal, Element.ALIGN_LEFT);
        l.setBorder(PdfPCell.NO_BORDER);
        v.setBorder(PdfPCell.NO_BORDER);
        t.addCell(l);
        t.addCell(v);
    }

    private static void header(PdfPTable t, String text, Font bold) {
        PdfPCell c = cell(text, bold, Element.ALIGN_LEFT);
        c.setBackgroundColor(new Color(0xE8, 0xF3, 0xEE));
        t.addCell(c);
    }

    private static PdfPCell cell(String text, Font font, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setHorizontalAlignment(align);
        c.setPadding(5);
        return c;
    }

    private static String typeLabel(String type) {
        return switch (type) {
            case "TRANSFER" -> "Überweisung";
            case "CARD" -> "Kartenzahlung";
            case "SALARY" -> "Gehalt";
            case "SUBSCRIPTION" -> "Abo";
            case "FEE" -> "Gebühr";
            case "SAVINGS_RATE" -> "Sparrate";
            case "LOAN_RATE" -> "Kreditrate";
            case "LOAN_PAYOUT" -> "Kreditauszahlung";
            default -> type;
        };
    }

    private static String euro(long cents) {
        return String.format(Locale.GERMANY, "%,.2f", cents / 100.0);
    }
}
