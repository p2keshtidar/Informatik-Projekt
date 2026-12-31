import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/screens/finance_screen.dart';
import 'package:girokonto_app/screens/loan_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

// FA1a Finanzanalyse – Antworten wie in docs/api-finanzanalyse.md
http.Response jsonResponse(Object body, [int status = 200]) =>
    http.Response.bytes(utf8.encode(jsonEncode(body)), status);

Map<String, dynamic> analysis({
  String month = '2026-12',
  bool complete = false,
  int salary = 250000,
  int own = 65000,
  List<Map<String, dynamic>>? suggestions,
}) => {
  'month': month,
  'label': month == '2026-12' ? 'Dezember 2026' : 'November 2026',
  'complete': complete,
  'salaryCents': salary,
  'income': {'totalCents': 262500, 'salaryCents': 250000, 'loanPayoutCents': 0, 'otherCents': 12500},
  'expenses': {
    'totalCents': 10000,
    'previousTotalCents': 4500,
    'byCategory': [
      {'category': 'Lebensmittel', 'cents': 9000, 'percent': 90.0, 'previousCents': 4500, 'changePercent': 100.0},
      {'category': 'Abonnements', 'cents': 1000, 'percent': 10.0, 'previousCents': 0, 'changePercent': null},
    ],
  },
  'fixed': {
    'ownCents': own,
    'subscriptionsCents': 1000,
    'savingsRatesCents': 0,
    'loanRatesCents': 0,
    'totalCents': own + 1000,
  },
  'freeCents': salary - own - 1000,
  'savingsQuotePercent': salary == 0 ? null : 0.0,
  'balanceCents': 990000,
  'suggestions':
      suggestions ??
      [
        {'type': 'SAVINGS_RATE', 'cents': 36500, 'category': null, 'text': 'Du könntest 365,00 € im Monat sparen.'},
        {
          'type': 'MAX_LOAN_RATE',
          'cents': 92000,
          'category': null,
          'text': 'Eine Kreditrate bis 920,00 € wäre tragbar.',
        },
        {'type': 'CATEGORY_UP', 'cents': 4500, 'category': 'Lebensmittel', 'text': 'Lebensmittel: 45,00 € mehr.'},
      ],
};

Map<String, dynamic> fixedList(List<Map<String, dynamic>> items) => {
  'items': items,
  'totalCents': items.fold<int>(0, (sum, e) => sum + (e['amountCents'] as int)),
};

