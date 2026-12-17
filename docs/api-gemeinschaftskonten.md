# API: Gemeinschaftskonten (§3.3)

Backend: Devon (GK1, in main seit PR #34) · App: David (GK3).
Alle Endpunkte brauchen `Authorization: Bearer <accessToken>`. Ohne Token → `401`.
Beträge in **Cent**, Fehlerformat wie in `api-buchungen.md`.

| Modell | Rollen | Wer darf was |
|---|---|---|
| **A** – alle gleichberechtigt | alle `CO_OWNER` | jeder: einzahlen, überweisen. Einladen und Auflösen: allein ja – **ab 2 Mitinhabern `409`** (Zustimmung aller kommt mit GK2) |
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

**Kommt mit GK2 (Block 2):** Zustimmungs-Anfragen bei Modell A (`/{id}/requests`, approve/reject/cancel), Austritt,
Admin entfernt Mitglied, Kauf im Shop vom Gemeinschaftskonto. Devon ergänzt dann diese Datei.
