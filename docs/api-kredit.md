# API: Kreditkonto (§3.4)

Backend: Devon (KR1) · App: Hedi (KR2).
Alle Endpunkte brauchen `Authorization: Bearer <accessToken>`. Ohne Token → `401`.
Beträge immer in **Cent** (`long`), Zinssatz in **% p. a.**, Datum als `YYYY-MM-DD`.
Fehlerformat wie in `api-buchungen.md` (`timestamp`, `status`, `message`, `path`).

So rechnet das Backend (§3.4):

```
frei verfügbar = Gehalt − (Fixausgaben + aktive Sparraten + bestehende Kreditraten + Sonstige)
tragbar        = frei verfügbar > 0  UND  Monatsrate ≤ 50 % von frei verfügbar
```

- **Gehalt** = `monthlySalaryCents` aus dem Profil (keine Einmalzahlungen).
- **Sparraten** und **Kreditraten** holt das Backend selbst aus den aktiven Verträgen.
- **Fixausgaben** und **Sonstige** gibt der Nutzer in der Selbstauskunft ein.
- Zinssatz und Bankname stehen in `application.yml` unter `app.loan` (zurzeit 5,99 %, „PHD Kontor Bank“).
- Annuität: jeden Monat gleiche Rate, Zins auf die Restschuld, Rest ist Tilgung. Die letzte Rate gleicht Rundungscents aus.

---

## 1. Angebot berechnen (bucht nichts)

`POST /api/loans/offer`

| Feld                    | Typ    | Grenzen                         | Bedeutung                  |
|-------------------------|--------|---------------------------------|----------------------------|
| `purpose`               | String | `CAR`, `HOME`, `OTHER`          | Verwendungszweck           |
| `amountCents`           | long   | 50 000 – 10 000 000 (500 € – 100.000 €) | Kreditsumme        |
| `termMonths`            | int    | 6 – 120                         | Laufzeit in Monaten        |
| `fixedExpensesCents`    | long   | 0 – 1 000 000 (bis 10.000 €)    | Fixausgaben pro Monat      |
| `otherObligationsCents` | long   | 0 – 1 000 000                   | sonstige Verpflichtungen pro Monat |

```json
{
  "purpose": "CAR",
  "amountCents": 1000000,
  "termMonths": 24,
  "fixedExpensesCents": 80000,
  "otherObligationsCents": 20000
}
```

Antwort `200` – **tragbar**:

```json
{
  "bankName": "PHD Kontor Bank",
  "interestRate": 5.99,
  "amountCents": 1000000,
  "termMonths": 24,
  "monthlyRateCents": 44316,
  "totalInterestCents": 63587,
  "affordability": {
    "incomeCents": 250000,
    "fixedExpensesCents": 80000,
    "savingsRatesCents": 0,
    "loanRatesCents": 0,
    "otherObligationsCents": 20000,
    "freeCents": 150000,
    "maxRateCents": 75000
  },
  "affordable": true,
  "reason": null
}
```

Antwort `200` – **nicht tragbar** (die App zeigt `reason` und sperrt „Abschließen“):

```json
{
  "bankName": "PHD Kontor Bank",
  "interestRate": 5.99,
  "amountCents": 1000000,
  "termMonths": 24,
  "monthlyRateCents": 44316,
  "totalInterestCents": 63587,
  "affordability": {
    "incomeCents": 250000,
    "fixedExpensesCents": 200000,
    "savingsRatesCents": 0,
    "loanRatesCents": 0,
    "otherObligationsCents": 0,
    "freeCents": 50000,
    "maxRateCents": 25000
  },
  "affordable": false,
  "reason": "Nicht tragbar: die Rate ist höher als 50 % des frei verfügbaren Betrags"
}
```

Mögliche `reason`-Texte:
- `Nicht tragbar: frei verfügbar ist 0,00 € oder weniger`
- `Nicht tragbar: die Rate ist höher als 50 % des frei verfügbaren Betrags`

Falsche Selbstauskunft (negativ, über der Grenze, unbekannter Zweck) → `400`:

```json
{
  "timestamp": "2026-12-17T10:23:53.646Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Eingaben sind ungültig",
  "path": "/api/loans/offer",
  "fields": {
    "termMonths": "must be greater than or equal to 6",
    "fixedExpensesCents": "must be greater than or equal to 0"
  }
}
```

---

## 2. Kredit abschließen

`POST /api/loans` – gleiche Felder wie das Angebot **plus** `idempotencyKey` (UUID, die App erzeugt sie einmal pro Antrag).

