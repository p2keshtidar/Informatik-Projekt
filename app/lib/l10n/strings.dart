import 'package:flutter/widgets.dart';

import 'language.dart';

// Alle Texte der App auf Deutsch und Englisch.
// Benutzen: final s = S.of(context);  Text(s.navStart)
// Neuer Text: eine Zeile  String get xyz => _t('Deutsch', 'English');  im passenden Block.
class S {
  final bool en;

  const S._(this.en);

  // Ohne LanguageScope (z. B. in Widget-Tests) ist die App deutsch
  static S of(BuildContext context) {
    final scope = context.dependOnInheritedWidgetOfExactType<LanguageScope>();
    return S._(scope?.notifier?.value.languageCode == 'en');
  }

  String _t(String de, String english) => en ? english : de;

  // ---------- Allgemein
  String get cancel => _t('Abbrechen', 'Cancel');
  String get save => _t('Speichern', 'Save');
  String get language => _t('Sprache', 'Language');
  String get design => _t('Design', 'Design');
  String get themeLight => _t('Hell', 'Light');
  String get themeDark => _t('Dunkel', 'Dark');
  String get themeSystem => _t('Wie das Gerät', 'Like the device');
  String copyTooltip(String label) => _t('$label kopieren', 'Copy $label');
  String copied(String label) => _t('$label kopiert', '$label copied');

  // ---------- Login (login_screen.dart)
  String get password => _t('Passwort', 'Password');
  String get enterEmail => _t('E-Mail eingeben', 'Enter your email');
  String get enterPassword => _t('Passwort eingeben', 'Enter your password');
  String get login => _t('Anmelden', 'Log in');
  String get confirmCode => _t('Code bestätigen', 'Confirm code');
  String get pleaseWait => _t('Bitte warten …', 'Please wait …');
  String get back => _t('Zurück', 'Back');
  String get forgotPassword => _t('Passwort vergessen?', 'Forgot password?');
  String get noAccountRegister => _t('Noch kein Konto? Registrieren', 'No account yet? Register');
  String get codeFromEmail => _t('Code aus der E-Mail', 'Code from the email');
  String get enterSixDigits => _t('6 Ziffern eingeben', 'Enter 6 digits');

  // ---------- Navigation (home_shell.dart)
  String get navStart => _t('Start', 'Home');
  String get navBookings => _t('Umsätze', 'Transactions');
  String get navTransfer => _t('Überweisen', 'Transfer');
  String get navProfile => _t('Profil', 'Profile');

  // ---------- Dashboard (accounts_screen.dart)
  String get myAccounts => _t('Meine Konten', 'My accounts');
  String hello(String name) => _t('Hallo $name', 'Hello $name');
  String get refresh => _t('Aktualisieren', 'Refresh');
  String get notifications => _t('Benachrichtigungen', 'Notifications');
  String get savingsPlans => _t('Sparpläne', 'Savings plans');
  String get latestBookings => _t('Letzte 5 Buchungen', 'Last 5 transactions');
  String get totalAssets => _t('Gesamtvermögen', 'Total assets');
  String get noBookings => _t('Noch keine Buchungen', 'No transactions yet');

