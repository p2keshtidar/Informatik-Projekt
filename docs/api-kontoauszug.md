# API: Kontoauszüge und CSV-Export (§7)

Backend: Devon (AU1b) · App: Hedi (AU1a, Kontoauszug-Screen)

Alle Aufrufe brauchen `Authorization: Bearer <accessToken>`.
Erlaubt für den Inhaber des Kontos und für aktive Mitglieder eines Gemeinschaftskontos (wie bei den Umsätzen), sonst `403`.
Unbekanntes Konto → `404`. Fehler kommen wie immer als JSON mit `message`.

Es wird **nichts gespeichert**: PDF und CSV werden bei jedem Aufruf neu aus den Buchungen erzeugt.
Gelöschte Nutzer erscheinen darin als „Gelöschter Nutzer“, IBANs sind gekürzt (`DE89 **** 3000`).

## 1. Liste der Kontoauszüge

`GET /api/accounts/{accountId}/statements`

Alle Monate von der Kontoeröffnung (bzw. der ersten Buchung) bis zum aktuellen Simulationsmonat, **neueste zuerst**.

```json
[
  { "month": "2027-01", "label": "Januar 2027",  "complete": false },
  { "month": "2026-12", "label": "Dezember 2026", "complete": true }
]
```

- `complete: false` = laufender Monat. Der Auszug ist dann vorläufig (Stand heute) – in der App z. B. mit „(vorläufig)“ anzeigen.
- Nach „Monat vorspulen“ (Admin) kommt ein neuer Monat dazu.

## 2. Kontoauszug als PDF

`GET /api/accounts/{accountId}/statements/{month}.pdf` – z. B. `/api/accounts/5/statements/2026-12.pdf`

- Antwort: `200`, `Content-Type: application/pdf`, `Content-Disposition: attachment; filename="Kontoauszug-2026-12.pdf"`
- Inhalt: Konto, gekürzte IBAN, Zeitraum · Tabelle mit **Anfangssaldo**, allen Einzelbuchungen (Datum, Verwendungszweck, Gegenseite, Betrag), **Endsaldo** · Summe Eingänge/Ausgänge.

| Fall | Status | `message` |
|---|---|---|
| Monat nach dem aktuellen | `400` | Dieser Monat liegt in der Zukunft |
| Monat vor der Kontoeröffnung | `404` | Für diesen Monat gibt es keinen Kontoauszug |
| falsches Format (`2026-1`, `Dezember`) | `400` | Monat bitte als JJJJ-MM angeben, z. B. 2026-12 |

In der App: Bytes laden (`res.bodyBytes`, wie beim Beleg) und mit `saveFile(bytes, 'Kontoauszug-2026-12.pdf', 'application/pdf')` speichern/teilen.

## 3. Umsätze als CSV

`GET /api/accounts/{accountId}/bookings.csv`

Gleiche optionale Filter wie die Umsatzliste (`GET /api/accounts/{id}/bookings`): `from`, `to` (JJJJ-MM-TT), `minCents`, `maxCents`, `q`.
Ohne Filter = vollständiger Verlauf. Keine Seiten, **älteste zuerst**, höchstens 10.000 Zeilen. Falsche Filter → `400` (gleiche Texte wie bei der Umsatzliste).

- Antwort: `200`, `Content-Type: text/csv;charset=UTF-8`, `Content-Disposition: attachment; filename="Umsaetze-5.csv"`
- Format für Excel (Deutsch): UTF-8 mit BOM, Trennzeichen `;`, Dezimalkomma, Zeilenende `\r\n`

```
Datum;Buchungsnummer;Art;Verwendungszweck;Gegenseite;Kategorie;Betrag (EUR)
28.12.2026;41;CARD;REWE;REWE;Lebensmittel;-45,99
28.12.2026;42;TRANSFER;"Pizza; Kino";Ben Berg;;-12,50
```

Felder mit `;` oder `"` stehen in Anführungszeichen. Texte, die mit `=`, `+`, `-` oder `@` anfangen, bekommen ein `'` davor (damit Excel keine Formel daraus macht).

In der App: `saveFile(bytes, 'Umsaetze.csv', 'text/csv')`. Die aktuell gesetzten Filter der Umsatzliste einfach mitschicken.

## 4. Nachricht im Monatslauf

Beim „Monat vorspulen“ läuft nach allen Buchungsläufen der Job `STATEMENT` (order 60): jeder aktive Nutzer mit Girokonto bekommt eine Benachrichtigung

- `type`: `STATEMENT`
- `title`: `Kontoauszug Dezember 2026`
- `body`: `Dein Kontoauszug für Dezember 2026 ist bereit (Konten → Kontoauszüge).`

Pro Nutzer und Monat höchstens einmal.