final categories = [
  {'id': 4, 'name': 'Wohnen', 'own': false},
  {'id': 10, 'name': 'Sonstiges', 'own': false},
];

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
  });

  Future<void> open(WidgetTester tester, ApiClient api) async {
    await tester.pumpWidget(MaterialApp(home: FinanceScreen(api: api)));
    await tester.pumpAndSettle();
  }

  Future<void> scrollTo(WidgetTester tester, Finder f) async {
    await tester.scrollUntilVisible(f, 200, scrollable: find.byType(Scrollable).first);
    await tester.ensureVisible(f);
    await tester.pumpAndSettle();
  }

  testWidgets('zeigt frei verfügbar, Einnahmen/Ausgaben, Kategorien mit Vormonat und Empfehlungen', (tester) async {
    final api = ApiClient(
      client: MockClient((req) async {
        if (req.url.path == '/api/analysis') return jsonResponse(analysis());
        return jsonResponse(
          fixedList([
            {'id': 1, 'name': 'Miete', 'amountCents': 65000, 'category': 'Wohnen'},
          ]),
        );
      }),
    );
    await open(tester, api);

    expect(find.text('Dezember 2026 (vorläufig)'), findsOneWidget);
    expect(tester.widget<Text>(find.byKey(const Key('freeAmount'))).data, '1.840,00 €');
    expect(tester.widget<Text>(find.byKey(const Key('incomeValue'))).data, '2.625,00 €');
    expect(tester.widget<Text>(find.byKey(const Key('expensesValue'))).data, '100,00 €');
    expect(find.text('Lebensmittel'), findsOneWidget);
    expect(find.textContaining('▲ 100,0 %'), findsOneWidget);
    expect(find.textContaining('Vormonat 45,00 €'), findsOneWidget);
    // nächster Monat gesperrt (Zukunft)
    expect(tester.widget<IconButton>(find.byKey(const Key('nextMonth'))).onPressed, isNull);

    await scrollTo(tester, find.byKey(const Key('fixed-1')));
    expect(find.text('Miete'), findsOneWidget);
    await scrollTo(tester, find.byKey(const Key('noAdvice')));
    expect(find.text('Du könntest 365,00 € im Monat sparen.'), findsOneWidget);
    expect(find.byKey(const Key('createSavingsPlan')), findsOneWidget);
    expect(find.byKey(const Key('checkLoan')), findsOneWidget);
  });

  testWidgets('Vormonat laden mit ‹', (tester) async {
    final months = <String?>[];
    final api = ApiClient(
      client: MockClient((req) async {
        if (req.url.path == '/api/analysis') {
          final m = req.url.queryParameters['month'];
          months.add(m);
          return jsonResponse(m == null ? analysis() : analysis(month: m, complete: true));
        }
        return jsonResponse(fixedList([]));
      }),
    );
    await open(tester, api);
    await tester.tap(find.byKey(const Key('prevMonth')));
    await tester.pumpAndSettle();

    expect(months, [null, '2026-11']);
    expect(find.text('November 2026'), findsOneWidget);
    expect(tester.widget<IconButton>(find.byKey(const Key('nextMonth'))).onPressed, isNotNull);
  });

  testWidgets('Fixkosten anlegen: POST /api/fixed-costs und neu laden', (tester) async {
    final items = <Map<String, dynamic>>[];
    Map<String, dynamic>? posted;
    final api = ApiClient(
      client: MockClient((req) async {
        if (req.url.path == '/api/categories') return jsonResponse(categories);
        if (req.url.path == '/api/analysis') {
          return jsonResponse(analysis(own: items.fold<int>(0, (s, e) => s + (e['amountCents'] as int))));
        }
        if (req.method == 'POST') {
          posted = jsonDecode(req.body) as Map<String, dynamic>;
          final c = {'id': 7, ...posted!};
          items.add(c);
          return jsonResponse(c, 201);
        }
        return jsonResponse(fixedList(items));
      }),
    );
    await open(tester, api);
    await scrollTo(tester, find.byKey(const Key('addFixedCost')));
    await tester.tap(find.byKey(const Key('addFixedCost')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('fixedName')), 'Handy');
    await tester.enterText(find.byKey(const Key('fixedAmount')), '20');
    await tester.tap(find.byKey(const Key('fixedCategory')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Sonstiges').last);
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('fixedSave')));
    await tester.pumpAndSettle();

    expect(posted, {'name': 'Handy', 'amountCents': 2000, 'category': 'Sonstiges'});
    expect(find.text('Fixkosten gespeichert'), findsOneWidget);
    expect(tester.widget<Text>(find.byKey(const Key('freeAmount'))).data, '2.470,00 €'); // 2.500 − 20 − 10
  });

  testWidgets('ungültiger Betrag wird nicht gesendet', (tester) async {
    var posts = 0;
    final api = ApiClient(
      client: MockClient((req) async {
        if (req.url.path == '/api/categories') return jsonResponse(categories);
        if (req.url.path == '/api/analysis') return jsonResponse(analysis());
        if (req.method == 'POST') posts++;
        return jsonResponse(fixedList([]));
      }),
    );
    await open(tester, api);
    await scrollTo(tester, find.byKey(const Key('addFixedCost')));
    await tester.tap(find.byKey(const Key('addFixedCost')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('fixedName')), 'Miete');
    await tester.enterText(find.byKey(const Key('fixedAmount')), 'abc');
    await tester.tap(find.byKey(const Key('fixedSave')));
    await tester.pumpAndSettle();

    expect(posts, 0);
    expect(find.text('Bitte einen gültigen Betrag eingeben'), findsOneWidget);
  });

  testWidgets('Fixkosten ändern (PUT) und löschen (DELETE)', (tester) async {
    final items = [
      {'id': 1, 'name': 'Miete', 'amountCents': 65000, 'category': 'Wohnen'},
    ];
    final calls = <String>[];
    final api = ApiClient(
      client: MockClient((req) async {
        if (req.url.path == '/api/categories') return jsonResponse(categories);
        if (req.url.path == '/api/analysis') return jsonResponse(analysis());
        if (req.method == 'PUT') {
          calls.add('PUT ${req.url.path} ${req.body}');
          final body = jsonDecode(req.body) as Map<String, dynamic>;
          items[0] = {'id': 1, ...body};
          return jsonResponse(items[0]);
        }
        if (req.method == 'DELETE') {
          calls.add('DELETE ${req.url.path}');
          items.clear();
          return http.Response('', 204);
        }
        return jsonResponse(fixedList(items));
      }),
    );
    await open(tester, api);
    await scrollTo(tester, find.byKey(const Key('fixed-1')));
    await tester.tap(find.byKey(const Key('fixed-1')));
    await tester.pumpAndSettle();
    expect(tester.widget<TextField>(find.byKey(const Key('fixedAmount'))).controller!.text, '650,00');
    await tester.enterText(find.byKey(const Key('fixedAmount')), '700');
    await tester.tap(find.byKey(const Key('fixedSave')));
    await tester.pumpAndSettle();
    expect(calls.single, contains('PUT /api/fixed-costs/1'));
    expect(calls.single, contains('"amountCents":70000'));

    await scrollTo(tester, find.byKey(const Key('deleteFixed-1')));
    await tester.tap(find.byKey(const Key('deleteFixed-1')));
    await tester.pumpAndSettle();
    expect(calls.last, 'DELETE /api/fixed-costs/1');
    expect(find.text('Fixkosten gelöscht'), findsOneWidget);
  });

  testWidgets('"Kredit prüfen" öffnet den Rechner mit Fixkosten und Abos vorausgefüllt', (tester) async {
    final api = ApiClient(
      client: MockClient((req) async {
        if (req.url.path == '/api/analysis') return jsonResponse(analysis());
        return jsonResponse(fixedList([]));
      }),
    );
    await open(tester, api);
    await scrollTo(tester, find.byKey(const Key('checkLoan')));
    await tester.tap(find.byKey(const Key('checkLoan')));
    await tester.pumpAndSettle();

    expect(find.byType(LoanCalculatorScreen), findsOneWidget);
    final fixed = tester.widget<TextField>(find.byKey(const Key('fixed')));
    final other = tester.widget<TextField>(find.byKey(const Key('other')));
    expect(fixed.controller!.text, '650,00');
    expect(other.controller!.text, '10,00');
  });

  testWidgets('"Sparplan anlegen" öffnet den Sparplan mit der empfohlenen Rate', (tester) async {
    final api = ApiClient(
      client: MockClient((req) async {
        if (req.url.path == '/api/analysis') return jsonResponse(analysis());
        return jsonResponse(fixedList([]));
      }),
    );
    await open(tester, api);
    await scrollTo(tester, find.byKey(const Key('createSavingsPlan')));
    await tester.tap(find.byKey(const Key('createSavingsPlan')));
    await tester.pumpAndSettle();

    final rate = tester.widget<TextField>(find.byKey(const Key('rate')));
    expect(rate.controller!.text, '365,00');
  });

  testWidgets('ohne Gehalt: Hinweis statt Spar-/Kreditknopf', (tester) async {
    final api = ApiClient(
      client: MockClient((req) async {
        if (req.url.path == '/api/analysis') {
          return jsonResponse(
            analysis(
              salary: 0,
              suggestions: [
                {
                  'type': 'SET_SALARY',
                  'cents': null,
                  'category': null,
                  'text': 'Trag dein Monatsgehalt im Profil ein.',
                },
              ],
            ),
          );
        }
        return jsonResponse(fixedList([]));
      }),
    );
    await open(tester, api);
    await scrollTo(tester, find.byKey(const Key('noAdvice')));
    expect(find.text('Trag dein Monatsgehalt im Profil ein.'), findsOneWidget);
    expect(find.byKey(const Key('createSavingsPlan')), findsNothing);
    expect(find.byKey(const Key('checkLoan')), findsNothing);
  });

  testWidgets('Kreditrechner allein: gespeicherte Fixkosten werden eingetragen', (tester) async {
    final api = ApiClient(
      client: MockClient((req) async {
        if (req.url.path == '/api/fixed-costs') {
          return jsonResponse(
            fixedList([
              {'id': 1, 'name': 'Miete', 'amountCents': 65000, 'category': 'Wohnen'},
              {'id': 2, 'name': 'Handy', 'amountCents': 2000, 'category': 'Sonstiges'},
            ]),
          );
        }
        return jsonResponse([]);
      }),
    );
    await tester.pumpWidget(MaterialApp(home: LoanCalculatorScreen(api: api)));
    await tester.pumpAndSettle();
    final fixed = tester.widget<TextField>(find.byKey(const Key('fixed')));
    expect(fixed.controller!.text, '670,00');
  });

  testWidgets('375 px breit: kein Overflow', (tester) async {
    tester.view.physicalSize = const Size(375, 812);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final api = ApiClient(
      client: MockClient((req) async {
        if (req.url.path == '/api/analysis') return jsonResponse(analysis());
        return jsonResponse(
          fixedList([
            {'id': 1, 'name': 'Eine sehr lange Bezeichnung für die Miete', 'amountCents': 123456, 'category': 'Wohnen'},
          ]),
        );
      }),
    );
    await open(tester, api);
    await scrollTo(tester, find.byKey(const Key('noAdvice')));
    expect(tester.takeException(), isNull);
  });
}