  // ---------- Karte (KC1a, card_screen.dart)
  String get card => _t('Karte', 'Card');
  String get cardActive => _t('Aktiv', 'Active');
  String get cardLocked => _t('Gesperrt', 'Locked');
  String get validUntil => _t('Gültig bis', 'Valid until');
  String get cardDailyLimit => _t('Tageslimit', 'Daily limit');
  String get lockCard => _t('Karte sperren (Notfall)', 'Lock card (emergency)');
  String get unlockCard => _t('Karte entsperren', 'Unlock card');
  String get cardLockedInfo =>
      _t('Karte gesperrt – Zahlungen werden abgelehnt', 'Card locked – payments will be declined');
  String get cardUnlockedInfo => _t('Karte wieder aktiv', 'Card active again');
  String get changeLimit => _t('Tageslimit ändern', 'Change daily limit');
  String get limitHint => _t('0 bis 2.000 €', '€0 to €2,000');
  String get limitSaved => _t('Tageslimit gespeichert', 'Daily limit saved');
  String get orderPhysical => _t('Physische Karte bestellen', 'Order physical card');
  String get orderPhysicalHint => _t('Kostet einmalig 10,00 € (wird vom Girokonto abgebucht).',
      'One-off fee of €10.00 (charged to your current account).');
  String get order => _t('Bestellen', 'Order');
  String get orderDone => _t('Bestellung abgeschlossen', 'Order completed');
  String physicalOrderedOn(String date) =>
      _t('Physische Karte bestellt am $date', 'Physical card ordered on $date');
  String get noNfc =>
      _t('Kontaktlos (NFC) gibt es in der Simulation nicht.', 'Contactless (NFC) is not part of the simulation.');

  // ---------- Kredit (loan_screen.dart)
  String get loans => _t('Kredite', 'Loans');
  String get newLoan => _t('Neuer Kredit', 'New loan');
  String get noLoans => _t('Noch kein Kredit', 'No loan yet');
  String get purposeCar => _t('Auto', 'Car');
  String get purposeHome => _t('Wohnen', 'Home');
  String get purposeOther => _t('Sonstiges', 'Other');
  String get loanAmount => _t('Kreditsumme', 'Loan amount');
  String get termMonths => _t('Laufzeit in Monaten (6–120)', 'Term in months (6–120)');
  String get fixedExpenses => _t('Fixausgaben im Monat (z. B. Miete)', 'Fixed expenses per month (e.g. rent)');
  String get otherObligations => _t('Sonstige Verpflichtungen im Monat', 'Other obligations per month');
  String get calculate => _t('Angebot berechnen', 'Calculate offer');
  String get income => _t('Einnahmen (Gehalt)', 'Income (salary)');
  String get savingsRates => _t('Sparraten', 'Savings rates');
  String get loanRates => _t('Bestehende Kreditraten', 'Existing loan rates');
  String get freeAmount => _t('Frei verfügbar', 'Freely available');
  String get maxRate => _t('Max. Rate (50 %)', 'Max. rate (50 %)');
  String get monthlyRate => _t('Monatsrate', 'Monthly rate');
  String get interestRate => _t('Zinssatz', 'Interest rate');
  String get totalInterest => _t('Zinsen gesamt', 'Total interest');
  String get affordable => _t('Tragbar', 'Affordable');
  String get notAffordable => _t('Nicht tragbar', 'Not affordable');
  String get contractLoan => _t('Kredit abschließen', 'Take out loan');
  String get loanPaidOut => _t('Kredit ausgezahlt – das Geld ist auf dem Girokonto', 'Loan paid out – the money is in your current account');
  String get remainingDebt => _t('Restschuld', 'Remaining debt');
  String get nextDue => _t('nächste Rate', 'next instalment');
  String get paidOff => _t('Komplett getilgt', 'Fully paid off');
  String get repaymentPlan => _t('Tilgungsplan', 'Repayment plan');
  String installmentsPaid(int paid, int total) => _t('$paid von $total Raten bezahlt', '$paid of $total instalments paid');
  String get principal => _t('Tilgung', 'Principal');
  String get interest => _t('Zinsen', 'Interest');

