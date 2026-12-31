import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/screens/booking_detail_screen.dart';
import 'package:girokonto_app/screens/bookings_screen.dart';
import 'package:girokonto_app/screens/categories_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

// KA1a (§3.1): Kategorien anzeigen, anlegen, Buchung umkategorisieren
http.Response jsonResponse(Object body, [int status = 200]) =>
    http.Response.bytes(utf8.encode(jsonEncode(body)), status);

final standard = [
  {'id': 9, 'name': 'Einnahmen', 'own': false},
  {'id': 1, 'name': 'Lebensmittel', 'own': false},
  {'id': 8, 'name': 'Sonstiges', 'own': false},
];

// Buchung 5: REWE-Kauf, eigene Zeile hat die Kategorie
Map<String, dynamic> booking(String category) => {
      'id': 5,
      'bookedAt': '2026-12-28T10:00:00Z',
      'type': 'CARD',
      'description': 'REWE',
      'lines': [
        {'name': 'Girokonto', 'iban': 'DE89500000000000000001', 'amountCents': -4599, 'category': category, 'own': true},
        {'name': 'REWE', 'iban': 'DE89 **** 9999', 'amountCents': 4599, 'category': 'Einnahmen', 'own': false},
      ],
    };

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
  });

  testWidgets('Kategorien-Screen zeigt Standard- und eigene Kategorien getrennt', (tester) async {
    final api = ApiClient(client: MockClient((req) async => jsonResponse([
          ...standard,
          {'id': 15, 'name': 'Urlaub', 'own': true},
        ])));
    await tester.pumpWidget(MaterialApp(home: CategoriesScreen(api: api)));
    await tester.pumpAndSettle();

    expect(find.text('Standardkategorien'), findsOneWidget);
    expect(find.text('Lebensmittel'), findsOneWidget);
    expect(find.text('Eigene Kategorien'), findsOneWidget);
    expect(find.text('Urlaub'), findsOneWidget);
    expect(find.text('Noch keine eigenen Kategorien'), findsNothing);
  });

  testWidgets('Neue Kategorie: POST /api/categories, danach in der Liste', (tester) async {
    final list = [...standard];
    Map<String, dynamic>? posted;
    final api = ApiClient(client: MockClient((req) async {
      if (req.method == 'POST') {
        posted = jsonDecode(req.body) as Map<String, dynamic>;
        final c = {'id': 15, 'name': 'Urlaub', 'own': true};
        list.add(c);
        return jsonResponse(c, 201);
      }
      return jsonResponse(list);
    }));
    await tester.pumpWidget(MaterialApp(home: CategoriesScreen(api: api)));
    await tester.pumpAndSettle();
    expect(find.text('Noch keine eigenen Kategorien'), findsOneWidget);

    await tester.tap(find.byKey(const Key('addCategory')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('categoryName')), ' Urlaub ');
    await tester.tap(find.byKey(const Key('categorySave')));
    await tester.pumpAndSettle();

    expect(posted, {'name': 'Urlaub'});
    expect(find.text('Urlaub'), findsOneWidget);
    expect(find.text('Kategorie angelegt'), findsOneWidget);
  });

  testWidgets('doppelte Kategorie (409) zeigt Fehlertext vom Server', (tester) async {
    final api = ApiClient(client: MockClient((req) async {
      if (req.method == 'POST') return jsonResponse({'message': 'Diese Kategorie gibt es schon'}, 409);
      return jsonResponse(standard);
    }));
    await tester.pumpWidget(MaterialApp(home: CategoriesScreen(api: api)));
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const Key('addCategory')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('categoryName')), 'lebensmittel');
    await tester.tap(find.byKey(const Key('categorySave')));
    await tester.pumpAndSettle();

    expect(find.text('Diese Kategorie gibt es schon'), findsOneWidget);
  });

  testWidgets('Buchung umkategorisieren: PUT /api/bookings/5/category und neu laden', (tester) async {
    var current = 'Lebensmittel';
    Map<String, dynamic>? put;
    final api = ApiClient(client: MockClient((req) async {
      if (req.url.path == '/api/categories') return jsonResponse(standard);
      if (req.method == 'PUT') {
        expect(req.url.path, '/api/bookings/5/category');
        put = jsonDecode(req.body) as Map<String, dynamic>;
        current = put!['category'] as String;
        return http.Response('', 204);
      }
      return jsonResponse(booking(current));
    }));
    await tester.pumpWidget(MaterialApp(home: BookingDetailScreen(bookingId: 5, api: api)));
    await tester.pumpAndSettle();
    expect(find.descendant(of: find.byKey(const Key('changeCategory')), matching: find.text('Lebensmittel')),
        findsOneWidget);

    await tester.tap(find.byKey(const Key('changeCategory')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('pick-Sonstiges')));
    await tester.pumpAndSettle();

    expect(put, {'category': 'Sonstiges'});
    expect(find.descendant(of: find.byKey(const Key('changeCategory')), matching: find.text('Sonstiges')),
        findsOneWidget);
    expect(find.text('Kategorie geändert'), findsOneWidget);
  });

  testWidgets('Umkategorisieren mit neuer Kategorie: erst POST, dann PUT', (tester) async {
    final calls = <String>[];
    var current = 'Lebensmittel';
    final api = ApiClient(client: MockClient((req) async {
      calls.add('${req.method} ${req.url.path}');
      if (req.url.path == '/api/categories' && req.method == 'POST') {
        return jsonResponse({'id': 15, 'name': 'Urlaub', 'own': true}, 201);
      }
      if (req.url.path == '/api/categories') return jsonResponse(standard);
      if (req.method == 'PUT') {
        current = (jsonDecode(req.body) as Map)['category'] as String;
        return http.Response('', 204);
      }
      return jsonResponse(booking(current));
    }));
    await tester.pumpWidget(MaterialApp(home: BookingDetailScreen(bookingId: 5, api: api)));
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const Key('changeCategory')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('pickNew')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('categoryName')), 'Urlaub');
    await tester.tap(find.byKey(const Key('categorySave')));
    await tester.pumpAndSettle();

    expect(calls, containsAllInOrder(['POST /api/categories', 'PUT /api/bookings/5/category']));
    expect(current, 'Urlaub');
  });

  testWidgets('unbekannte Kategorie (400) zeigt Fehlertext', (tester) async {
    final api = ApiClient(client: MockClient((req) async {
      if (req.url.path == '/api/categories') return jsonResponse(standard);
      if (req.method == 'PUT') return jsonResponse({'message': 'Unbekannte Kategorie'}, 400);
      return jsonResponse(booking('Lebensmittel'));
    }));
    await tester.pumpWidget(MaterialApp(home: BookingDetailScreen(bookingId: 5, api: api)));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('changeCategory')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('pick-Sonstiges')));
    await tester.pumpAndSettle();

    expect(find.text('Unbekannte Kategorie'), findsOneWidget);
  });

  testWidgets('Umsatzliste lädt nach Änderung neu (Zurück gibt true)', (tester) async {
    var current = 'Lebensmittel';
    var listLoads = 0;
    final api = ApiClient(client: MockClient((req) async {
      final p = req.url.path;
      if (p == '/api/accounts/7/bookings') {
        listLoads++;
        return jsonResponse({
          'items': [
            {
              'id': 5,
              'bookedAt': '2026-12-28T10:00:00Z',
              'type': 'CARD',
              'description': 'REWE',
              'counterpartyName': 'REWE',
              'amountCents': -4599,
              'category': current,
            },
          ],
          'hasMore': false,
        });
      }
      if (p == '/api/categories') return jsonResponse(standard);
      if (req.method == 'PUT') {
        current = (jsonDecode(req.body) as Map)['category'] as String;
        return http.Response('', 204);
      }
      return jsonResponse(booking(current));
    }));
    await tester.pumpWidget(MaterialApp(home: BookingsScreen(api: api, accountId: 7)));
    await tester.pumpAndSettle();
    expect(listLoads, 1);

    await tester.tap(find.text('REWE').first);
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('changeCategory')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('pick-Sonstiges')));
    await tester.pumpAndSettle();
    await tester.pageBack();
    await tester.pumpAndSettle();

    expect(listLoads, 2);
    expect(find.textContaining('Sonstiges'), findsOneWidget);
  });

  testWidgets('Kategorien-Knopf in der Umsatzliste öffnet den Kategorien-Screen', (tester) async {
    final api = ApiClient(client: MockClient((req) async {
      if (req.url.path == '/api/categories') return jsonResponse(standard);
      return jsonResponse({'items': [], 'hasMore': false});
    }));
    await tester.pumpWidget(MaterialApp(home: BookingsScreen(api: api, accountId: 7)));
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const Key('categoriesButton')));
    await tester.pumpAndSettle();
    expect(find.text('Standardkategorien'), findsOneWidget);
  });

  testWidgets('375 px breit: kein Overflow im Buchungsdetail', (tester) async {
    tester.view.physicalSize = const Size(375, 700);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final api = ApiClient(client: MockClient((req) async => jsonResponse(booking('Eine sehr lange eigene Kategorie'))));
    await tester.pumpWidget(MaterialApp(home: BookingDetailScreen(bookingId: 5, api: api)));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
  });
}