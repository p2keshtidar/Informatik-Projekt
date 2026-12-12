import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/models/shop.dart';
import 'package:girokonto_app/screens/shop_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

http.Response jsonResponse(Object body, [int status = 200]) =>
    http.Response.bytes(utf8.encode(jsonEncode(body)), status);

const rewe = Merchant(id: 1, name: 'REWE', category: 'Lebensmittel');

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
  });

  testWidgets('Händler und aktive Abos werden angezeigt', (tester) async {
    final api = ApiClient(client: MockClient((req) async {
      if (req.url.path == '/api/shop/merchants') {
        return jsonResponse([
          {'id': 1, 'name': 'REWE', 'category': 'Lebensmittel'},
          {'id': 3, 'name': 'Netflix', 'category': 'Abonnements'},
        ]);
      }
      return jsonResponse([
        {
          'id': 9,
          'merchant': 'Netflix',
          'product': 'Standard-Abo',
          'monthlyCents': 1000,
          'status': 'ACTIVE',
          'startedAt': '2026-12-06T10:00:00Z'
        },
      ]);
    }));

    await tester.pumpWidget(MaterialApp(home: ShopScreen(api: api)));
    await tester.pumpAndSettle();

    expect(find.text('REWE'), findsOneWidget);
    expect(find.text('Lebensmittel'), findsOneWidget);
    expect(find.text('Netflix · Standard-Abo'), findsOneWidget);
    expect(find.text('Kündigen'), findsOneWidget);
  });

  testWidgets('Kaufen schickt Produkt und Key, zeigt den neuen Kontostand',
      (tester) async {
    Map<String, dynamic>? sent;
    final api = ApiClient(client: MockClient((req) async {
      if (req.method == 'POST') {
        sent = jsonDecode(req.body) as Map<String, dynamic>;
        return jsonResponse(
            {'bookingId': 5, 'newBalanceCents': 995500, 'subscriptionId': null},
            201);
      }
      return jsonResponse([
        {
          'id': 11,
          'merchantId': 1,
          'name': 'Wocheneinkauf',
          'priceCents': 4500,
          'subscription': false
        },
      ]);
    }));

    await tester.pumpWidget(
        MaterialApp(home: ProductsScreen(merchant: rewe, api: api)));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Kaufen'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Bezahlen'));
    await tester.pumpAndSettle();

    expect(sent!['productId'], 11);
    expect((sent!['idempotencyKey'] as String).length, 36);
    expect(find.textContaining('9.955,00 €'), findsOneWidget);
  });

  testWidgets('Fehler vom Server wird angezeigt', (tester) async {
    final api = ApiClient(client: MockClient((req) async {
      if (req.method == 'POST') {
        return jsonResponse({'message': 'Nicht genug Guthaben'}, 400);
      }
      return jsonResponse([
        {
          'id': 11,
          'merchantId': 1,
          'name': 'Wocheneinkauf',
          'priceCents': 4500,
          'subscription': false
        },
      ]);
    }));

    await tester.pumpWidget(
        MaterialApp(home: ProductsScreen(merchant: rewe, api: api)));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Kaufen'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Bezahlen'));
    await tester.pumpAndSettle();

    expect(find.text('Nicht genug Guthaben'), findsOneWidget);
  });
}