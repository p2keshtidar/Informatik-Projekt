# API: Karte + Kategorien (KC1b, KA1b)

Für Hedi (KC1a Karte-Screen) und David (KA1a Kategorien-App). Alle Endpunkte brauchen
`Authorization: Bearer <accessToken>`. Beträge in Cent, Zeiten in UTC (ISO-8601) – in der App mit
`.toLocal()` anzeigen. Fehler kommen immer im bekannten Format mit `timestamp`, `status`, `message`.

## 1. Karte (§4)

### GET /api/card → 200

```json
{
  "maskedNumber": "•••• •••• •••• 9884",
  "last4": "9884",
  "expiryMonth": 12,
  "expiryYear": 2030,
  "status": "ACTIVE",
  "dailyLimitCents": 100000,
  "onlineEnabled": true,
  "physicalOrdered": false,
  "physicalOrderedAt": null
}
```

`status` ist `ACTIVE` oder `LOCKED`. **Neu** sind `physicalOrdered` und `physicalOrderedAt`.

### PUT /api/card/lock → 200 · PUT /api/card/unlock → 200

Kein Body. Antwort: die Karte wie oben, mit `"status": "LOCKED"` bzw. `"ACTIVE"`.
Die Sperre gilt sofort: ein Kauf im Shop mit gesperrter Karte gibt **400 „Die Karte ist gesperrt“**.
Der Nutzer bekommt eine Benachrichtigung „Karte gesperrt“ / „Karte entsperrt“.

### PUT /api/card/limit → 200

```json
{ "dailyLimitCents": 50000 }
```

Antwort: die Karte mit neuem `dailyLimitCents`. Erlaubt sind 0 bis 200000 (0,00 € – 2.000,00 €), sonst:

```json
{
  "timestamp": "2026-12-21T09:17:19.810984168Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Das Tageslimit muss zwischen 0,00 € und 2.000,00 € liegen",
  "path": "/api/card/limit"
}
```

### POST /api/card/physical → 200

Kein Body. Bucht 10,00 € Gebühr vom Girokonto (Buchungstyp `FEE`, Text „Gebühr physische Karte“) und
schickt die Benachrichtigung **„Bestellung abgeschlossen“**. Antwort: die Karte mit

```json
"physicalOrdered": true,
"physicalOrderedAt": "2026-12-21T09:17:19.876917253Z"
```

Fehler:

| Status | message | wann |
|---|---|---|
| 409 | Die physische Karte ist schon bestellt | zweite Bestellung |
| 400 | Nicht genug Guthaben für die Gebühr von 10,00 € | Girokonto < 10 € |

## 2. Kategorien (§3.1)

### GET /api/categories → 200

Erst die Standardkategorien (`own: false`), dann die eigenen (`own: true`), jeweils alphabetisch.

```json
[
  { "id": 3,  "name": "Abonnements",  "own": false },
  { "id": 9,  "name": "Einnahmen",    "own": false },
  { "id": 6,  "name": "Freizeit",     "own": false },
  { "id": 10, "name": "Kredit",       "own": false },
  { "id": 1,  "name": "Lebensmittel", "own": false },
  { "id": 5,  "name": "Mobilität",    "own": false },
  { "id": 2,  "name": "Shopping",     "own": false },
  { "id": 8,  "name": "Sonstiges",    "own": false },
  { "id": 7,  "name": "Sparen",       "own": false },
  { "id": 4,  "name": "Wohnen",       "own": false },
  { "id": 15, "name": "Urlaub",       "own": true }
]
```

### POST /api/categories → 201

```json
{ "name": "Urlaub" }
```

Antwort: `{ "id": 15, "name": "Urlaub", "own": true }`. Name 1–30 Zeichen (sonst 400).
Gibt es den Namen schon (auch in anderer Groß-/Kleinschreibung oder als Standardkategorie):

```json
{
  "timestamp": "2026-12-21T09:17:19.933748834Z",
  "status": 409,
  "error": "Conflict",
  "message": "Diese Kategorie gibt es schon",
  "path": "/api/categories"
}
```

### PUT /api/bookings/{id}/category → 204

```json
{ "category": "Urlaub" }
```

`{id}` ist die `id` aus der Umsatzliste (`GET /api/accounts/{accountId}/bookings`, Feld `items[].id`).
Kein Body in der Antwort – danach die Umsatzliste neu laden, dort steht die neue `category`.
Geändert wird nur die Zeile des eigenen Kontos; der Empfänger behält seine Kategorie.

| Status | message | wann |
|---|---|---|
| 400 | Unbekannte Kategorie | Name weder Standard noch eigene Kategorie |
| 403 | Diese Buchung betrifft keines deiner Konten | fremde Buchung |
| 404 | Buchung nicht gefunden | `{id}` gibt es nicht |