  // ---------- Finanzanalyse (FA1a, finance_screen.dart)
  String get financeAnalysis => _t('Finanzanalyse', 'Financial analysis');
  String get financeSubtitle => _t('Wohin geht dein Geld?', 'Where does your money go?');
  String get faIncome => _t('Einnahmen', 'Income');
  String get expenses => _t('Ausgaben', 'Expenses');
  String get freeAmountHint => _t('Gehalt minus feste Ausgaben', 'Salary minus fixed costs');
  String get savingsQuote => _t('Sparquote', 'Savings rate');
  String get preliminary => _t('vorläufig', 'preliminary');
  String get expensesByCategory => _t('Ausgaben nach Kategorie', 'Expenses by category');
  String get noExpenses => _t('Keine Ausgaben in diesem Monat', 'No expenses this month');
  String previousMonthShort(String amount) => _t('Vormonat $amount', 'Previous month $amount');
  String get fixedCostsTitle => _t('Feste Ausgaben im Monat', 'Fixed costs per month');
  String get ownFixedCosts => _t('Eigene Fixkosten', 'Own fixed costs');
  String get subscriptions => _t('Abos', 'Subscriptions');
  String get total => _t('Summe', 'Total');
  String get noFixedCosts => _t('Noch keine Fixkosten – z. B. Miete oder Handy', 'No fixed costs yet – e.g. rent or phone');
  String get addFixedCost => _t('Fixkosten hinzufügen', 'Add fixed cost');
  String get editFixedCost => _t('Fixkosten ändern', 'Edit fixed cost');
  String get amountPerMonth => _t('Betrag im Monat', 'Amount per month');
  String get fixedCostSaved => _t('Fixkosten gespeichert', 'Fixed cost saved');
  String get fixedCostDeleted => _t('Fixkosten gelöscht', 'Fixed cost deleted');
  String get suggestionsTitle => _t('Empfehlungen', 'Suggestions');
  String get createSavingsPlan => _t('Sparplan anlegen', 'Create savings plan');
  String get checkLoan => _t('Kredit prüfen', 'Check loan');
  String get openProfile => _t('Zum Profil', 'Open profile');
  String get noFinancialAdvice => _t(
      'Vereinfachte Modellrechnung mit Spielgeld – keine Finanzberatung.',
      'Simplified model with play money – not financial advice.');

  // ---------- Profil (profile_screen.dart)
  String get profile => _t('Profil', 'Profile');
  String get name => _t('Name', 'Name');
  String get phone => _t('Telefon', 'Phone');
  String get birthDate => _t('Geburtsdatum', 'Date of birth');
  String get email => _t('E-Mail', 'Email');
  String get salary => _t('Monatliches Gehalt', 'Monthly salary');
  String get changePassword => _t('Passwort ändern', 'Change password');
  String get logout => _t('Abmelden', 'Log out');
  String get editData => _t('Daten ändern', 'Edit details');
  String get firstName => _t('Vorname', 'First name');
  String get lastName => _t('Nachname', 'Last name');
  String get birthDateHint => _t('Geburtsdatum (TT.MM.JJJJ)', 'Date of birth (DD.MM.YYYY)');
  String get birthDateInvalid =>
      _t('Geburtsdatum bitte als TT.MM.JJJJ eingeben', 'Please enter the date of birth as DD.MM.YYYY');
  String get dataSaved => _t('Daten gespeichert', 'Details saved');
  String get newEmail => _t('Neue E-Mail', 'New email');
  String codeSentTo(String email) => _t('Code aus der Mail an $email', 'Code from the email to $email');
  String get sixDigitCode => _t('6-stelliger Code', '6-digit code');
  String get emailChanged => _t('E-Mail geändert', 'Email changed');
  String get currentPassword => _t('Aktuelles Passwort', 'Current password');
  String get newPassword => _t('Neues Passwort', 'New password');
  String get passwordChanged => _t('Passwort geändert', 'Password changed');
  String get salaryInEuro => _t('Monatliches Gehalt in Euro', 'Monthly salary in euros');
  String get salaryExample => _t('z. B. 2500', 'e.g. 2500');
  String get invalidAmount => _t('Bitte einen gültigen Betrag eingeben', 'Please enter a valid amount');
  String get salarySaved => _t('Gehalt gespeichert', 'Salary saved');