```json
{
  "purpose": "CAR",
  "amountCents": 120000,
  "termMonths": 6,
  "fixedExpensesCents": 80000,
  "otherObligationsCents": 20000,
  "idempotencyKey": "0b6f1c1e-2f5a-4c55-9d1d-1f0a1b2c3d4e"
}
```

Was passiert:
1. Das Backend prüft die Tragfähigkeit **noch einmal** (nicht tragbar → `400` mit demselben Text wie `reason`).
2. Neues Kreditkonto (Typ `LOAN`, eigene IBAN, Name „Kredit Auto/Wohnen/Sonstiges“) – es erscheint in `GET /api/accounts` mit **negativem** Saldo (= Restschuld).
3. Die Kreditsumme ist **sofort** auf dem Girokonto (Buchung `LOAN_PAYOUT`, Kategorie „Kredit“).
4. Tilgungsplan: erste Rate im nächsten Monat, Fälligkeitstag = heutiger Tag (höchstens 28.).
5. Benachrichtigung „Kredit ausgezahlt“.

Gleicher `idempotencyKey` noch einmal → derselbe Kredit, **keine** zweite Auszahlung.

Antwort `201`:

```json
{
  "id": 7,
  "accountId": 193,
  "bankName": "PHD Kontor Bank",
  "purpose": "CAR",
  "principalCents": 120000,
  "interestRate": 5.99,
  "termMonths": 6,
  "monthlyRateCents": 20351,
  "remainingCents": 120000,
  "paidInstallments": 0,
  "nextDueDate": "2027-01-17",
  "status": "ACTIVE",
  "installments": [
    { "number": 1, "dueDate": "2027-01-17", "principalCents": 19752, "interestCents": 599, "paid": false },
    { "number": 2, "dueDate": "2027-02-17", "principalCents": 19851, "interestCents": 500, "paid": false },
    { "number": 3, "dueDate": "2027-03-17", "principalCents": 19950, "interestCents": 401, "paid": false },
    { "number": 4, "dueDate": "2027-04-17", "principalCents": 20049, "interestCents": 302, "paid": false },
    { "number": 5, "dueDate": "2027-05-17", "principalCents": 20149, "interestCents": 202, "paid": false },
    { "number": 6, "dueDate": "2027-06-17", "principalCents": 20249, "interestCents": 101, "paid": false }
  ]
}
```

---

## 3. Meine Kredite

`GET /api/loans` → `200`, Liste (ohne Tilgungsplan, `installments` ist `null`):

```json
[
  {
    "id": 7,
    "accountId": 193,
    "bankName": "PHD Kontor Bank",
    "purpose": "CAR",
    "principalCents": 120000,
    "interestRate": 5.99,
    "termMonths": 6,
    "monthlyRateCents": 20351,
    "remainingCents": 100248,
    "paidInstallments": 1,
    "nextDueDate": "2027-02-17",
    "status": "ACTIVE",
    "installments": null
  }
]
```

`status`: `ACTIVE` (läuft) oder `PAID_OFF` (Restschuld 0,00 €, `nextDueDate` ist dann `null`).

## 4. Ein Kredit mit Tilgungsplan

`GET /api/loans/{id}` → `200`, wie die Antwort aus Abschnitt 2 (mit `installments`, `paid: true` für gebuchte Raten).
Fremder Kredit → `403` „Das ist nicht dein Kredit“ · unbekannt → `404`.

---

## 5. Monatliche Rate (automatisch, kein Endpunkt)

Beim Monatslauf („Monat vorspulen“ im Admin-Bereich) bucht der Job `LOAN_RATE` (Reihenfolge 30, nach Gehalt 10 und Sparraten 20)
alle fälligen Raten: Girokonto − Rate, Kreditkonto + Tilgung, Systemkonto ZINSEN + Zins.

- Jede Rate genau **einmal** (Schlüssel `LOAN_RATE:<Kredit>:<Rate>`), auch wenn mehrere Monate nachgeholt werden.
- Nicht genug Geld → keine Buchung, Benachrichtigung „Kreditrate nicht gedeckt“, der nächste Lauf versucht es wieder.
- Letzte Rate bezahlt → `PAID_OFF`, Benachrichtigung „Kredit getilgt“.
- Die Umsätze stehen auf dem Girokonto und dem Kreditkonto: `GET /api/accounts/{accountId}/bookings` (Kategorie „Kredit“).
