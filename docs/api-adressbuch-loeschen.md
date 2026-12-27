# API: Adressbuch, PDF-Beleg, Konto löschen (AB1b, LO1)

Für Hedi (AB1a Adressbuch + Beleg, LO2 Konto löschen). Alle Endpunkte brauchen
`Authorization: Bearer <accessToken>`. Beträge in Cent, Zeiten in UTC. Fehler im bekannten Format
mit `timestamp`, `status`, `message` – `message` direkt anzeigen.

## 1. Adressbuch (§2)

### GET /api/contacts → 200

Alphabetisch nach Spitzname (sonst Name). `iban` zum Überweisen (als `recipient`), `maskedIban` zum Anzeigen.

```json
[ {
  "id": 10,
  "name": "Test Nutzer",
  "nickname": "Benni",
  "iban": "DE32990000001000000205",
  "maskedIban": "DE32 **** 0205"
} ]
```

### POST /api/contacts → 201

`recipient` = IBAN, E-Mail oder Telefonnummer (wie bei der Überweisung). `nickname` darf fehlen.

```json
{ "recipient": "ben@example.de", "nickname": "Benni" }
```

Antwort: ein Eintrag wie oben. Fehler:

| Status | message | wann |
|---|---|---|
| 409 | Dieser Empfänger ist schon im Adressbuch | gleiche Person (auch über andere IBAN/E-Mail) |
| 400 | Du kannst dich nicht selbst speichern | eigene Adresse |
| 404 | Empfänger ist kein PHD-Kontor-Nutzer | unbekannt |

### DELETE /api/contacts/{id} → 204

Fremder oder unbekannter Eintrag → 404 „Kontakt nicht gefunden“.

### Beim Überweisen speichern

`POST /api/transfers` hat ein neues, optionales Feld `saveContact`:

```json
{ "recipient": "ben@example.de", "amountCents": 1250, "purpose": "Pizza Freitag",
  "idempotencyKey": "…", "saveContact": true }
```

Schon im Adressbuch → kein Fehler, kein zweiter Eintrag. Fehlt das Feld → wie bisher.

## 2. PDF-Beleg (§2)

### GET /api/bookings/{id}/receipt.pdf → 200 `application/pdf`

`{id}` = `items[].id` aus der Umsatzliste. Antwort sind die PDF-Bytes, Header
`Content-Disposition: attachment; filename="Beleg-273.pdf"`. Wird bei jedem Aufruf neu erzeugt.

Inhalt: Buchungsnummer, Datum + Uhrzeit (deutsche Zeit), Art, Verwendungszweck, Tabelle Konto / IBAN (gekürzt) / Betrag.
Ein gelöschter Partner steht als „Gelöschter Nutzer“ drin.

| Status | wann |
|---|---|
| 403 | Buchung betrifft keines meiner Konten |
| 404 | Buchung gibt es nicht |

In der App: mit Token laden (`response.bodyBytes`) und speichern bzw. teilen (Web: Download, Android/iOS: Teilen).

## 3. Konto löschen (§1)

### GET /api/users/me/deletion-check → 200

Für den Screen: vorher anzeigen, was noch fehlt.

```json
{
  "possible": false,
  "reasons": [ "Das Girokonto muss genau 0,00 € haben (jetzt 9.987,50 €)" ]
}
```

Mögliche `reasons` (mehrere gleichzeitig möglich):

- „Erst alle Kredite abbezahlen“
- „Erst aus allen Gemeinschaftskonten austreten“
- „Erst alle Sparpläne auflösen“
- „Das Girokonto muss genau 0,00 € haben (jetzt … €)“
- „Auf „Tagesgeld“ sind noch … €“

### DELETE /api/users/me → 204

```json
{ "password": "Kontor!Blau7Wald" }
```

Danach: alle Tokens ungültig (jeder Aufruf → 401) → in der App Tokens löschen und zum Login.
Abos werden gekündigt, Karte, Benachrichtigungen und Adressbuch-Einträge gelöscht, Konten geschlossen.
Buchungen bleiben, beim Partner steht „Gelöschter Nutzer“. E-Mail und Telefonnummer sind wieder frei.

Fehler (beide **400**, nicht 401 – die App darf dabei nicht abmelden):

```json
{ "status": 400, "message": "Das Passwort ist falsch", "…": "…" }
{ "status": 400, "message": "Das Girokonto muss genau 0,00 € haben (jetzt 9.987,50 €)", "…": "…" }
```

Mehrere Gründe stehen mit „ · “ getrennt in `message`.
