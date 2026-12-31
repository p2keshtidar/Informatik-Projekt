import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/l10n/language.dart';
import 'package:girokonto_app/screens/admin_screen.dart';
import 'package:girokonto_app/screens/profile_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

// AD1 (§8): Admin spult die Simulationszeit vor – API /api/admin/sim (AdminController)
http.Response jsonResponse(Object body, [int status = 200]) =>
    http.Response.bytes(utf8.encode(jsonEncode(body)), status, headers: {'content-type': 'application/json'});

Map<String, dynamic> me(String role) => {
      'id': 1,
      'email': role == 'ADMIN' ? 'admin@phd-kontor.de' : 'anna@test.de',
      'firstName': 'Anna',
      'lastName': 'Muster',
      'phone': '015112345678',
      'birthDate': '2000-05-17',
      'role': role,
      'emailVerified': true,
      'monthlySalaryCents': 0,
    };

const allJobs = ['SALARY', 'SAVINGS_RATE', 'LOAN_RATE', 'SUBSCRIPTION', 'FUND_PRICE', 'STATEMENT'];

void main() {
  late List<String> requests;

  // Server mit Uhr: GET = Stand, advance-month = +1 Monat mit allen Jobs, run-jobs = nichts mehr offen
  ApiClient api({String role = 'ADMIN', http.Response? advanceError}) {
    var date = '2026-12-31';
    var offset = 0;
    return ApiClient(client: MockClient((req) async {
      requests.add('${req.method} ${req.url.path}');
      switch (req.url.path) {
        case '/api/users/me':
          return jsonResponse(me(role));
        case '/api/admin/sim':
          return jsonResponse({'date': date, 'offsetDays': offset, 'jobsRun': []});
        case '/api/admin/sim/advance-month':
          if (advanceError != null) return advanceError;
          date = '2027-01-31';
          offset = 31;
          return jsonResponse({'date': date, 'offsetDays': offset, 'jobsRun': allJobs});
        case '/api/admin/sim/run-jobs':
          return jsonResponse({'date': date, 'offsetDays': offset, 'jobsRun': []});
      }
      return jsonResponse({'message': 'unbekannt'}, 404);
    }));
  }

  Future<void> openAdmin(WidgetTester tester, ApiClient a) async {
    await tester.pumpWidget(MaterialApp(home: AdminScreen(api: a)));
    await tester.pumpAndSettle();
  }

  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
    Language.notifier.value = const Locale('de');
    requests = [];
  });

  testWidgets('Profil: Admin sieht den Eintrag Simulationszeit', (tester) async {
    await tester.pumpWidget(MaterialApp(home: ProfileScreen(api: api())));
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(find.byKey(const Key('adminSim')), 100,
        scrollable: find.byType(Scrollable).first);
    await tester.tap(find.byKey(const Key('adminSim')));
    await tester.pumpAndSettle();

    expect(find.byType(AdminScreen), findsOneWidget);
    expect(find.text('31.12.2026'), findsOneWidget);
  });

  testWidgets('Profil: normaler Nutzer sieht keinen Admin-Eintrag', (tester) async {
    await tester.pumpWidget(MaterialApp(home: ProfileScreen(api: api(role: 'USER'))));
    await tester.pumpAndSettle();

    expect(find.byKey(const Key('adminSim')), findsNothing);
    expect(find.text('Admin: Simulationszeit'), findsNothing);
  });

  testWidgets('zeigt Simulationsdatum und vorgespulte Tage', (tester) async {
    await openAdmin(tester, api());
    expect(requests, contains('GET /api/admin/sim'));
    expect(find.text('31.12.2026'), findsOneWidget);
    expect(find.text('0 Tage vorgespult'), findsOneWidget);
  });

  testWidgets('Vorspulen fragt erst nach, dann POST und neues Datum + gelaufene Jobs', (tester) async {
    await openAdmin(tester, api());

    await tester.tap(find.byKey(const Key('advanceMonth')));
    await tester.pumpAndSettle();
    expect(find.text('Einen Monat vorspulen?'), findsOneWidget);
    expect(requests, isNot(contains('POST /api/admin/sim/advance-month')));

    await tester.tap(find.byKey(const Key('confirmAdvance')));
    await tester.pumpAndSettle();

    expect(requests, contains('POST /api/admin/sim/advance-month'));
    expect(find.text('31.01.2027'), findsOneWidget);
    expect(find.text('31 Tage vorgespult'), findsOneWidget);
    expect(find.text('Neues Datum: 31.01.2027'), findsOneWidget);
    expect(find.text('Gehalt gutgeschrieben'), findsOneWidget);
    // Liste ist lang → bis zum letzten Job scrollen
    await tester.scrollUntilVisible(find.byKey(const Key('job-STATEMENT')), 100,
        scrollable: find.byType(Scrollable).first);
    expect(find.text('Kontoauszüge erstellt'), findsOneWidget);
  });

  testWidgets('Abbrechen im Dialog spult nicht vor', (tester) async {
    await openAdmin(tester, api());

    await tester.tap(find.byKey(const Key('advanceMonth')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Abbrechen'));
    await tester.pumpAndSettle();

    expect(requests, isNot(contains('POST /api/admin/sim/advance-month')));
    expect(find.text('31.12.2026'), findsOneWidget);
  });

  testWidgets('Nachholen ohne offene Jobs zeigt Hinweis', (tester) async {
    await openAdmin(tester, api());

    await tester.tap(find.byKey(const Key('runJobs')));
    await tester.pumpAndSettle();

    expect(requests, contains('POST /api/admin/sim/run-jobs'));
    expect(find.text('Alle Läufe für heute sind schon erledigt'), findsOneWidget);
  });

  testWidgets('Fehler vom Server (403) kommt als Snackbar', (tester) async {
    await openAdmin(tester, api(advanceError: jsonResponse({'message': 'Nur für Administratoren'}, 403)));

    await tester.tap(find.byKey(const Key('advanceMonth')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('confirmAdvance')));
    await tester.pumpAndSettle();

    expect(find.text('Nur für Administratoren'), findsOneWidget);
    expect(find.text('31.12.2026'), findsOneWidget);
  });

  testWidgets('auf Englisch und 375 px: Texte englisch, kein Overflow', (tester) async {
    tester.view.physicalSize = const Size(375, 812);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    Language.notifier.value = const Locale('en');
    addTearDown(() => Language.notifier.value = const Locale('de'));
    await tester.pumpWidget(LanguageScope(child: MaterialApp(home: AdminScreen(api: api()))));
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const Key('advanceMonth')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('confirmAdvance')));
    await tester.pumpAndSettle();

    expect(tester.takeException(), isNull);
    expect(find.text('Fast-forward one month'), findsOneWidget);
    expect(find.text('Salary credited'), findsOneWidget);
  });
}