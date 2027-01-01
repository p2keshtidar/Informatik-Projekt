# Benachrichtigungen (§5) – welche Typen es gibt

Die App zeigt alle Nachrichten unter der Glocke (`GET /api/notifications`, neueste zuerst, max. 50).
Jede Nachricht: `id`, `type`, `title`, `body`, `bookingId` (oder `null`), `approvalRequestId` (oder `null`), `read`, `createdAt`.
Die App muss für neue Typen **nichts** ändern – Titel und Text kommen fertig auf Deutsch vom Server.

## Neu mit NB1

| type | wann | Beispiel-Titel | bookingId |
|---|---|---|---|
| `MONEY_IN` | jemand überweist dir Geld | Geldeingang: +25,00 € | ja |
| `TRANSFER_SENT` | deine Überweisung ist gebucht (auch vom Gemeinschaftskonto) | Überweisung ausgeführt | ja |
| `PAYMENT` | Kauf im Shop (Karte oder Gemeinschaftskonto) | Kartenzahlung / Zahlung vom Gemeinschaftskonto | ja |
| `LOGIN_FAILED` | erster falscher Login-Versuch (Passwort oder Code) einer Reihe | Fehlgeschlagene Anmeldung | nein |
| `LOGIN_LOCKED` | 5. Fehlversuch → Anmeldung 5 Minuten gesperrt | Anmeldung gesperrt | nein |
| `LIMIT_EXCEEDED` | Zahlung wegen Tageslimit abgelehnt (Überweisung, Karte, eingeschränktes Mitglied) | Tageslimit der Karte erreicht | nein |

- Doppelte Anfrage (gleicher `idempotencyKey`) → keine zweite Nachricht.
- `LIMIT_EXCEEDED`: höchstens eine pro Limit-Art und Tag; bleibt gespeichert, obwohl die Zahlung mit 400 abgelehnt wird.
- Abgelehnte Zahlungen aus anderen Gründen (z. B. nicht genug Guthaben) → keine Nachricht, die App zeigt ja schon den Fehler.
- Unbekannte E-Mail beim Login → keine Nachricht (niemand wird benachrichtigt).

## Schon vorher da

`SALARY`, `SAVINGS_SKIPPED`, `LOAN_PAYOUT`, `LOAN_RATE_FAILED`, `LOAN_PAID_OFF`, `SUBSCRIPTION_SKIPPED`, `STATEMENT`,
`CARD_LOCKED`, `CARD_UNLOCKED`, `CARD_ORDERED`, `SHARED_INVITATION`, `SHARED_REMOVED`, `APPROVAL_REQUEST`, `APPROVAL_DONE`.
