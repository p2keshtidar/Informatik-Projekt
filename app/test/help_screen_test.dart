import 'dart:convert';
import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/l10n/faq.dart';
import 'package:girokonto_app/l10n/language.dart';
import 'package:girokonto_app/l10n/strings.dart';
import 'package:girokonto_app/screens/contact_screen.dart';
import 'package:girokonto_app/screens/help_screen.dart';
import 'package:girokonto_app/screens/profile_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

// FQ1 (§6): statischer FAQ-Bereich + simuliertes Kontaktformular (ohne Server)
void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
    Language.notifier.value = const Locale('de');
  });

  Future<void> open(WidgetTester tester, Widget screen) async {
    await tester.pumpWidget(MaterialApp(home: screen));
    await tester.pumpAndSettle();
  }

  Future<void> tapKey(WidgetTester tester, Key key) async {
    await tester.scrollUntilVisible(find.byKey(key), 100, scrollable: find.byType(Scrollable).first);
    await tester.ensureVisible(find.byKey(key));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(key));
    await tester.pumpAndSettle();
  }

  testWidgets('Profil: Hilfe-Knopf oben öffnet die FAQ', (tester) async {
    final requests = <String>[];
    final api = ApiClient(client: MockClient((req) async {
      requests.add(req.url.path);
      return http.Response.bytes(
          utf8.encode(jsonEncode({
            'id': 1,
            'email': 'anna@test.de',
            'firstName': 'Anna',
            'lastName': 'Muster',
            'phone': '015112345678',
            'birthDate': '2000-05-17',
            'role': 'USER',
            'emailVerified': true,
            'monthlySalaryCents': 0,
          })),
          200,
          headers: {'content-type': 'application/json'});
    }));
    await open(tester, ProfileScreen(api: api));

    await tester.tap(find.byKey(const Key('help')));
    await tester.pumpAndSettle();

    expect(find.byType(HelpScreen), findsOneWidget);
    expect(find.text('Allgemein'), findsOneWidget);
    expect(requests, ['/api/users/me']); // die Hilfe selbst fragt den Server nicht
  });

  testWidgets('FAQ: Frage antippen zeigt die Antwort', (tester) async {
    await open(tester, const HelpScreen());

    expect(find.text('Ist das echtes Geld?'), findsOneWidget);
    expect(find.textContaining('10.000,00 € Startguthaben'), findsNothing); // zugeklappt

    await tester.tap(find.text('Ist das echtes Geld?'));
    await tester.pumpAndSettle();

    expect(find.textContaining('10.000,00 € Startguthaben'), findsOneWidget);
  });

  testWidgets('FAQ: Suche filtert und klappt Treffer auf, nichts gefunden → Hinweis', (tester) async {
    await open(tester, const HelpScreen());

    await tester.enterText(find.byKey(const Key('faqSearch')), 'gesperrt');
    await tester.pumpAndSettle();

    expect(find.text('Warum ist meine Anmeldung gesperrt?'), findsOneWidget);
    expect(find.textContaining('5 Minuten gesperrt'), findsOneWidget); // gleich aufgeklappt
    expect(find.text('Ist das echtes Geld?'), findsNothing);

    await tester.enterText(find.byKey(const Key('faqSearch')), 'Bitcoin');
    await tester.pumpAndSettle();
    expect(find.text('Keine passende Frage gefunden'), findsOneWidget);
  });

  testWidgets('FAQ → Kontaktformular', (tester) async {
    await open(tester, const HelpScreen());

    await tapKey(tester, const Key('openContact'));

    expect(find.byType(ContactScreen), findsOneWidget);
    expect(find.textContaining('Simulation'), findsOneWidget);
  });

  testWidgets('Kontakt: leer absenden zeigt Fehler, keine Bestätigung', (tester) async {
    await open(tester, const ContactScreen());

    await tapKey(tester, const Key('contactSend'));

    expect(find.text('Bitte einen Betreff eingeben'), findsOneWidget);
    expect(find.text('Bitte mindestens 10 Zeichen schreiben'), findsOneWidget);
    expect(find.text('Anfrage eingegangen'), findsNothing);
  });

  testWidgets('Kontakt: absenden zeigt simulierte Bestätigung mit Vorgangsnummer', (tester) async {
    await open(tester, ContactScreen(random: Random(1)));

    await tester.tap(find.byKey(const Key('contactRecipient')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Nordmain Bank (fiktive Partnerbank)').last);
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('contactSubject')), 'Kartenlimit');
    await tester.enterText(find.byKey(const Key('contactMessage')), 'Wie erhöhe ich mein Kartenlimit?');
    await tapKey(tester, const Key('contactSend'));

    expect(find.text('Anfrage eingegangen'), findsOneWidget);
    final text = tester.widget<Text>(find.byKey(const Key('contactSent'))).data!;
    expect(text, contains('Nordmain Bank (fiktive Partnerbank)'));
    expect(RegExp(r'SIM-\d{6}$').hasMatch(text), isTrue, reason: text);
    expect(find.textContaining('nichts verschickt oder gespeichert'), findsOneWidget);

    // neue Anfrage → leeres Formular
    await tapKey(tester, const Key('contactNew'));
    expect(find.text('Anfrage eingegangen'), findsNothing);
    expect(tester.widget<TextFormField>(find.byKey(const Key('contactSubject'))).controller!.text, '');
  });

  testWidgets('Kontakt: Fertig schließt das Formular', (tester) async {
    await tester.pumpWidget(MaterialApp(
      home: Builder(
        builder: (context) => Scaffold(
          body: TextButton(
            onPressed: () =>
                Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ContactScreen())),
            child: const Text('öffnen'),
          ),
        ),
      ),
    ));
    await tester.tap(find.text('öffnen'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('contactSubject')), 'Frage');
    await tester.enterText(find.byKey(const Key('contactMessage')), 'Eine ausführliche Frage.');
    await tapKey(tester, const Key('contactSend'));

    await tapKey(tester, const Key('contactDone'));

    expect(find.byType(ContactScreen), findsNothing);
    expect(find.text('öffnen'), findsOneWidget);
  });

  testWidgets('Englisch: FAQ und Formular englisch', (tester) async {
    Language.notifier.value = const Locale('en');
    addTearDown(() => Language.notifier.value = const Locale('de'));
    await tester.pumpWidget(LanguageScope(child: const MaterialApp(home: HelpScreen())));
    await tester.pumpAndSettle();

    expect(find.text('Help & contact'), findsOneWidget);
    expect(find.text('Is this real money?'), findsOneWidget);

    await tapKey(tester, const Key('openContact'));
    expect(find.text('Send'), findsOneWidget);
    expect(find.textContaining('Nobody will reply'), findsOneWidget);
  });

  testWidgets('375 px: FAQ und Formular ohne Overflow', (tester) async {
    tester.view.physicalSize = const Size(375, 812);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);

    await open(tester, const HelpScreen());
    final frage = find.text('Was ist der Unterschied zwischen Modell A und B?');
    await tester.scrollUntilVisible(frage, 100, scrollable: find.byType(Scrollable).first);
    await tester.ensureVisible(frage);
    await tester.pumpAndSettle();
    await tester.tap(frage);
    await tester.pumpAndSettle();
    expect(find.textContaining('eingeschränkte Mitglieder haben ein Tageslimit'), findsOneWidget);
    expect(tester.takeException(), isNull);

    await open(tester, const ContactScreen());
    await tester.tap(find.byKey(const Key('contactRecipient')));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
  });

  testWidgets('FAQ: Deutsch und Englisch haben gleich viele Fragen, keine leeren Texte', (tester) async {
    Future<List<FaqSection>> sectionsFor(String lang) async {
      Language.notifier.value = Locale(lang);
      late List<FaqSection> result;
      await tester.pumpWidget(LanguageScope(
        child: Builder(builder: (context) {
          result = faqSections(S.of(context));
          return const SizedBox();
        }),
      ));
      return result;
    }

    addTearDown(() => Language.notifier.value = const Locale('de'));
    final de = await sectionsFor('de');
    final en = await sectionsFor('en');
    expect(de.first.title, 'Allgemein');
    expect(en.first.title, 'General');
    expect(de.length, en.length);
    for (var i = 0; i < de.length; i++) {
      expect(de[i].entries.length, en[i].entries.length, reason: de[i].title);
      for (final e in [...de[i].entries, ...en[i].entries]) {
        expect(e.question.trim(), isNotEmpty);
        expect(e.answer.trim(), isNotEmpty);
      }
    }
  });
}