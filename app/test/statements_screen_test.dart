import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/l10n/language.dart';
import 'package:girokonto_app/screens/bookings_screen.dart';
import 'package:girokonto_app/screens/statements_screen.dart';
import 'package:girokonto_app/widgets/booking_filter.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

// AU1a (§7): Kontoauszüge als PDF + Umsätze als CSV – API wie in docs/api-kontoauszug.md
http.Response jsonResponse(Object body, [int status = 200]) =>
    http.Response.bytes(utf8.encode(jsonEncode(body)), status, headers: {'content-type': 'application/json'});

final accounts = [
  {'id': 5, 'type': 'MAIN', 'name': 'Girokonto', 'iban': 'DE89370400440532013000', 'balanceCents': 120000},
  {'id': 9, 'type': 'SAVINGS', 'name': 'Sparkonto', 'iban': 'DE02120300000000202051', 'balanceCents': 50000},
];

final months = [
  {'month': '2027-01', 'label': 'Januar 2027', 'complete': false},
  {'month': '2026-12', 'label': 'Dezember 2026', 'complete': true},
];

final pdfBytes = Uint8List.fromList(utf8.encode('%PDF-1.4 test'));
final csvBytes = Uint8List.fromList(utf8.encode('\uFEFFDatum;Buchungsnummer\r\n'));

// gespeicherte Dateien (statt Teilen-Menü)
class Saved {
  final Uint8List bytes;
  final String name;
  final String mime;
  Saved(this.bytes, this.name, this.mime);
}

