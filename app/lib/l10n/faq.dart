import 'strings.dart';

// §6 Statischer FAQ-Bereich (FQ1): feste Fragen und Antworten, Deutsch + Englisch.
// Die Zahlen (Limits, Sperrzeit, …) entsprechen dem Backend (application.yml, Flyway).
class FaqEntry {
  final String question;
  final String answer;

  const FaqEntry(this.question, this.answer);
}

class FaqSection {
  final String title;
  final List<FaqEntry> entries;

  const FaqSection(this.title, this.entries);
}

List<FaqSection> faqSections(S s) => s.en ? _en : _de;

const _de = [
  FaqSection('Allgemein', [
    FaqEntry('Ist das echtes Geld?',
        'Nein. PHD Kontor ist eine Banking-Simulation mit Spielgeld. Jedes neue Girokonto bekommt einmalig 10.000,00 € Startguthaben. Überweisungen gehen nur an andere registrierte Nutzer der App.'),
    FaqEntry('Wie bekomme ich mehr Geld auf mein Konto?',
        'Im Profil unter „Monatliches Gehalt“ einen Betrag eintragen. Er wird bei jedem Monatslauf auf dem Girokonto gutgeschrieben. Außerdem können dir andere Nutzer Geld überweisen.'),
    FaqEntry('Was passiert beim Monatslauf?',
        'Der Administrator spult die Simulationszeit um einen Monat vor. Dann werden Gehalt, Sparraten, Kreditraten und Abos gebucht, die Fondskurse neu berechnet und die Kontoauszüge erstellt.'),
  ]),
  FaqSection('Anmeldung & Sicherheit', [
    FaqEntry('Wo finde ich den Anmelde-Code?',
        'Nach dem Passwort schickt die App einen 6-stelligen Code an deine E-Mail-Adresse. Er gilt 10 Minuten.'),
    FaqEntry('Warum ist meine Anmeldung gesperrt?',
        'Nach 5 falschen Versuchen (Passwort oder Code) ist die Anmeldung für 5 Minuten gesperrt. Du bekommst dazu eine Benachrichtigung. Warst du das nicht, ändere danach dein Passwort.'),
    FaqEntry('Wie ändere ich Passwort oder E-Mail?',
        'Im Profil: „Passwort ändern“ bzw. auf die E-Mail-Adresse tippen. Eine neue E-Mail-Adresse musst du mit einem Code bestätigen.'),
  ]),
  FaqSection('Überweisungen & Umsätze', [
    FaqEntry('An wen kann ich überweisen?',
        'An jeden registrierten Nutzer – per E-Mail-Adresse, Telefonnummer oder PHD-Kontor-IBAN. Häufige Empfänger kannst du im Adressbuch speichern.'),
    FaqEntry('Gibt es ein Limit?',
        'Ja, pro Tag höchstens 5.000,00 € an Überweisungen. Außerdem muss genug Guthaben da sein.'),
    FaqEntry('Wie bekomme ich einen Beleg oder Kontoauszug?',
        'In den Details einer Buchung gibt es den Beleg als PDF. Monatliche Kontoauszüge (PDF) und alle Umsätze als CSV findest du auf der Startseite unter „Kontoauszüge“.'),
  ]),
  FaqSection('Karte & Shop', [
    FaqEntry('Wie sperre ich meine Karte?',
        'Unter „Karte“ auf „Karte sperren (Notfall)“ tippen. Die Sperre wirkt sofort; mit „Karte entsperren“ hebst du sie wieder auf.'),
    FaqEntry('Welches Kartenlimit gibt es?',
        'Standard sind 1.000,00 € pro Tag. Du kannst es unter „Karte“ zwischen 0 und 2.000,00 € einstellen.'),
    FaqEntry('Wie kündige ich ein Abo?',
        'Im Shop den Händler (z. B. Netflix) öffnen und dort das laufende Abo kündigen. Danach wird nichts mehr abgebucht.'),
  ]),
  FaqSection('Sparen, Kredit & Gemeinschaftskonten', [
    FaqEntry('Wie funktionieren Sparpläne?',
        'Du wählst eine monatliche Rate und eine Strategie (Vorsichtig, Ausgewogen, Mutig). Die Rate wird bei jedem Monatslauf vom Girokonto eingezogen und auf Sparguthaben und Musterdepot verteilt.'),
    FaqEntry('Wie viel Kredit bekomme ich?',
        'Zwischen 500 € und 100.000 €. Die Monatsrate darf höchstens 50 % von dem sein, was nach Fixkosten, Sparraten und Kreditraten frei bleibt. Das prüft der Kreditrechner.'),
    FaqEntry('Was ist der Unterschied zwischen Modell A und B?',
        'Modell A: alle sind gleichberechtigte Mitinhaber, größere Änderungen brauchen Zustimmung. Modell B: Admins verwalten das Konto, eingeschränkte Mitglieder haben ein Tageslimit.'),
  ]),
  FaqSection('Konto löschen', [
    FaqEntry('Wie lösche ich mein Konto?',
        'Im Profil unter „Konto löschen“. Vorher müssen alle Kredite getilgt sein und du musst alle Gemeinschaftskonten verlassen haben. Das Löschen kann nicht rückgängig gemacht werden.'),
  ]),
];

