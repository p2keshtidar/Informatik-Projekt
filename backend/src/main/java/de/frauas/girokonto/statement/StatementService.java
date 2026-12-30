package de.frauas.girokonto.statement;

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
import de.frauas.girokonto.account.Account;
import de.frauas.girokonto.account.AccountService;
import de.frauas.girokonto.booking.BookingItemDto;
import de.frauas.girokonto.booking.BookingQueryService;
import de.frauas.girokonto.booking.BookingQueryService.Filter;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.common.Iban;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// §7 Monatlicher PDF-Kontoauszug (Anfangssaldo, alle Einzelbuchungen, Endsaldo) und CSV-Export.
// Beides wird bei jedem Aufruf neu aus dem Hauptbuch erzeugt – es wird nichts gespeichert
// (passt zu §1 Konto löschen: keine gespeicherten PDFs mit Namen).
// Zugriff wie bei den Umsätzen: Inhaber oder aktives Mitglied (Gemeinschaftskonto), sonst 403.
@Service
public class StatementService {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final Color GREEN = new Color(0x1B, 0x6B, 0x4F);

    // Eintrag in der Liste der Kontoauszüge. complete = false: laufender Monat (vorläufig)
    public record StatementMonth(String month, String label, boolean complete) {
    }

    private final AccountService accountService;
    private final BookingQueryService bookings;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public StatementService(AccountService accountService, BookingQueryService bookings, JdbcTemplate jdbc,
                            Clock clock) {
        this.accountService = accountService;
        this.bookings = bookings;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // Alle Monate von der ersten Buchung (oder Kontoeröffnung) bis heute, neueste zuerst
    @Transactional(readOnly = true)
    public List<StatementMonth> months(Long userId, Long accountId) {
        Account account = accountService.requireReadableAccount(userId, accountId);
        YearMonth current = currentMonth();
        List<StatementMonth> result = new ArrayList<>();
        for (YearMonth m = current; !m.isBefore(firstMonth(account)); m = m.minusMonths(1)) {
            result.add(new StatementMonth(m.toString(), label(m), m.isBefore(current)));
        }
        return result;
    }

    // PDF für einen Monat. 400 Zukunft, 404 vor der Kontoeröffnung
    @Transactional(readOnly = true)
    public byte[] statementPdf(Long userId, Long accountId, YearMonth month) {
        Account account = accountService.requireReadableAccount(userId, accountId);
        YearMonth current = currentMonth();
        if (month.isAfter(current)) {
            throw ApiException.badRequest("Dieser Monat liegt in der Zukunft");
        }
        if (month.isBefore(firstMonth(account))) {
            throw ApiException.notFound("Für diesen Monat gibt es keinen Kontoauszug");
        }

        long opening = balanceBefore(accountId, month.atDay(1));
        List<BookingItemDto> items = bookings.allBookingsOf(userId, accountId,
                new Filter(month.atDay(1), month.atEndOfMonth(), null, null, null));
        long closing = opening + items.stream().mapToLong(BookingItemDto::amountCents).sum();
        long in = items.stream().mapToLong(BookingItemDto::amountCents).filter(c -> c > 0).sum();
        long out = items.stream().mapToLong(BookingItemDto::amountCents).filter(c -> c < 0).sum();

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 48, 48, 48, 48);
        PdfWriter.getInstance(doc, bytes);
        doc.open();

        Font title = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 20, GREEN);
        Font bold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
        Font normal = FontFactory.getFont(FontFactory.HELVETICA, 10);
        Font small = FontFactory.getFont(FontFactory.HELVETICA, 8, Color.GRAY);

        doc.add(new Paragraph("PHD Kontor – Kontoauszug " + label(month), title));
        doc.add(new Paragraph(" "));

        PdfPTable head = new PdfPTable(new float[]{1.4f, 3f});
        head.setWidthPercentage(100);
        row(head, "Konto", account.getName(), bold, normal);
        row(head, "IBAN", account.getIban() == null ? "–" : Iban.mask(account.getIban()), bold, normal);
        row(head, "Zeitraum", DAY.format(month.atDay(1)) + " – " + DAY.format(month.atEndOfMonth()), bold, normal);
        if (!month.isBefore(current)) {
            row(head, "Stand", DAY.format(LocalDate.now(clock.withZone(ZONE))) + " (Monat läuft noch, vorläufig)",
                    bold, normal);
        }
        doc.add(head);
        doc.add(new Paragraph(" "));

