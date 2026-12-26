import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/screens/loan_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

http.Response jsonResponse(Object body) => http.Response.bytes(utf8.encode(jsonEncode(body)), 200);

// Beispiel-Angebot wie in docs/api-kredit.md
Map<String, dynamic> offer(bool affordable) => {
      'bankName': 'PHD Kontor Bank',
      'interestRate': 5.99,
      'amountCents': 1000000,
      'termMonths': 24,
      'monthlyRateCents': 44316,
      'totalInterestCents': 63587,
      'affordability': {
        'incomeCents': 250000,
        'fixedExpensesCents': 80000,
        'savingsRatesCents': 0,
        'loanRatesCents': 0,
        'otherObligationsCents': 20000,
        'freeCents': 150000,
        'maxRateCents': 75000,
      },
      'affordable': affordable,
      'reason': affordable ? null : 'Nicht tragbar: Rate über 50 %',
    };

// Formular ausfüllen und "Angebot berechnen" drücken
Future<void> calculate(WidgetTester tester) async {
  await tester.enterText(find.byKey(const Key('amount')), '10000');
  await tester.enterText(find.byKey(const Key('fixed')), '800');
  await tester.enterText(find.byKey(const Key('other')), '200');
  await tester.tap(find.byKey(const Key('calculate')));
  await tester.pumpAndSettle();
}

// Knopf "Abschließen" sichtbar machen und holen
Future<FilledButton> contractButton(WidgetTester tester) async {
  await tester.scrollUntilVisible(find.byKey(const Key('contract')), 100, scrollable: find.byType(Scrollable).first);
  return tester.widget<FilledButton>(find.byKey(const Key('contract')));
}

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
  });

  testWidgets('Angebot: schickt Cent und zeigt die Rechnung', (tester) async {
    Map<String, dynamic>? sent;
    final api = ApiClient(client: MockClient((req) async {
      sent = jsonDecode(req.body) as Map<String, dynamic>;
      return jsonResponse(offer(true));
    }));
    await tester.pumpWidget(MaterialApp(home: LoanCalculatorScreen(api: api)));
    await calculate(tester);

    expect(sent, {
      'purpose': 'CAR',
      'amountCents': 1000000,
      'termMonths': 24,
      'fixedExpensesCents': 80000,
      'otherObligationsCents': 20000,
    });
    expect(find.text('1.500,00 €'), findsOneWidget); // frei verfügbar
    expect(find.text('750,00 €'), findsOneWidget); // 50-%-Grenze
    expect(find.text('Tragbar'), findsOneWidget);
    expect((await contractButton(tester)).onPressed, isNotNull);
  });

  testWidgets('nicht tragbar: Grund sichtbar, Knopf gesperrt', (tester) async {
    final api = ApiClient(client: MockClient((req) async => jsonResponse(offer(false))));
    await tester.pumpWidget(MaterialApp(home: LoanCalculatorScreen(api: api)));
    await calculate(tester);

    expect(find.text('Nicht tragbar: Rate über 50 %'), findsOneWidget);
    expect((await contractButton(tester)).onPressed, isNull);
  });

  testWidgets('Liste zeigt Restschuld und nächste Rate', (tester) async {
    final api = ApiClient(client: MockClient((req) async => jsonResponse([
          {
            'id': 7,
            'bankName': 'PHD Kontor Bank',
            'purpose': 'CAR',
            'principalCents': 120000,
            'interestRate': 5.99,
            'termMonths': 6,
            'monthlyRateCents': 20351,
            'remainingCents': 100248,
            'paidInstallments': 1,
            'nextDueDate': '2027-02-17',
            'status': 'ACTIVE',
            'installments': null,
          },
        ])));
    await tester.pumpWidget(MaterialApp(home: LoansScreen(api: api)));
    await tester.pumpAndSettle();

    expect(find.text('Auto · 1.200,00 €'), findsOneWidget);
    expect(find.text('Restschuld 1.002,48 € · nächste Rate 17.2.2027'), findsOneWidget);
  });

  testWidgets('Rechner läuft bei 375 px nicht über', (tester) async {
    tester.view.physicalSize = const Size(375, 740);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final api = ApiClient(client: MockClient((req) async => jsonResponse(offer(false))));
    await tester.pumpWidget(MaterialApp(home: LoanCalculatorScreen(api: api)));
    await calculate(tester);

    expect(tester.takeException(), isNull);
  });
}
