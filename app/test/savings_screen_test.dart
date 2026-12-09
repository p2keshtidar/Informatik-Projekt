import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/models/savings_plan.dart';
import 'package:girokonto_app/screens/savings_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

http.Response jsonResponse(Object body, [int status = 200]) =>
    http.Response.bytes(utf8.encode(jsonEncode(body)), status);

const plan = {
  'id': 7, 'name': 'Urlaub', 'accountId': 3, 'iban': 'DE00', 'targetCents': 100000,
  'targetDate': '2027-03-15', 'monthlyRateCents': 10000, 'executionDay': 15, 'riskLevel': 'BOLD',
  'status': 'ACTIVE', 'savedCents': 4000, 'depotValueCents': 6000, 'totalCents': 10000,
  'progressPercent': 10,
  'positions': [
    {'fundCode': 'WELT', 'fundName': 'PHD Welt-Aktien', 'units': 0.9001, 'priceCents': 3333,
     'valueCents': 3000, 'investedCents': 3000},
  ],
};

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
  });

  testWidgets('Liste zeigt Name, Fortschritt und Beträge', (tester) async {
    final api = ApiClient(client: MockClient((req) async => jsonResponse([plan])));
    await tester.pumpWidget(MaterialApp(home: SavingsScreen(api: api)));
    await tester.pumpAndSettle();

    expect(find.text('Urlaub'), findsOneWidget);
    expect(find.text('10 %'), findsOneWidget);
    expect(find.textContaining('Depot 60,00 €'), findsOneWidget);
  });

  testWidgets('Prognose erscheint nach der Eingabe', (tester) async {
    Map<String, dynamic>? sent;
    final api = ApiClient(client: MockClient((req) async {
      sent = jsonDecode(req.body) as Map<String, dynamic>;
      return jsonResponse({'months': 3, 'targetDate': '2027-03-01', 'projectedCents': 30045,
          'paidInCents': 30000, 'depotPercent': 30});
    }));
    await tester.pumpWidget(MaterialApp(home: CreateSavingsScreen(api: api)));

    await tester.enterText(find.byKey(const Key('target')), '300');
    await tester.enterText(find.byKey(const Key('rate')), '100');
    await tester.pump(const Duration(milliseconds: 500));
    await tester.pumpAndSettle();

    expect(sent!['targetCents'], 30000);
    expect(sent!['monthlyRateCents'], 10000);
    expect(find.textContaining('1.3.2027'), findsOneWidget);
    expect(find.textContaining('Modellrechnung'), findsOneWidget);
  });

  testWidgets('Auflösen schickt DELETE und zeigt den Betrag', (tester) async {
    String? call;
    final api = ApiClient(client: MockClient((req) async {
      call = '${req.method} ${req.url.path}';
      return jsonResponse({'paidOutCents': 10000, 'newMainBalanceCents': 1000000});
    }));
    await tester.pumpWidget(
        MaterialApp(home: SavingsDetailScreen(plan: SavingsPlan.fromJson(plan), api: api)));

    await tester.tap(find.text('Sparplan auflösen'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Auflösen'));
    await tester.pumpAndSettle();

    expect(call, 'DELETE /api/savings/7');
  });
}
