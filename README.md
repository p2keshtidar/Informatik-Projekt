   # PHD Kontor

[![CI](https://github.com/p2keshtidar/Informatik-Projekt/actions/workflows/ci.yml/badge.svg?branch=develop)](https://github.com/p2keshtidar/Informatik-Projekt/actions/workflows/ci.yml)

PR nur mit grünem CI.

**Smartphone-Konto** – Informatik-Projekt an der Frankfurt University of Applied Sciences (FRA-UAS).

### Tech Stack
* **Backend:** Spring Boot (Java 21) + PostgreSQL
* **App (Frontend):** Flutter
* **Infrastruktur:** Docker, Mailpit

---

## Starten (Entwicklung)

### 1. Datenbank und Mailserver
Starte die Container für die Datenbank und den Mailserver:
```bash
docker compose up -d db mailpit
```
> **Hinweis:** Alle E-Mails (z. B. Bestätigungscodes) landen in Mailpit und nicht in deinem echten Postfach. 
> Mailpit öffnen: [http://localhost:8025](http://localhost:8025)

### 2. Backend
Starte das Spring Boot Backend:
```bash
cd backend
./gradlew bootRun
```

### 3. App
Lade die Abhängigkeiten und starte die Flutter-App im Browser:
```bash
cd app
flutter pub get
flutter run -d chrome
```

### 4. App auf Android oder iOS starten
Das Backend (Schritt 1 + 2) muss laufen. Geräte anzeigen: `flutter devices`.

| Wo | Befehl | Server-Adresse |
|:---|:---|:---|
| Android-Emulator (Android Studio → Device Manager) | `flutter run -d emulator-5554` | automatisch `http://10.0.2.2:8080` |
| iOS-Simulator (nur auf dem Mac, Xcode) | `open -a Simulator` dann `flutter run -d iPhone` | automatisch `http://localhost:8080` |
| echtes Handy im selben WLAN (USB-Debugging an) | `flutter run -d <gerät> --dart-define=API_URL=http://<IP-des-PCs>:8080` | IP vom PC: `ip a` (Linux), `ipconfig` (Windows), `ipconfig getifaddr en0` (Mac) |

> Die CI baut bei jedem PR zusätzlich eine Android-APK (zum Herunterladen unter *Actions → Artifacts*) und die iOS-App für den Simulator.
> Meldet Flutter lokal „Android Gradle Plugin version … is lower than Flutter's minimum“: mit `--android-skip-build-dependency-validation` starten.

---

## Prototyp (nur Aufbau, ohne Funktion)

Der Prototyp zeigt alle geplanten Bereiche der App als visuelles Schema. Er benötigt weder einen aktiven Server noch echte Daten:

```bash
cd app
flutter run -d chrome -t lib/prototype/main_prototype.dart
```

---

## Schnittstellen (API)

| Methode | Pfad | Beschreibung |
|:---|:---|:---|
| **GET** | `/api/status` | Serverstatus und Anzahl der Nutzer |
| **POST** | `/api/auth/register` | Registrierung, versendet Code per Mail (202) |
| **POST** | `/api/auth/verify-email` | Code bestätigen, legt Girokonto mit IBAN an |
| **POST** | `/api/auth/resend-code` | Bestätigungscode erneut versenden |
| **POST** | `/api/auth/login` | Anmeldung: ohne Code → 428 + Mail, mit Code → angemeldet |
| **POST** | `/api/auth/password/forgot` | Code zum Zurücksetzen des Passworts versenden |
| **POST** | `/api/auth/password/reset` | Neues Passwort mit Bestätigungscode festlegen |
| **GET** | `/api/users/{id}/accounts` | Konten und aktuelle Kontostände abrufen |

---

## Dokumentation

Weitere Informationen zum Projekt und zur Architektur findest du hier:

- 📄 [Anforderungen](docs/anforderungen.md)
- 🗄️ [Datenbankmodell](docs/datenbankmodell.md) (inkl. ER-Diagramm)
- 🧮 [Buchungslogik](docs/buchungslogik.md)