        PdfPTable table = new PdfPTable(new float[]{1.1f, 3.4f, 1.6f, 1.3f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        header(table, "Datum", bold, Element.ALIGN_LEFT);
        header(table, "Verwendungszweck", bold, Element.ALIGN_LEFT);
        header(table, "Gegenseite", bold, Element.ALIGN_LEFT);
        header(table, "Betrag", bold, Element.ALIGN_RIGHT);
        saldo(table, "Anfangssaldo am " + DAY.format(month.atDay(1)), opening, bold);
        if (items.isEmpty()) {
            PdfPCell none = cell("Keine Buchungen in diesem Monat", normal, Element.ALIGN_LEFT);
            none.setColspan(4);
            table.addCell(none);
        }
        for (BookingItemDto b : items) {
            table.addCell(cell(DAY.format(b.bookedAt().atZone(ZONE)), normal, Element.ALIGN_LEFT));
            table.addCell(cell(b.description(), normal, Element.ALIGN_LEFT));
            table.addCell(cell(b.counterpartyName() == null ? "–" : b.counterpartyName(), normal, Element.ALIGN_LEFT));
            table.addCell(cell(euro(b.amountCents()), normal, Element.ALIGN_RIGHT));
        }
        saldo(table, "Endsaldo am " + DAY.format(month.atEndOfMonth()), closing, bold);
        doc.add(table);
        doc.add(new Paragraph(" "));

        PdfPTable sum = new PdfPTable(new float[]{3f, 1.3f});
        sum.setWidthPercentage(55);
        sum.setHorizontalAlignment(Element.ALIGN_RIGHT);
        row(sum, "Eingänge (" + items.stream().filter(b -> b.amountCents() > 0).count() + ")", euro(in), bold, normal);
        row(sum, "Ausgänge (" + items.stream().filter(b -> b.amountCents() < 0).count() + ")", euro(out), bold, normal);
        doc.add(sum);
        doc.add(new Paragraph(" "));
        doc.add(new Paragraph("Dieser Kontoauszug wurde automatisch erstellt (Banking-Simulation, kein echtes Konto). "
                + "IBANs sind aus Datenschutzgründen gekürzt.", small));
        doc.close();
        return bytes.toByteArray();
    }

    // CSV (Excel-tauglich: UTF-8 mit BOM, Semikolon, Dezimalkomma). Gleiche Filter wie die Umsatzliste.
    @Transactional(readOnly = true)
    public byte[] csv(Long userId, Long accountId, Filter filter) {
        List<BookingItemDto> items = bookings.allBookingsOf(userId, accountId, filter);   // 403 / 400
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("Datum;Buchungsnummer;Art;Verwendungszweck;Gegenseite;Kategorie;Betrag (EUR)\r\n");
        for (BookingItemDto b : items) {
            sb.append(DAY.format(b.bookedAt().atZone(ZONE))).append(';')
                    .append(b.id()).append(';')
                    .append(b.type().name()).append(';')
                    .append(field(b.description())).append(';')
                    .append(field(b.counterpartyName())).append(';')
                    .append(field(b.category())).append(';')
                    .append(String.format(Locale.GERMANY, "%.2f", b.amountCents() / 100.0))
                    .append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    // "2026-12" → "Dezember 2026"
    static String label(YearMonth m) {
        return m.getMonth().getDisplayName(TextStyle.FULL, Locale.GERMANY) + " " + m.getYear();
    }

    private YearMonth currentMonth() {
        return YearMonth.now(clock.withZone(ZONE));
    }

    // Erster Monat: Eröffnung oder (bei vorgespulter Zeit) die erste Buchung, je nachdem was früher war
    private YearMonth firstMonth(Account account) {
        Timestamp first = jdbc.queryForObject("""
                SELECT LEAST(a.created_at, (SELECT MIN(b.booked_at) FROM booking_line bl
                                             JOIN booking b ON b.id = bl.booking_id WHERE bl.account_id = a.id))
                  FROM account a WHERE a.id = ?""", Timestamp.class, account.getId());
        return YearMonth.from(first.toInstant().atZone(ZONE));
    }

    // Kontostand zu Beginn eines Tages = Summe aller Zeilen davor
    private long balanceBefore(Long accountId, LocalDate day) {
        Long sum = jdbc.queryForObject("""
                SELECT COALESCE(SUM(bl.amount_cents), 0) FROM booking_line bl
                  JOIN booking b ON b.id = bl.booking_id
                 WHERE bl.account_id = ? AND b.booked_at < ?""",
                Long.class, accountId, Timestamp.from(day.atStartOfDay(ZONE).toInstant()));
        return sum == null ? 0 : sum;
    }

    // Semikolon, Anführungszeichen oder Zeilenumbruch → in "…" setzen. Formeln (=, +, -, @) entschärfen.
    private static String field(String value) {
        if (value == null) {
            return "";
        }
        String v = value;
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        if (v.contains(";") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            v = "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }

    private static void row(PdfPTable t, String label, String value, Font bold, Font normal) {
        PdfPCell l = cell(label, bold, Element.ALIGN_LEFT);
        PdfPCell v = cell(value, normal, Element.ALIGN_LEFT);
        l.setBorder(PdfPCell.NO_BORDER);
        v.setBorder(PdfPCell.NO_BORDER);
        t.addCell(l);
        t.addCell(v);
    }

    private static void saldo(PdfPTable t, String label, long cents, Font bold) {
        PdfPCell l = cell(label, bold, Element.ALIGN_LEFT);
        l.setColspan(3);
        l.setBackgroundColor(new Color(0xF4, 0xF6, 0xF5));
        PdfPCell v = cell(euro(cents), bold, Element.ALIGN_RIGHT);
        v.setBackgroundColor(new Color(0xF4, 0xF6, 0xF5));
        t.addCell(l);
        t.addCell(v);
    }

    private static void header(PdfPTable t, String text, Font bold, int align) {
        PdfPCell c = cell(text, bold, align);
        c.setBackgroundColor(new Color(0xE8, 0xF3, 0xEE));
        t.addCell(c);
    }

    private static PdfPCell cell(String text, Font font, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setHorizontalAlignment(align);
        c.setPadding(4);
        return c;
    }

    private static String euro(long cents) {
        return String.format(Locale.GERMANY, "%,.2f €", cents / 100.0);
    }
}
