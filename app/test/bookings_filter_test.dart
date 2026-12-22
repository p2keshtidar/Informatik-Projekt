import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/screens/bookings_screen.dart';
import 'package:girokonto_app/widgets/booking_filter.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

// UM1 (§2): Filter Zeitraum + Betrag gehen als Query-Parameter an den Server
void main() {
  late List<Uri> requests;

  ApiClient api() => ApiClient(client: MockClient((req) async {
        requests.add(req.url);
        final body = {
          'items': [
            {
              'id': 1,
              'bookedAt': '2026-12-14T10:00:00Z',
              'type': 'CARD',
              'description': 'REWE',
              'counterpartyName': 'REWE',
              'amountCents': -4599,
              'category': 'Lebensmittel',
            },
          ],
          'hasMore': false,
        };
        return http.Response.bytes(utf8.encode(jsonEncode(body)), 200,
            headers: {'content-type': 'application/json'});
      }));

  final allFilters = BookingFilter(
      from: DateTime(2026, 12, 1), to: DateTime(2026, 12, 31), minCents: 1000, maxCents: 50000);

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

  testWidgets('Startfilter: Request enthält from, to, minCents, maxCents + Chips', (tester) async {
    await tester.pumpWidget(
        MaterialApp(home: BookingsScreen(api: api(), accountId: 7, filter: allFilters)));
    await settle(tester);
    final q = requests.last.queryParameters;
    expect(requests.last.path, '/api/accounts/7/bookings');
    expect(q['from'], '2026-12-01');
    expect(q['to'], '2026-12-31');
    expect(q['minCents'], '1000');
    expect(q['maxCents'], '50000');
    expect(find.byType(InputChip), findsNWidgets(3));
  });

  testWidgets('Betrag im Dialog eingeben → Request mit minCents/maxCents, Chip x entfernt ihn',
      (tester) async {
    await tester.pumpWidget(MaterialApp(home: BookingsScreen(api: api(), accountId: 7)));
    await settle(tester);
    expect(requests.last.queryParameters.containsKey('minCents'), isFalse);

    await tester.tap(find.byKey(const Key('filterButton')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('minAmount')), '10');
    await tester.enterText(find.byKey(const Key('maxAmount')), '500,50');
    await tester.tap(find.text('Anwenden'));
    await tester.pumpAndSettle();
    await settle(tester);
    expect(requests.last.queryParameters['minCents'], '1000');
    expect(requests.last.queryParameters['maxCents'], '50050');

    // x am ersten Chip („ab 10,00 €“)
    tester.widget<InputChip>(find.byType(InputChip).first).onDeleted!();
    await tester.pumpAndSettle();
    await settle(tester);
    expect(requests.last.queryParameters.containsKey('minCents'), isFalse);
    expect(requests.last.queryParameters['maxCents'], '50050');
  });

  testWidgets('375 px mit allen Filtern läuft nicht über', (tester) async {
    tester.view.physicalSize = const Size(375, 812);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
        MaterialApp(home: BookingsScreen(api: api(), accountId: 7, filter: allFilters)));
    await settle(tester);
    expect(tester.takeException(), isNull);
  });
}