const _en = [
  FaqSection('General', [
    FaqEntry('Is this real money?',
        'No. PHD Kontor is a banking simulation with play money. Every new current account receives a one-time starting balance of €10,000.00. Transfers only go to other registered users of the app.'),
    FaqEntry('How do I get more money into my account?',
        'Enter an amount under “Monthly salary” in your profile. It is credited to your current account in every monthly run. Other users can also transfer money to you.'),
    FaqEntry('What happens in the monthly run?',
        'The administrator fast-forwards the simulation time by one month. Salary, savings rates, loan rates and subscriptions are booked, fund prices are recalculated and statements are created.'),
  ]),
  FaqSection('Login & security', [
    FaqEntry('Where do I find the login code?',
        'After your password the app sends a 6-digit code to your email address. It is valid for 10 minutes.'),
    FaqEntry('Why is my login locked?',
        'After 5 wrong attempts (password or code) the login is locked for 5 minutes. You receive a notification about it. If it was not you, change your password afterwards.'),
    FaqEntry('How do I change my password or email?',
        'In your profile: “Change password” or tap your email address. A new email address must be confirmed with a code.'),
  ]),
  FaqSection('Transfers & transactions', [
    FaqEntry('Who can I transfer money to?',
        'To any registered user – by email address, phone number or PHD Kontor IBAN. You can save frequent recipients in the address book.'),
    FaqEntry('Is there a limit?',
        'Yes, at most €5,000.00 in transfers per day. There must also be enough balance.'),
    FaqEntry('How do I get a receipt or statement?',
        'The details of a transaction contain the receipt as PDF. Monthly statements (PDF) and all transactions as CSV are on the home screen under “Statements”.'),
  ]),
  FaqSection('Card & shop', [
    FaqEntry('How do I lock my card?',
        'Under “Card”, tap “Lock card (emergency)”. The lock works immediately; “Unlock card” removes it again.'),
    FaqEntry('What is the card limit?',
        'The default is €1,000.00 per day. You can set it between 0 and €2,000.00 under “Card”.'),
    FaqEntry('How do I cancel a subscription?',
        'Open the merchant (e.g. Netflix) in the shop and cancel the running subscription there. Nothing will be debited afterwards.'),
  ]),
  FaqSection('Savings, loans & shared accounts', [
    FaqEntry('How do savings plans work?',
        'You choose a monthly rate and a strategy (Vorsichtig = cautious, Ausgewogen = balanced, Mutig = bold). The rate is collected from your current account in every monthly run and split between savings and the model portfolio.'),
    FaqEntry('How much credit can I get?',
        'Between €500 and €100,000. The monthly rate may be at most 50% of what is left after fixed costs, savings rates and loan rates. The loan calculator checks this.'),
    FaqEntry('What is the difference between model A and B?',
        'Model A: everyone is an equal co-owner, bigger changes need approval. Model B: admins manage the account, restricted members have a daily limit.'),
  ]),
  FaqSection('Delete account', [
    FaqEntry('How do I delete my account?',
        'In your profile under “Delete account”. All loans must be paid off and you must have left all shared accounts first. Deleting cannot be undone.'),
  ]),
];