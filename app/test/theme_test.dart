import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/l10n/language.dart';
import 'package:girokonto_app/screens/accounts_screen.dart';
import 'package:girokonto_app/theme/app_theme.dart';
import 'package:girokonto_app/theme/theme_setting.dart';
import 'package:girokonto_app/util/money.dart';
import 'package:girokonto_app/widgets/amount_text.dart';
import 'package:girokonto_app/widgets/theme_switch.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

// Dashboard-Daten wie vom Server: Girokonto, Gemeinschaftskonto, Kredit + 2 Buchungen
ApiClient _api() => ApiClient(client: MockClient((req) async {
      final p = req.url.path;
      Object body = [];
      if (p == '/api/accounts') {
        body = [
          {'id': 1, 'type': 'MAIN', 'name': 'Girokonto', 'iban': 'DE12990000000000000001', 'balanceCents': 1234567, 'status': 'ACTIVE'},
          {'id': 2, 'type': 'SUB', 'name': 'WG-Kasse', 'iban': 'DE12990000000000000002', 'balanceCents': 45000, 'status': 'ACTIVE'},
          {'id': 3, 'type': 'LOAN', 'name': 'Kredit Auto', 'iban': 'DE12990000000000000003', 'balanceCents': -600000, 'status': 'ACTIVE'},
        ];
      } else if (p.contains('bookings')) {
        body = {
          'items': [
            {'id': 1, 'bookedAt': '2026-12-14T10:00:00Z', 'type': 'CARD', 'description': 'REWE Einkauf', 'counterpartyName': 'REWE', 'amountCents': -4599, 'category': 'Lebensmittel'},
            {'id': 2, 'bookedAt': '2026-12-01T10:00:00Z', 'type': 'SALARY', 'description': 'Gehalt', 'counterpartyName': '', 'amountCents': 250000, 'category': 'Einnahmen'},
          ],
          'hasMore': false,
        };
      } else if (p.contains('unread')) {
        body = {'count': 0};
      }
      return http.Response.bytes(utf8.encode(jsonEncode(body)), 200, headers: {'content-type': 'application/json'});
    }));

// Mini-App wie main.dart: themeMode kommt aus ThemeSetting
Widget _app(Widget child) => ValueListenableBuilder<ThemeMode>(
  valueListenable: ThemeSetting.notifier,
  builder: (context, mode, _) => MaterialApp(
    theme: AppTheme.light(),
    darkTheme: AppTheme.dark(),
    themeMode: mode,
    home: Scaffold(body: child),
  ),
);

void main() {
  setUp(() {
    SharedPreferences.setMockInitialValues({});
    ThemeSetting.notifier.value = ThemeMode.light;
  });

  testWidgets('Mond antippen schaltet sofort auf dunkel', (tester) async {
    await tester.pumpWidget(_app(const ThemeSwitch()));
    expect(
      Theme.of(tester.element(find.byType(ThemeSwitch))).brightness,
      Brightness.light,
    );

    await tester.tap(find.byIcon(Icons.dark_mode));
    await tester.pumpAndSettle();
    expect(
      Theme.of(tester.element(find.byType(ThemeSwitch))).brightness,
      Brightness.dark,
    );
  });

  test('Auswahl bleibt nach einem Neustart erhalten', () async {
    await ThemeSetting.set(ThemeMode.dark);
    ThemeSetting.notifier.value = ThemeMode.system; // "Neustart"
    await ThemeSetting.load();
    expect(ThemeSetting.notifier.value, ThemeMode.dark);
  });

  testWidgets('Beträge: grün mit +, rot ohne, groß und fett', (tester) async {
    await tester.pumpWidget(
      _app(const Column(children: [AmountText(1250), AmountText(-990)])),
    );
    final rein = tester.widget<Text>(find.textContaining('12,50'));
    final raus = tester.widget<Text>(find.textContaining('9,90'));
    expect(rein.data, startsWith('+'));
    expect(rein.style!.color, AppColors.lightColors.income);
    expect(raus.style!.color, AppColors.lightColors.expense);
    expect(rein.style!.fontSize, greaterThanOrEqualTo(16));
    expect(rein.style!.fontWeight, FontWeight.bold);
  });

  test('kleine Schrift ist größer als der Flutter-Standard', () {
    for (final t in [AppTheme.light(), AppTheme.dark()]) {
      expect(t.textTheme.bodySmall!.fontSize, greaterThanOrEqualTo(14));
      expect(t.textTheme.bodyMedium!.fontSize, greaterThanOrEqualTo(16));
    }
  });

  test('Buchungen mit Datum und Uhrzeit, immer zweistellig', () {
    expect(formatDateTime(DateTime(2026, 1, 5, 9, 7)), '05.01.2026, 09:07');
    expect(formatDateTime(DateTime(2026, 12, 14, 17, 30)), '14.12.2026, 17:30');
  });

  for (final mode in [ThemeMode.light, ThemeMode.dark]) {
    testWidgets('Dashboard bei 375 px (${mode.name}) läuft nirgends über', (tester) async {
      tester.view.physicalSize = const Size(375, 812);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      ThemeSetting.notifier.value = mode;
      await tester.pumpWidget(LanguageScope(child: _app(AccountsScreen(api: _api()))));
      for (var i = 0; i < 5; i++) {
        await tester.runAsync(() => Future.delayed(const Duration(milliseconds: 50)));
        await tester.pump(const Duration(milliseconds: 50));
      }
      expect(find.text('WG-Kasse'), findsOneWidget);
      expect(find.textContaining('12.345,67'), findsWidgets);
      expect(tester.takeException(), isNull); // ein Überlauf (gelb-schwarzer Balken) wäre hier eine Exception
    });
  }
}