  // ---------- Admin: Simulationszeit (AD1, admin_screen.dart)
  String get adminSim => _t('Admin: Simulationszeit', 'Admin: simulation time');
  String get adminSimSubtitle =>
      _t('Monat vorspulen für Demos', 'Fast-forward a month for demos');
  String get simDate => _t('Simulationsdatum', 'Simulation date');
  String simOffset(int days) => _t('$days Tage vorgespult', '$days days fast-forwarded');
  String get advanceMonth => _t('Monat vorspulen', 'Fast-forward one month');
  String get advanceMonthQuestion => _t('Einen Monat vorspulen?', 'Fast-forward one month?');
  String get advanceMonthText => _t(
      'Für alle Nutzer: Gehalt, Sparraten, Kreditraten und Abos werden gebucht, Fondskurse neu berechnet und Kontoauszüge erstellt. Das kann nicht rückgängig gemacht werden.',
      'For all users: salary, savings rates, loan rates and subscriptions are booked, fund prices recalculated and statements created. This cannot be undone.');
  String get advance => _t('Vorspulen', 'Fast-forward');
  String advancedTo(String date) => _t('Neues Datum: $date', 'New date: $date');
  String get runJobs => _t('Fehlende Läufe nachholen', 'Run missing jobs');
  String get runJobsHint =>
      _t('Nur nötig, wenn ein Lauf abgebrochen ist', 'Only needed if a run was interrupted');
  String get noJobsDue =>
      _t('Alle Läufe für heute sind schon erledigt', 'All jobs for today are already done');
  String get lastRun => _t('Zuletzt gelaufen', 'Last run');
  String jobName(String job) => switch (job) {
        'SALARY' => _t('Gehalt gutgeschrieben', 'Salary credited'),
        'SAVINGS_RATE' => _t('Sparraten eingezogen', 'Savings rates collected'),
        'LOAN_RATE' => _t('Kreditraten abgebucht', 'Loan rates debited'),
        'SUBSCRIPTION' => _t('Abos abgebucht', 'Subscriptions debited'),
        'FUND_PRICE' => _t('Fondskurse neu berechnet', 'Fund prices recalculated'),
        'STATEMENT' => _t('Kontoauszüge erstellt', 'Statements created'),
        _ => job,
      };