void main() {
  late List<Uri> requests;
  late List<Saved> saved;

  Future<void> saver(Uint8List bytes, String name, String mime) async => saved.add(Saved(bytes, name, mime));

  // Standard-Server: Konten, Monate, PDF, CSV
  ApiClient api({Map<String, http.Response Function()> overrides = const {}}) => ApiClient(
    client: MockClient((req) async {
      requests.add(req.url);
      final path = req.url.path;
      for (final e in overrides.entries) {
        if (path == e.key) return e.value();
      }
      if (path == '/api/accounts') return jsonResponse(accounts);
      if (path.endsWith('/statements')) return jsonResponse(months);
      if (path.endsWith('.pdf')) {
        return http.Response.bytes(pdfBytes, 200, headers: {'content-type': 'application/pdf'});
      }
      if (path.endsWith('bookings.csv')) {
        return http.Response.bytes(csvBytes, 200, headers: {'content-type': 'text/csv'});
      }
      if (path.endsWith('/bookings')) return jsonResponse({'items': [], 'hasMore': false});
      return jsonResponse({'message': 'unbekannt'}, 404);
    }),
  );

  Future<void> open(WidgetTester tester, ApiClient a) async {
    await tester.pumpWidget(
      MaterialApp(
        home: StatementsScreen(api: a, saver: saver),
      ),
    );
    await tester.pumpAndSettle();
  }

  Future<void> tapKey(WidgetTester tester, String key) async {
    await tester.scrollUntilVisible(find.byKey(Key(key)), 100, scrollable: find.byType(Scrollable).first);
    await tester.ensureVisible(find.byKey(Key(key)));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(Key(key)));
    await tester.pumpAndSettle();
  }

  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
    Language.notifier.value = const Locale('de');
    requests = [];
    saved = [];
  });

  testWidgets('zeigt die Monate des Girokontos, neueste zuerst, laufender Monat vorläufig', (tester) async {
    await open(tester, api());

    expect(requests.map((u) => u.path), contains('/api/accounts/5/statements'));
    expect(find.text('Januar 2027'), findsOneWidget);
    expect(find.text('Dezember 2026'), findsOneWidget);
    expect(find.textContaining('vorläufig'), findsOneWidget);
    final jan = tester.getTopLeft(find.text('Januar 2027')).dy;
    final dez = tester.getTopLeft(find.text('Dezember 2026')).dy;
    expect(jan < dez, isTrue);
  });

  testWidgets('Monat antippen lädt das PDF und speichert Kontoauszug-JJJJ-MM.pdf', (tester) async {
    await open(tester, api());

    await tapKey(tester, 'statement-2026-12');

    expect(requests.last.path, '/api/accounts/5/statements/2026-12.pdf');
    expect(saved, hasLength(1));
    expect(saved.single.name, 'Kontoauszug-2026-12.pdf');
    expect(saved.single.mime, 'application/pdf');

    expect(saved.single.bytes, pdfBytes);
  });

  testWidgets('Fehler vom Server beim PDF kommt als Snackbar, nichts gespeichert', (tester) async {
    await open(
      tester,
      api(
        overrides: {
          '/api/accounts/5/statements/2026-12.pdf': () =>
              jsonResponse({'message': 'Für diesen Monat gibt es keinen Kontoauszug'}, 404),
        },
      ),
    );

    await tapKey(tester, 'statement-2026-12');

    expect(find.text('Für diesen Monat gibt es keinen Kontoauszug'), findsOneWidget);
    expect(saved, isEmpty);
  });

  testWidgets('CSV-Knopf lädt alle Umsätze ohne Filter als Umsaetze-ID.csv', (tester) async {
    await open(tester, api());

    await tapKey(tester, 'exportCsv');

    expect(requests.last.path, '/api/accounts/5/bookings.csv');
    expect(requests.last.query, isEmpty);
    expect(saved.single.name, 'Umsaetze-5.csv');
    expect(saved.single.mime, 'text/csv');
    expect(saved.single.bytes, csvBytes);
  });

  testWidgets('anderes Konto wählen lädt dessen Kontoauszüge', (tester) async {
    await open(tester, api());

    await tester.tap(find.byKey(const Key('statementAccount')));
    await tester.pumpAndSettle();
    await tester.tap(find.textContaining('Sparkonto').last);
    await tester.pumpAndSettle();

    expect(requests.last.path, '/api/accounts/9/statements');

    await tapKey(tester, 'statement-2027-01');
    expect(requests.last.path, '/api/accounts/9/statements/2027-01.pdf');
  });

  testWidgets('Fehler beim Kontowechsel: Monate vom alten Konto sind weg', (tester) async {
    await open(tester, api(overrides: {
      '/api/accounts/9/statements': () => jsonResponse({'message': 'Kein Zugriff auf dieses Konto'}, 403),
    }));

    await tester.tap(find.byKey(const Key('statementAccount')));
    await tester.pumpAndSettle();
    await tester.tap(find.textContaining('Sparkonto').last);
    await tester.pumpAndSettle();

    expect(find.text('Kein Zugriff auf dieses Konto'), findsOneWidget);
    expect(find.text('Dezember 2026'), findsNothing);
  });

  testWidgets('ohne Kontoauszüge kommt ein Hinweis', (tester) async {
    await open(tester, api(overrides: {'/api/accounts/5/statements': () => jsonResponse([])}));

    expect(find.text('Noch keine Kontoauszüge'), findsOneWidget);
  });

  testWidgets('auf Englisch: Monatsnamen und Texte englisch', (tester) async {
    Language.notifier.value = const Locale('en');
    addTearDown(() => Language.notifier.value = const Locale('de'));
    await tester.pumpWidget(
      LanguageScope(
        child: MaterialApp(
          home: StatementsScreen(api: api(), saver: saver),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Statements'), findsOneWidget);
    expect(find.text('January 2027'), findsOneWidget);
    expect(find.text('December 2026'), findsOneWidget);
    expect(find.textContaining('provisional'), findsOneWidget);
  });

  testWidgets('375 px breit: kein Overflow', (tester) async {
    tester.view.physicalSize = const Size(375, 812);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);

    await open(tester, api());

    expect(tester.takeException(), isNull);
    expect(find.text('Dezember 2026'), findsOneWidget);
  });

  testWidgets('Umsätze: CSV-Knopf schickt Suche und Filter mit', (tester) async {
    final filter = BookingFilter(
      from: DateTime(2026, 12, 1),
      to: DateTime(2026, 12, 31),
      minCents: 1000,
      maxCents: 50000,
    );
    await tester.pumpWidget(
      MaterialApp(
        home: BookingsScreen(api: api(), accountId: 5, filter: filter, saver: saver),
      ),
    );
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), 'REWE');

    await tester.tap(find.byKey(const Key('csvButton')));
    await tester.pumpAndSettle();

    final csv = requests.last;
    expect(csv.path, '/api/accounts/5/bookings.csv');
    expect(csv.queryParameters, {
      'q': 'REWE',
      'from': '2026-12-01',
      'to': '2026-12-31',
      'minCents': '1000',
      'maxCents': '50000',
    });
    expect(saved.single.name, 'Umsaetze-5.csv');
  });

  testWidgets('Umsätze: Fehler beim CSV kommt als Snackbar', (tester) async {
    await tester.pumpWidget(
      MaterialApp(
        home: BookingsScreen(
          api: api(
            overrides: {
              '/api/accounts/5/bookings.csv': () =>
                  jsonResponse({'message': 'Datum bitte als JJJJ-MM-TT'}, 400),
            },
          ),
          accountId: 5,
          saver: saver,
        ),
      ),
    );

    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const Key('csvButton')));
    await tester.pumpAndSettle();

    expect(find.text('Datum bitte als JJJJ-MM-TT'), findsOneWidget);
    expect(saved, isEmpty);
  });
}
