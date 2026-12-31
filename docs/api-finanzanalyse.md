# API: Finanzanalyse und Fixkosten (FA1)

Backend: FA1b · App: FA1a (Finanz-Screen)

Alle Aufrufe brauchen `Authorization: Bearer <accessToken>`. Fehler kommen wie immer als JSON mit `message`.
Grundlage der Analyse ist nur das **Girokonto** des Nutzers. Fixkosten sind Planungsdaten: es wird **nichts automatisch abgebucht**.
Beim Löschen des Kontos werden die Fixkosten entfernt (§1).

## 1. Fixkosten

`GET /api/fixed-costs` → eigene Fixkosten, größter Betrag zuerst, mit Summe

```json
{ "items": [ { "id": 3, "name": "Miete", "amountCents": 65000, "category": "Wohnen" },
             { "id": 4, "name": "Handy", "amountCents": 2000, "category": "Sonstiges" } ],
  "totalCents": 67000 }
```

`POST /api/fixed-costs` → `201` mit dem neuen Eintrag

```json
{ "name": "Miete", "amountCents": 65000, "category": "Wohnen" }
```

- `category` ist optional (Standard: `Wohnen`) und muss eine Standard- oder eigene Kategorie sein (`GET /api/categories`); Groß-/Kleinschreibung egal.

`PUT /api/fixed-costs/{id}` → `200` mit dem geänderten Eintrag (gleicher Body wie POST)

`DELETE /api/fixed-costs/{id}` → `204`

| Fall | Status | `message` |
|---|---|---|
| Name leer oder länger als 60 Zeichen | `400` | Der Name muss 1 bis 60 Zeichen lang sein |
| Betrag < 0,01 € oder > 10.000,00 € | `400` | Der Betrag muss zwischen 0,01 € und 10.000,00 € liegen |
| Kategorie gibt es nicht | `400` | Unbekannte Kategorie |
| schon 30 Einträge | `409` | Höchstens 30 Fixkosten möglich |
| Eintrag eines anderen Nutzers | `403` | Das sind nicht deine Fixkosten |
| unbekannte id | `404` | Fixkosten nicht gefunden |

## 2. Monatsanalyse

`GET /api/analysis?month=2026-12` – ohne `month` = laufender Simulationsmonat

```json
{
  "month": "2026-12", "label": "Dezember 2026", "complete": false,
  "salaryCents": 250000,
  "income":   { "totalCents": 262500, "salaryCents": 250000, "loanPayoutCents": 0, "otherCents": 12500 },
  "expenses": { "totalCents": 10000, "previousTotalCents": 4500,
                "byCategory": [
                  { "category": "Lebensmittel", "cents": 9000, "percent": 90.0, "previousCents": 4500, "changePercent": 100.0 },
                  { "category": "Abonnements",  "cents": 1000, "percent": 10.0, "previousCents": 0,    "changePercent": null } ] },
  "fixed":    { "ownCents": 65000, "subscriptionsCents": 1000, "savingsRatesCents": 0, "loanRatesCents": 0, "totalCents": 66000 },
  "freeCents": 184000,
  "savingsQuotePercent": 0.0,
  "balanceCents": 990000,
  "suggestions": [
    { "type": "SAVINGS_RATE",  "cents": 36500, "category": null, "text": "Du könntest 365,00 € im Monat sparen (20 % von dem, was frei bleibt)." },
    { "type": "MAX_LOAN_RATE", "cents": 92000, "category": null, "text": "Eine Kreditrate bis 920,00 € im Monat wäre für dich tragbar." },
    { "type": "CATEGORY_UP",   "cents": 4500,  "category": "Lebensmittel", "text": "Lebensmittel: 45,00 € mehr als im November (+100,0 %)." },
    { "type": "SUBSCRIPTIONS", "cents": 1000,  "category": null, "text": "Deine Abos kosten 10,00 € im Monat – im Shop kannst du sie kündigen." }
  ]
}
```

| Fall | Status | `message` |
|---|---|---|
| Monat nach dem aktuellen | `400` | Dieser Monat liegt in der Zukunft |
| falsches Format | `400` | Monat bitte als JJJJ-MM angeben, z. B. 2026-12 |

### Rechenregeln

- **Einnahmen** = positive Zeilen des Girokontos im Monat; `salaryCents` = Gehaltsbuchungen, `loanPayoutCents` = Kreditauszahlungen, `otherCents` = Rest (Überweisungen, Startguthaben …).
- **Ausgaben nach Kategorie** = negative Zeilen des Girokontos im Monat, größte zuerst. `percent` = Anteil an allen Ausgaben, `changePercent` = Änderung zum Vormonat (`null`, wenn der Vormonat 0 war).
- **Feste Ausgaben** = eigene Fixkosten + aktive Abos + aktive Sparraten + laufende Kreditraten.
- **Frei verfügbar** = Gehalt − feste Ausgaben. Das ist **genau die Formel der Kreditprüfung (§3.4)**: Fixausgaben = `fixed.ownCents`, Sonstige Verpflichtungen = `fixed.subscriptionsCents`.
- **Sparquote** = Sparraten ÷ Gehalt in % (`null` ohne Gehalt).

### Empfehlungen (`suggestions[].type`)

| type | wann | `cents` |
|---|---|---|
| `SET_SALARY` | kein Gehalt hinterlegt (dann keine Spar-/Kreditempfehlung) | – |
| `OVER_BUDGET` | frei verfügbar ≤ 0 | frei verfügbar (negativ) |
| `SAVINGS_RATE` | frei verfügbar > 0 | 20 % davon, auf 5 € abgerundet, mindestens 10 € |
| `MAX_LOAN_RATE` | frei verfügbar > 0 | 50 % davon (Grenze aus §3.4) |
| `CATEGORY_UP` | Kategorie ≥ +25 % **und** ≥ 20 € über dem Vormonat | Mehrbetrag |
| `SUBSCRIPTIONS` | aktive Abos | Summe der Abos |
| `EMERGENCY_FUND` | Girokonto < 3 × feste Ausgaben | 3 × feste Ausgaben |

In der App: `SAVINGS_RATE` → Knopf „Sparplan anlegen“ (Rate vorausgefüllt), `MAX_LOAN_RATE` → Knopf „Kredit prüfen“ (Fixausgaben = `fixed.ownCents`, Sonstige = `fixed.subscriptionsCents` vorausgefüllt).
Empfehlungen sind eine vereinfachte Modellrechnung – in der App mit dem Hinweis „keine Finanzberatung“ anzeigen.