  // ---------- Konto löschen (LO2, delete_account_screen.dart)
  String get deleteAccount => _t('Konto löschen', 'Delete account');
  String get deleteNotPossible =>
      _t('Löschen ist noch nicht möglich. Bitte zuerst:', 'Deleting is not possible yet. Please first:');
  String get deleteInfo => _t(
      'Dein Konto wird geschlossen und deine Daten werden anonymisiert. Buchungen bleiben für die Buchführung erhalten, '
          'bei anderen steht dann „Gelöschter Nutzer“. Das kann nicht rückgängig gemacht werden.',
      'Your account will be closed and your data anonymised. Bookings are kept for accounting; '
          'others will see “Deleted user”. This cannot be undone.');
  String get confirmWithPassword => _t('Zur Bestätigung dein Passwort', 'Your password to confirm');
  String get deleteForever => _t('Konto endgültig löschen', 'Delete account permanently');
  String get deleteReallyTitle => _t('Wirklich löschen?', 'Really delete?');
  String get deleteReallyText => _t('Das kann nicht rückgängig gemacht werden.', 'This cannot be undone.');
  String get delete => _t('Löschen', 'Delete');
  String get accountDeleted => _t('Dein Konto wurde gelöscht.', 'Your account has been deleted.');
  String get passwordMissing => _t('Bitte Passwort eingeben', 'Please enter your password');
  // ---------- Hilfe & Kontakt (FQ1, help_screen.dart, contact_screen.dart) – Inhalte der FAQ: faq.dart
  String get help => _t('Hilfe & Kontakt', 'Help & contact');
  String get helpSubtitle => _t('Häufige Fragen, Kontaktformular', 'FAQ, contact form');
  String get faqSearch => _t('In den Fragen suchen', 'Search the questions');
  String get faqNoResult => _t('Keine passende Frage gefunden', 'No matching question found');
  String get contactTitle => _t('Kontaktformular', 'Contact form');
  String get contactIntro => _t('Frage nicht dabei? Schreib uns.', 'Question not listed? Write to us.');
  String get contactSimulation => _t(
      'Simulation: Das Formular wird nicht verschickt und nicht gespeichert. Es antwortet niemand.',
      'Simulation: the form is not sent or stored. Nobody will reply.');
  String get contactRecipient => _t('An', 'To');
  String get contactTopic => _t('Thema', 'Topic');
  String get contactSubject => _t('Betreff', 'Subject');
  String get contactMessage => _t('Nachricht', 'Message');
  String get contactSend => _t('Absenden', 'Send');
  String get contactSubjectMissing => _t('Bitte einen Betreff eingeben', 'Please enter a subject');
  String get contactMessageShort =>
      _t('Bitte mindestens 10 Zeichen schreiben', 'Please write at least 10 characters');
  String get contactSentTitle => _t('Anfrage eingegangen', 'Request received');
  String contactSentText(String recipient, String ticket) => _t(
      'Deine Anfrage an $recipient ist eingegangen. Vorgangsnummer: $ticket',
      'Your request to $recipient has been received. Reference number: $ticket');
  String get contactSentNote => _t(
      'Dies ist eine simulierte Eingangsbestätigung – es wurde nichts verschickt oder gespeichert.',
      'This is a simulated confirmation – nothing was sent or stored.');
  String get contactNew => _t('Neue Anfrage', 'New request');
  String get done => _t('Fertig', 'Done');
  String contactRecipientName(String id) => switch (id) {
        'SERVICE' => _t('PHD Kontor Kundenservice', 'PHD Kontor customer service'),
        'NORDMAIN' => _t('Nordmain Bank (fiktive Partnerbank)', 'Nordmain Bank (fictional partner bank)'),
        'TAUNUS' => _t('Taunus Kreditbank (fiktive Partnerbank)', 'Taunus Kreditbank (fictional partner bank)'),
        _ => id,
      };
  String contactTopicName(String id) => switch (id) {
        'ACCOUNT' => _t('Konto & Überweisungen', 'Account & transfers'),
        'CARD' => _t('Karte', 'Card'),
        'LOAN' => _t('Kredit & Sparen', 'Loans & savings'),
        'SHARED' => _t('Gemeinschaftskonto', 'Shared account'),
        'OTHER' => _t('Sonstiges', 'Other'),
        _ => id,
      };

  // ---------- Umsätze-Filter (UM1)
  String get filter => _t('Filter', 'Filter');
  String get period => _t('Zeitraum', 'Period');
  String get choosePeriod => _t('Zeitraum wählen', 'Choose period');
  String get amountFrom => _t('Betrag ab (€)', 'Amount from (€)');
  String get amountTo => _t('Betrag bis (€)', 'Amount to (€)');
  String get apply => _t('Anwenden', 'Apply');
  String get reset => _t('Zurücksetzen', 'Reset');
  String fromAmount(String a) => _t('ab $a', 'from $a');
  String toAmount(String a) => _t('bis $a', 'up to $a');

  // ---------- Adressbuch + Beleg (AB1a, contacts_screen.dart)
  String get contacts => _t('Adressbuch', 'Address book');
  String get noContacts => _t('Noch keine Empfänger gespeichert', 'No saved recipients yet');
  String get addContact => _t('Empfänger hinzufügen', 'Add recipient');
  String get nicknameOptional => _t('Spitzname (optional)', 'Nickname (optional)');
  String get add => _t('Hinzufügen', 'Add');
  String get contactAdded => _t('Empfänger gespeichert', 'Recipient saved');
  String get contactDeleted => _t('Empfänger gelöscht', 'Recipient deleted');
  String deleteContactQuestion(String name) => _t('„$name“ aus dem Adressbuch löschen?', 'Delete “$name” from the address book?');
  String get saveRecipient => _t('Empfänger im Adressbuch speichern', 'Save recipient in address book');
  String get receiptPdf => _t('Beleg als PDF', 'Receipt as PDF');

