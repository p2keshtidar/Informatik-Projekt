# API: Gemeinschaftskonten (§3.3)

Backend: Devon (GK1, in main seit PR #34; GK2 Zustimmungen) · App: David (GK3, GK4).
Alle Endpunkte brauchen `Authorization: Bearer <accessToken>`. Ohne Token → `401`.
Beträge in **Cent**, Fehlerformat wie in `api-buchungen.md`.

| Modell | Rollen | Wer darf was |
|---|---|---|
| **A** – alle gleichberechtigt | alle `CO_OWNER` | jeder: einzahlen, überweisen. Einladen, Entfernen, Austreten, Auflösen, Modell ändern: allein direkt – **ab 2 Mitinhabern nur per Anfrage** (Abschnitt 10), direkt → `409` |
| **B** – Admin + Eingeschränkte | `ADMIN`, `RESTRICTED` | `ADMIN`: alles, auch einladen, Limits ändern, auflösen · `RESTRICTED`: einzahlen und überweisen **bis zum eigenen Tageslimit** |

Status eines Mitglieds: `INVITED` (eingeladen, noch kein Zugriff auf Saldo/Umsätze) → `ACTIVE`.

Ein Gemeinschaftskonto steht für alle **aktiven** Mitglieder auch in `GET /api/accounts` (Typ `SUB`).
Umsätze: `GET /api/accounts/{id}/bookings` (gleiche Filter wie beim Girokonto, für alle aktiven Mitglieder).

---

## 1. Anlegen

`POST /api/shared-accounts`

```json
{ "name": "Urlaub", "model": "A" }
```

Antwort `201` (Ersteller ist bei A `CO_OWNER`, bei B `ADMIN`):

```json
{
  "id": 196,
  "name": "Urlaub",
  "iban": "DE71990000001000000182",
  "model": "A",
  "balanceCents": 0,
  "myRole": "CO_OWNER",
  "myStatus": "ACTIVE",
  "members": [
    { "userId": 160, "name": "Anna Apfel", "role": "CO_OWNER", "status": "ACTIVE", "dailyLimitCents": null }
  ]
}
```

## 2. Meine Gemeinschaftskonten (inkl. Einladungen)

`GET /api/shared-accounts` → `200`. Bei Einladungen sind `balanceCents` und `members` `null`:

```json
[
  {
    "id": 195,
    "name": "WG-Kasse",
    "iban": "DE98990000001000000181",
    "model": "B",
    "balanceCents": null,
    "myRole": "RESTRICTED",
    "myStatus": "INVITED",
    "members": null
  }
]
```

## 3. Ein Konto

`GET /api/shared-accounts/{id}` → `200`, Format wie in Abschnitt 1. Nur aktive Mitglieder (sonst `403`), aufgelöst/unbekannt → `404`.

```json
{
  "id": 195,
  "name": "WG-Kasse",
  "iban": "DE98990000001000000181",
  "model": "B",
  "balanceCents": 3500,
  "myRole": "RESTRICTED",
  "myStatus": "ACTIVE",
  "members": [
    { "userId": 160, "name": "Anna Apfel", "role": "ADMIN", "status": "ACTIVE", "dailyLimitCents": null },
    { "userId": 161, "name": "Ben Birnbaum", "role": "RESTRICTED", "status": "ACTIVE", "dailyLimitCents": 5000 }
  ]
}
```

## 4. Einladen

`POST /api/shared-accounts/{id}/members` – `recipient` = IBAN, E-Mail oder Telefon (wie bei der Überweisung).
`role` und `dailyLimitCents` nur bei Modell B (`RESTRICTED` braucht ein Limit, sonst `400`).

```json
{ "recipient": "ben@example.com", "role": "RESTRICTED", "dailyLimitCents": 2000 }
```

Antwort `200`: das Konto (Format Abschnitt 3), das neue Mitglied mit `"status": "INVITED"`. Der Eingeladene bekommt eine Benachrichtigung.

| Fehler | Wann |
|---|---|
| `403` „Das darf nur ein Admin“ | Modell B, kein Admin |
| `409` „Bei mehreren Mitinhabern müssen alle zustimmen (Anfrage)“ | Modell A mit 2+ Mitinhabern |
| `409` „… ist schon Mitglied oder eingeladen“ | doppelt |
| `400` „Du bist schon Mitglied“ | sich selbst einladen |
| `404` | Empfänger unbekannt |

## 5. Einladung annehmen / ablehnen

`POST /api/shared-accounts/{id}/invitation`

```json
{ "accept": true }
```

`accept: true` → `200` + Konto (jetzt `"myStatus": "ACTIVE"`) · `accept: false` → `204` (Einladung gelöscht).

## 6. Einzahlen (vom eigenen Girokonto)

`POST /api/shared-accounts/{id}/deposit`

```json
{ "amountCents": 5000, "idempotencyKey": "uuid-von-der-app" }
```

Antwort `200`: `{ "balanceCents": 5000 }` (neuer Saldo des Gemeinschaftskontos). Nicht genug Geld → `400`.

## 7. Überweisen (vom Gemeinschaftskonto)

`POST /api/shared-accounts/{id}/transfers` – Body wie `POST /api/transfers` (auch an das eigene Girokonto erlaubt):

```json
{ "recipient": "anna@example.com", "amountCents": 1500, "purpose": "Einkauf", "idempotencyKey": "uuid" }
```

Antwort `200`: `{ "bookingId": 285, "newBalanceCents": 3500 }`

`RESTRICTED` über dem Tageslimit → `400`:

```json
{
  "timestamp": "2026-12-17T10:23:54.083Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Dein Tageslimit von 20,00 € ist überschritten (heute schon 15,00 €)",
  "path": "/api/shared-accounts/195/transfers"
}
```

## 8. Tageslimit ändern (Modell B, nur Admin)

`PUT /api/shared-accounts/{id}/members/{userId}/limit`

```json
{ "dailyLimitCents": 5000 }
```

Antwort `200`: Konto. Kein Admin → `403` „Das darf nur ein Admin“ · Mitglied nicht `RESTRICTED` → `400`.

## 9. Auflösen

`DELETE /api/shared-accounts/{id}` → `204`. Nur bei **0,00 €**, sonst `400` „Das Konto muss leer sein (0,00 €)“.
Modell A: nur allein (sonst `409`), Modell B: nur Admin (sonst `403`).

---

## 10. Zustimmungen (Modell A ab 2 Mitinhabern, GK2)

Alle **aktiven** Mitinhaber müssen zustimmen. Der Antragsteller stimmt mit dem Absenden zu.
Einmal ablehnen → `REJECTED`. Antragsteller nimmt zurück → `CANCELLED`. Nach **7 Tagen** → `EXPIRED`.
Je Konto höchstens **eine** offene Anfrage. Alle anderen bekommen eine Benachrichtigung
(Typ `APPROVAL_REQUEST`, Feld `approvalRequestId`), am Ende alle eine `APPROVAL_DONE`.

| action | Extra-Feld | was passiert nach Zustimmung aller |
|---|---|---|
| `CHANGE_MODEL` | `"newModel": "B"` | Konto wird Modell B, alle werden `ADMIN` |
| `ADD_MEMBER` | `"recipient"`: IBAN/E-Mail/Telefon | Person wird eingeladen (`INVITED`, muss noch annehmen) |
| `REMOVE_MEMBER` | `"targetUserId"` | Person ist raus |
| `LEAVE` | – | Antragsteller ist raus. **Bei nur 2 Mitinhabern = Auflösung** → nur bei 0,00 € |
| `CLOSE` | – | Konto aufgelöst, nur bei 0,00 € |

### Anfrage stellen

`POST /api/shared-accounts/{id}/requests`

```json
{ "action": "CHANGE_MODEL", "newModel": "B" }
```

Antwort `201`:

```json
{
  "id": 15,
  "accountId": 245,
  "action": "CHANGE_MODEL",
  "status": "PENDING",
  "requestedBy": 208,
  "requestedByName": "Anna Apfel",
  "targetUserId": null,
  "targetName": null,
  "newModel": "B",
  "createdAt": "2026-12-21T09:30:04.387315Z",
  "expiresAt": "2026-12-28T09:30:04.387315Z",
  "approvals": 1,
  "needed": 2,
  "myVote": "APPROVE",
  "canVote": false,
  "canCancel": true
}
```

`canVote` / `canCancel` sagen der App, welche Knöpfe sie zeigt. Restzeit = `expiresAt` − jetzt.

| Status | message | wann |
|---|---|---|
| 409 | Es gibt schon eine offene Anfrage für dieses Konto | |
| 400 | Allein brauchst du keine Anfrage – direkt ändern | nur 1 aktiver Mitinhaber |
| 400 | Anfragen gibt es nur bei Modell A | |
| 400 | Das Konto muss leer sein (0,00 €) | `CLOSE`, oder `LEAVE` zu zweit |
| 409 | Diese Person ist schon Mitglied oder eingeladen | `ADD_MEMBER` |

### Anfragen eines Kontos

`GET /api/shared-accounts/{id}/requests` → `200`, neueste zuerst, gleiche Objekte wie oben
(bei Ben: `"myVote": null, "canVote": true, "canCancel": false`).

### Abstimmen / zurücknehmen

`POST /api/shared-accounts/{id}/requests/{requestId}/approve` · `…/reject` · `…/cancel` → `200` mit der Anfrage.

Nach der letzten Zustimmung: `"status": "APPROVED", "approvals": 2, "needed": 2` – die Änderung ist schon ausgeführt.

| Status | message |
|---|---|
| 409 | Die Anfrage ist nicht mehr offen (abgelehnt, zurückgenommen, abgelaufen, angenommen) |
| 409 | Du hast schon abgestimmt |
| 403 | Nur wer die Anfrage gestellt hat, kann sie zurücknehmen (`cancel`) |

## 11. Mitglied entfernen / austreten (Modell B)

`DELETE /api/shared-accounts/{id}/members/{userId}`

- Admin entfernt ein anderes Mitglied (auch nur Eingeladene) → `200` mit dem Konto (wie Abschnitt 3).
- Eigene `userId` = selbst austreten → `204`.
- Der letzte Admin kann nicht gehen → `400`. Kein Admin und fremde `userId` → `403`.
- Bei Modell A → `409` (dort per Anfrage `LEAVE` / `REMOVE_MEMBER`).

## 12. Im Shop vom Gemeinschaftskonto zahlen

`POST /api/shop/purchases` hat das optionale Feld `accountId`:

```json
{ "productId": 1, "idempotencyKey": "…", "accountId": 245 }
```

Antwort `201` wie bisher, `newBalanceCents` = neuer Stand des **Gemeinschaftskontos**:

```json
{ "bookingId": 289, "newBalanceCents": 5500, "subscriptionId": null }
```

Ohne `accountId` → wie bisher vom Girokonto mit Karte. Vom Gemeinschaftskonto: ohne Kartenprüfung,
`RESTRICTED` nur bis zum Tageslimit (`400` „Dein Tageslimit … ist überschritten“), kein Mitglied → `403`,
**Abos nur vom Girokonto** → `400` „Abos nur vom Girokonto“.
