import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/screens/bookings_screen.dart';
import 'package:girokonto_app/screens/transfer_screen.dart';
import 'package:girokonto_app/util/money.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

// Antwort mit Umlauten/€ immer als UTF-8-Bytes
http.Response jsonResponse(Object body, [int status = 200]) =>
    http.Response.bytes(utf8.encode(jsonEncode(body)), status);

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
  });

  test('Euro-Eingabe wird zu Cent', () {
    expect(parseEuro('12'), 1200);
    expect(parseEuro('12,5'), 1250);
    expect(parseEuro('12,50 €'), 1250);
    expect(parseEuro('1.234,56'), 123456);
    expect(parseEuro('12.50'), 1250);
    expect(parseEuro('0'), 0);
    expect(parseEuro(''), isNull);
    expect(parseEuro('abc'), isNull);
    expect(parseEuro('1,234'), isNull);
    expect(parseEuro('-5'), isNull);
  });

  test('Umsätze: Seite und Suche gehen als Parameter mit', () async {
    Uri? url;
    final api = ApiClient(client: MockClient((req) async {
      url = req.url;
      return jsonResponse({'items': [], 'page': 1, 'size': 20, 'totalItems': 0, 'hasMore': false});
    }));

    await api.bookings(7, q: 'miete', page: 1);

    expect(url!.path, '/api/accounts/7/bookings');
    expect(url!.queryParameters, {'page': '1', 'q': 'miete'});
  });

  testWidgets('Umsätze zeigt Ein- und Ausgänge', (tester) async {
    final api = ApiClient(client: MockClient((req) async {
      return jsonResponse({
        'items': [
          {'id': 1, 'bookedAt': '2026-12-01T09:00:00Z', 'type': 'TRANSFER', 'description': 'Miete',
           'amountCents': -50000, 'counterpartyName': 'Ben Berg', 'category': 'Sonstiges'},
          {'id': 2, 'bookedAt': '2026-12-01T08:00:00Z', 'type': 'OPENING', 'description': 'Startguthaben',
           'amountCents': 1000000, 'counterpartyName': 'PHD Kontor', 'category': null},
        ],
        'page': 0, 'size': 20, 'totalItems': 2, 'hasMore': false,
      });
    }));

    await tester.pumpWidget(MaterialApp(home: BookingsScreen(accountId: 7, api: api)));
    await tester.pumpAndSettle();

    expect(find.text('Ben Berg'), findsOneWidget);
    expect(find.text('-500,00 €'), findsOneWidget);
    expect(find.text('+10.000,00 €'), findsOneWidget);
  });

  testWidgets('Überweisen: prüfen, senden, Kontostand anzeigen', (tester) async {
    final sent = <Map<String, dynamic>>[];
    final api = ApiClient(client: MockClient((req) async {
      final body = jsonDecode(req.body) as Map<String, dynamic>;
      if (req.url.path == '/api/transfers/check') {
        return jsonResponse({'name': 'Ben Berg', 'maskedIban': 'DE89 **** 3000'});
      }
      sent.add(body);
      return jsonResponse({'bookingId': 9, 'newBalanceCents': 998750});
    }));

    await tester.pumpWidget(MaterialApp(home: TransferScreen(api: api)));
    await tester.enterText(find.byKey(const Key('recipient')), 'ben@test.de');
    await tester.tap(find.byTooltip('Prüfen'));
    await tester.pumpAndSettle();
    expect(find.text('Ben Berg'), findsOneWidget);

    await tester.enterText(find.byKey(const Key('amount')), '12,50');
    await tester.enterText(find.byKey(const Key('purpose')), 'Pizza');
    await tester.tap(find.byIcon(Icons.send));
    await tester.pumpAndSettle();

    expect(sent, hasLength(1));
    expect(sent.single['recipient'], 'ben@test.de');
    expect(sent.single['amountCents'], 1250);
    expect(sent.single['purpose'], 'Pizza');
    expect((sent.single['idempotencyKey'] as String).length, 36);
    expect(find.textContaining('9.987,50 €'), findsOneWidget);
  });

  testWidgets('Überweisen: ungültiger Betrag wird nicht gesendet', (tester) async {
    var calls = 0;
    final api = ApiClient(client: MockClient((req) async {
      calls++;
      return jsonResponse({});
    }));

    await tester.pumpWidget(MaterialApp(home: TransferScreen(api: api)));
    await tester.enterText(find.byKey(const Key('recipient')), 'ben@test.de');
    await tester.enterText(find.byKey(const Key('amount')), '0');
    await tester.enterText(find.byKey(const Key('purpose')), 'Test');
    await tester.tap(find.byIcon(Icons.send));
    await tester.pumpAndSettle();

    expect(calls, 0);
    expect(find.text('Der Betrag muss größer als 0 sein'), findsOneWidget);
  });
}