  // ---------- Kontoauszüge + CSV (AU1a, statements_screen.dart)
  String get statements => _t('Kontoauszüge', 'Statements');
  String get statementsSubtitle => _t('Monatlich als PDF, Umsätze als CSV', 'Monthly as PDF, transactions as CSV');
  String get statementAccount => _t('Konto', 'Account');
  String get noStatements => _t('Noch keine Kontoauszüge', 'No statements yet');
  String get provisional => _t('vorläufig', 'provisional');
  String get provisionalHint => _t('Laufender Monat – Stand heute', 'Current month – as of today');
  String get exportCsvAll => _t('Alle Umsätze als CSV (für Excel)', 'All transactions as CSV (for Excel)');
  String get exportCsvFiltered => _t('Umsätze als CSV (aktuelle Filter)', 'Transactions as CSV (current filters)');
  String get statementInfo => _t(
      'Jeden Monat gibt es einen Kontoauszug mit Anfangs- und Endsaldo und allen Buchungen.',
      'Every month there is a statement with opening and closing balance and all transactions.');
  String monthName(int year, int month) {
    const de = ['Januar', 'Februar', 'März', 'April', 'Mai', 'Juni',
      'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember'];
    const enNames = ['January', 'February', 'March', 'April', 'May', 'June',
      'July', 'August', 'September', 'October', 'November', 'December'];
    return '${(en ? enNames : de)[month - 1]} $year';
  }

  // ---------- Kategorien (KA1a, categories_screen.dart)
  String get categories => _t('Kategorien', 'Categories');
  String get standardCategories => _t('Standardkategorien', 'Default categories');
  String get ownCategories => _t('Eigene Kategorien', 'Own categories');
  String get noOwnCategories => _t('Noch keine eigenen Kategorien', 'No own categories yet');
  String get newCategory => _t('Neue Kategorie', 'New category');
  String get categoryName => _t('Name der Kategorie', 'Category name');
  String get categoryAdded => _t('Kategorie angelegt', 'Category created');
  String get chooseCategory => _t('Kategorie wählen', 'Choose category');
  String get category => _t('Kategorie', 'Category');
  String get changeCategory => _t('Kategorie ändern', 'Change category');
  String get categoryChanged => _t('Kategorie geändert', 'Category changed');

  // ---------- Gemeinschaftskonten (GK3)
  String get sharedAccounts => _t('Gemeinschaftskonten', 'Shared accounts');
  String get newSharedAccount => _t('Neues Gemeinschaftskonto', 'New shared account');
  String get modelA => _t('A – alle gleichberechtigt', 'A – everyone equal');
  String get modelB => _t('B – Admin + Eingeschränkte', 'B – admin + restricted');
  String get invitations => _t('Einladungen', 'Invitations');
  String get invited => _t('Eingeladen', 'Invited');
  String get accept => _t('Annehmen', 'Accept');
  String get decline => _t('Ablehnen', 'Decline');
  String get create => _t('Anlegen', 'Create');
  String get members => _t('Mitglieder', 'Members');
  String get deposit => _t('Einzahlen', 'Deposit');
  String get amountInEuro => _t('Betrag (€)', 'Amount (€)');
  String get invite => _t('Einladen', 'Invite');
  String get closeAccount => _t('Auflösen', 'Close');
  String get transactions => _t('Umsätze', 'Transactions');
  String get recipientHint => _t('IBAN, E-Mail oder Telefon', 'IBAN, email or phone');
  String get dailyLimit => _t('Tageslimit (€)', 'Daily limit (€)');
  String get emptyMeansAdmin => _t('Leer lassen = Admin ohne Limit', 'Leave empty = admin without limit');
  String get restricted => _t('Eingeschränkt', 'Restricted');
  String get noSharedAccounts => _t('Noch keine Gemeinschaftskonten', 'No shared accounts yet');
  String limitPerDay(String a) => _t('Limit $a pro Tag', 'Limit $a per day');
  String roleName(String role) => switch (role) {
        'ADMIN' => 'Admin',
        'RESTRICTED' => restricted,
        _ => _t('Mitinhaber', 'Co-owner'),
      };
}
