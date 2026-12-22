import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/screens/accounts_screen.dart';
import 'package:girokonto_app/screens/shared_accounts_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

// GK3 (§3.3) + RF1 (§5): Gemeinschaftskonten-Screen und automatisches Neuladen
Map<String, dynamic> _konto(String myRole) => {
      'id': 195,
      'name': 'WG-Kasse',
      'iban': 'DE98990000001000000181',
      'model': 'B',
      'balanceCents': 3500,
      'myRole': myRole,
      'myStatus': 'ACTIVE',
      'members': [
        {'userId': 160, 'name': 'Anna Apfel', 'role': 'ADMIN', 'status': 'ACTIVE', 'dailyLimitCents': null},
        {'userId': 161, 'name': 'Ben Birnbaum', 'role': 'RESTRICTED', 'status': 'ACTIVE', 'dailyLimitCents': 2000},
      ],
    };

// So kommt eine Einladung vom Server: Saldo und Mitglieder sind noch null
const _einladung = {
  'id': 196,
  'name': 'Urlaub',
  'iban': 'DE71990000001000000182',
  'model': 'B',
  'balanceCents': null,
  'myRole': 'RESTRICTED',
  'myStatus': 'INVITED',
  'members': null,
};

void main() {
  late List<http.Request> requests;

  ApiClient api(String myRole) => ApiClient(client: MockClient((req) async {
        requests.add(req);
        final p = req.url.path;
        Object body = {};
        if (p == '/api/shared-accounts') body = [_einladung, _konto(myRole)];
        if (p == '/api/shared-accounts/195') body = _konto(myRole);
        if (p.endsWith('/members')) body = _konto(myRole);
        if (p.endsWith('/deposit')) body = {'balanceCents': 8500};
        if (p.endsWith('/transfers')) body = {'bookingId': 285, 'newBalanceCents': 2000};
        if (p == '/api/accounts') {
          body = [
            for (var i = 1; i <= 6; i++)
              {'id': i, 'type': 'SUB', 'name': 'Konto $i', 'iban': 'DE00', 'balanceCents': 100},
          ];
        }
        if (p.contains('unread')) body = {'count': 0};
        if (p == '/api/savings') body = [];
        return http.Response.bytes(utf8.encode(jsonEncode(body)), 200,
            headers: {'content-type': 'application/json'});
      }));

  setUp(() {
    SharedPreferences.setMockInitialValues({});
    requests = [];
  });

  Future<void> settle(WidgetTester tester) async {
    for (var i = 0; i < 4; i++) {
      await tester.runAsync(() => Future.delayed(const Duration(milliseconds: 30)));
      await tester.pump();
    }
  }

  Future<void> openDetail(WidgetTester tester, String myRole) async {
    await tester.pumpWidget(
        MaterialApp(home: SharedAccountDetailScreen(api: api(myRole), accountId: 195)));
    await settle(tester);
  }

  testWidgets('RESTRICTED sieht keinen Limit- und keinen Einladen-Knopf', (tester) async {
    await openDetail(tester, 'RESTRICTED');
    expect(find.text('WG-Kasse'), findsOneWidget);
    expect(find.byKey(const Key('limit-161')), findsNothing);
    expect(find.byKey(const Key('inviteButton')), findsNothing);
  });

  testWidgets('Admin sieht den Limit-Knopf beim eingeschränkten Mitglied', (tester) async {
    await openDetail(tester, 'ADMIN');
    expect(find.byKey(const Key('limit-161')), findsOneWidget);
    expect(find.byKey(const Key('inviteButton')), findsOneWidget);
  });

  testWidgets('Einzahlen schickt Betrag in Cent + idempotencyKey', (tester) async {
    await openDetail(tester, 'RESTRICTED');
    await tester.tap(find.byKey(const Key('depositButton')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('depositAmount')), '50');
    await tester.tap(find.text('Speichern'));
    await tester.pumpAndSettle();
    await settle(tester);
    final deposit = requests.lastWhere((r) => r.url.path.endsWith('/deposit'));
    expect(deposit.method, 'POST');
    expect(deposit.url.path, '/api/shared-accounts/195/deposit');
    final body = jsonDecode(deposit.body) as Map<String, dynamic>;
    expect(body['amountCents'], 5000);
    expect((body['idempotencyKey'] as String).length, greaterThan(10));
  });

  testWidgets('Einladen: Tippfehler im Limit lädt niemanden als Admin ein', (tester) async {
    await openDetail(tester, 'ADMIN');
    Future<void> invite(String limit) async {
      await tester.tap(find.byKey(const Key('inviteButton')));
      await tester.pumpAndSettle();
      await tester.enterText(find.byKey(const Key('inviteRecipient')), 'ben@example.com');
      await tester.enterText(find.byKey(const Key('inviteLimit')), limit);
      await tester.tap(find.text('Speichern'));
      await tester.pumpAndSettle();
      await settle(tester);
    }

    await invite('20 Euro');
    expect(requests.where((r) => r.url.path.endsWith('/members')), isEmpty);

    await invite('20');
    final body = jsonDecode(requests.lastWhere((r) => r.url.path.endsWith('/members')).body);
    expect(body, {'recipient': 'ben@example.com', 'role': 'RESTRICTED', 'dailyLimitCents': 2000});
  });

  testWidgets('Überweisen geht vom Gemeinschaftskonto ab, nicht vom Girokonto', (tester) async {
    await openDetail(tester, 'ADMIN');
    await tester.tap(find.byKey(const Key('transferButton')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('recipient')), 'anna@example.com');
    await tester.enterText(find.byKey(const Key('amount')), '15');
    await tester.enterText(find.byKey(const Key('purpose')), 'Einkauf');
    await tester.tap(find.widgetWithText(FilledButton, 'Überweisen'));
    await tester.pump();
    await settle(tester);
    final transfer = requests.lastWhere((r) => r.url.path.endsWith('/transfers'));
    expect(transfer.url.path, '/api/shared-accounts/195/transfers');
    expect((jsonDecode(transfer.body) as Map)['amountCents'], 1500);
  });

  testWidgets('Liste und Detail bei 375 px ohne Überlauf', (tester) async {
    tester.view.physicalSize = const Size(375, 812);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(home: SharedAccountsScreen(api: api('ADMIN'))));
    await settle(tester);
    expect(find.text('Einladungen'), findsOneWidget);
    expect(find.text('WG-Kasse'), findsOneWidget);
    await tester.tap(find.byKey(const Key('createShared')));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    await tester.tap(find.text('Abbrechen'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('WG-Kasse'));
    await tester.pumpAndSettle();
    await settle(tester);
    expect(find.text('Ben Birnbaum'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('RF1: Dashboard lädt nach 30 Sekunden neu, ohne Ladekreis und ohne Springen',
      (tester) async {
    await tester.pumpWidget(MaterialApp(home: AccountsScreen(api: api('ADMIN'))));
    await settle(tester);
    await tester.drag(find.byType(ListView), const Offset(0, -300));
    await tester.pumpAndSettle();
    double offset() => tester.state<ScrollableState>(find.byType(Scrollable).first).position.pixels;
    final scrolled = offset();
    expect(scrolled, greaterThan(0));

    final before = requests.where((r) => r.url.path == '/api/accounts').length;
    await tester.pump(const Duration(seconds: 31)); // Timer feuert
    for (var i = 0; i < 8; i++) {
      await tester.runAsync(() => Future.delayed(const Duration(milliseconds: 10)));
      await tester.pump();
      expect(find.byType(CircularProgressIndicator), findsNothing);
    }
    expect(requests.where((r) => r.url.path == '/api/accounts').length, greaterThan(before));
    expect(offset(), scrolled);
  });
}
