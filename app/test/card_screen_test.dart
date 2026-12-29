import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/screens/card_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

http.Response jsonResponse(Object body, [int status = 200]) =>
    http.Response.bytes(utf8.encode(jsonEncode(body)), status);

// wie in docs/api-karte-kategorien.md
Map<String, dynamic> card({String status = 'ACTIVE', int limit = 100000, bool ordered = false}) => {
      'maskedNumber': '•••• •••• •••• 9884',
      'last4': '9884',
      'expiryMonth': 12,
      'expiryYear': 2030,
      'status': status,
      'dailyLimitCents': limit,
      'onlineEnabled': true,
      'physicalOrdered': ordered,
      'physicalOrderedAt': ordered ? '2026-12-21T09:17:19Z' : null,
    };

// ListView baut nur Sichtbares → erst hinscrollen, dann tippen
Future<void> tapKey(WidgetTester tester, String key) async {
  await tester.scrollUntilVisible(find.byKey(Key(key)), 100, scrollable: find.byType(Scrollable).first);
  await tester.tap(find.byKey(Key(key)));
  await tester.pumpAndSettle();
}

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
  });

  testWidgets('zeigt maskierte Nummer, Ablauf, Status und Tageslimit', (tester) async {
    final api = ApiClient(client: MockClient((req) async => jsonResponse(card())));
    await tester.pumpWidget(MaterialApp(home: CardScreen(api: api)));
    await tester.pumpAndSettle();

    expect(find.text('•••• •••• •••• 9884'), findsOneWidget);
    expect(find.text('Gültig bis 12/30'), findsOneWidget);
    expect(find.text('Aktiv'), findsOneWidget);
    expect(find.text('1.000,00 €'), findsOneWidget);
  });

  testWidgets('Sperren schickt PUT /api/card/lock und zeigt danach Entsperren', (tester) async {
    final requests = <String>[];
    final api = ApiClient(client: MockClient((req) async {
      requests.add('${req.method} ${req.url.path}');
      return jsonResponse(card(status: req.url.path.endsWith('/lock') ? 'LOCKED' : 'ACTIVE'));
    }));
    await tester.pumpWidget(MaterialApp(home: CardScreen(api: api)));
    await tester.pumpAndSettle();

    await tapKey(tester, 'lock');

    expect(requests, contains('PUT /api/card/lock'));
    expect(find.text('Gesperrt'), findsOneWidget);
    expect(find.byKey(const Key('unlock')), findsOneWidget);
  });

  testWidgets('Tageslimit ändern schickt den Betrag in Cent', (tester) async {
    Map<String, dynamic>? sent;
    final api = ApiClient(client: MockClient((req) async {
      if (req.method == 'PUT') {
        sent = jsonDecode(req.body) as Map<String, dynamic>;
        return jsonResponse(card(limit: 50000));
      }
      return jsonResponse(card());
    }));
    await tester.pumpWidget(MaterialApp(home: CardScreen(api: api)));
    await tester.pumpAndSettle();

    await tapKey(tester, 'limitTile');
    await tester.enterText(find.byKey(const Key('limit')), '500');
    await tester.tap(find.byKey(const Key('saveLimit')));
    await tester.pumpAndSettle();

    expect(sent, {'dailyLimitCents': 50000});
    expect(find.text('500,00 €'), findsOneWidget);
  });

  testWidgets('409 "schon bestellt" zeigt den Text vom Server', (tester) async {
    final api = ApiClient(client: MockClient((req) async {
      if (req.method == 'POST') {
        return jsonResponse({'status': 409, 'message': 'Die physische Karte ist schon bestellt'}, 409);
      }
      return jsonResponse(card());
    }));
    await tester.pumpWidget(MaterialApp(home: CardScreen(api: api)));
    await tester.pumpAndSettle();

    await tapKey(tester, 'order');
    expect(find.textContaining('10,00 €'), findsOneWidget); // Hinweis auf die Gebühr
    await tester.tap(find.text('Bestellen'));
    await tester.pumpAndSettle();

    expect(find.textContaining('Die physische Karte ist schon bestellt'), findsOneWidget);
  });

  testWidgets('bei 375 px läuft nichts über (gesperrt + bestellt)', (tester) async {
    tester.view.physicalSize = const Size(375, 740);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final api = ApiClient(client: MockClient((req) async => jsonResponse(card(status: 'LOCKED', ordered: true))));
    await tester.pumpWidget(MaterialApp(home: CardScreen(api: api)));
    await tester.pumpAndSettle();

    expect(tester.takeException(), isNull);
    expect(find.text('Gesperrt'), findsOneWidget);
  });
}
