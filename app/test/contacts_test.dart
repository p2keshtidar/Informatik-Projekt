import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/screens/booking_detail_screen.dart';
import 'package:girokonto_app/screens/contacts_screen.dart';
import 'package:girokonto_app/screens/transfer_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

http.Response jsonResponse(Object body, [int status = 200]) =>
    http.Response.bytes(utf8.encode(jsonEncode(body)), status);

// wie in docs/api-adressbuch-loeschen.md
Map<String, dynamic> contact(int id, String name, {String? nickname}) => {
      'id': id,
      'name': name,
      'nickname': nickname,
      'iban': 'DE8950000000000000000$id',
      'maskedIban': 'DE89 **** 000$id',
      'createdAt': '2026-12-28T10:00:00Z',
    };

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
  });

  testWidgets('Adressbuch zeigt Spitzname, Name und maskierte IBAN', (tester) async {
    final api = ApiClient(client: MockClient((req) async => jsonResponse([
          contact(1, 'Ben Berg', nickname: 'Ben'),
          contact(2, 'Clara Stein'),
        ])));
    await tester.pumpWidget(MaterialApp(home: ContactsScreen(api: api)));
    await tester.pumpAndSettle();
    expect(find.text('Ben'), findsOneWidget);
    expect(find.text('Ben Berg · DE89 **** 0001'), findsOneWidget);
    expect(find.text('Clara Stein'), findsOneWidget);
    expect(find.text('DE89 **** 0002'), findsOneWidget);
  });

  testWidgets('leeres Adressbuch zeigt Hinweis', (tester) async {
    final api = ApiClient(client: MockClient((req) async => jsonResponse([])));
    await tester.pumpWidget(MaterialApp(home: ContactsScreen(api: api)));
    await tester.pumpAndSettle();
    expect(find.text('Noch keine Empfänger gespeichert'), findsOneWidget);
  });

  testWidgets('Hinzufügen schickt POST /api/contacts und lädt neu', (tester) async {
    final list = <Map<String, dynamic>>[];
    Map<String, dynamic>? posted;
    final api = ApiClient(client: MockClient((req) async {
      if (req.method == 'POST') {
        posted = jsonDecode(req.body) as Map<String, dynamic>;
        final c = contact(3, 'Ben Berg', nickname: 'Benni');
        list.add(c);
        return jsonResponse(c, 201);
      }
      return jsonResponse(list);
    }));
    await tester.pumpWidget(MaterialApp(home: ContactsScreen(api: api)));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('addContact')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('contactRecipient')), 'ben@test.de');
    await tester.enterText(find.byKey(const Key('contactNickname')), 'Benni');
    await tester.tap(find.byKey(const Key('contactAdd')));
    await tester.pumpAndSettle();
    expect(posted, {'recipient': 'ben@test.de', 'nickname': 'Benni'});
    expect(find.text('Benni'), findsOneWidget);
    expect(find.text('Empfänger gespeichert'), findsOneWidget);
  });

  testWidgets('doppelter Empfänger zeigt Fehlertext vom Server (409)', (tester) async {
    final api = ApiClient(client: MockClient((req) async {
      if (req.method == 'POST') return jsonResponse({'message': 'Empfänger ist schon im Adressbuch'}, 409);
      return jsonResponse([]);
    }));
    await tester.pumpWidget(MaterialApp(home: ContactsScreen(api: api)));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('addContact')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('contactRecipient')), 'ben@test.de');
    await tester.tap(find.byKey(const Key('contactAdd')));
    await tester.pumpAndSettle();
    expect(find.text('Empfänger ist schon im Adressbuch'), findsOneWidget);
  });

  testWidgets('Löschen schickt DELETE /api/contacts/{id}', (tester) async {
    final list = [contact(1, 'Ben Berg')];
    final requests = <String>[];
    final api = ApiClient(client: MockClient((req) async {
      requests.add('${req.method} ${req.url.path}');
      if (req.method == 'DELETE') {
        list.clear();
        return http.Response('', 204);
      }
      return jsonResponse(list);
    }));
    await tester.pumpWidget(MaterialApp(home: ContactsScreen(api: api)));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('deleteContact1')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('contactDeleteConfirm')));
    await tester.pumpAndSettle();
    expect(requests, contains('DELETE /api/contacts/1'));
    expect(find.text('Noch keine Empfänger gespeichert'), findsOneWidget);
  });

  testWidgets('Überweisen: Empfänger aus dem Adressbuch übernehmen', (tester) async {
    final api = ApiClient(client: MockClient((req) async => jsonResponse([contact(1, 'Ben Berg')])));
    await tester.pumpWidget(MaterialApp(home: TransferScreen(api: api)));
    await tester.tap(find.byKey(const Key('openContacts')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Ben Berg'));
    await tester.pumpAndSettle();
    final field = tester.widget<TextFormField>(find.byKey(const Key('recipient')));
    expect(field.controller!.text, 'DE89500000000000000001');
  });

  testWidgets('Überweisen: Haken schickt saveContact mit', (tester) async {
    final sent = <Map<String, dynamic>>[];
    final api = ApiClient(client: MockClient((req) async {
      sent.add(jsonDecode(req.body) as Map<String, dynamic>);
      return jsonResponse({'bookingId': 9, 'newBalanceCents': 998750});
    }));
    await tester.pumpWidget(MaterialApp(home: TransferScreen(api: api)));
    await tester.enterText(find.byKey(const Key('recipient')), 'ben@test.de');
    await tester.enterText(find.byKey(const Key('amount')), '5');
    await tester.enterText(find.byKey(const Key('purpose')), 'Kaffee');
    await tester.tap(find.byKey(const Key('saveContact')));
    await tester.pump();
    await tester.tap(find.byIcon(Icons.send));
    await tester.pumpAndSettle();
    expect(sent.single['saveContact'], true);
  });

  testWidgets('Überweisen ohne Haken schickt kein saveContact', (tester) async {
    final sent = <Map<String, dynamic>>[];
    final api = ApiClient(client: MockClient((req) async {
      sent.add(jsonDecode(req.body) as Map<String, dynamic>);
      return jsonResponse({'bookingId': 9, 'newBalanceCents': 998750});
    }));
    await tester.pumpWidget(MaterialApp(home: TransferScreen(api: api)));
    await tester.enterText(find.byKey(const Key('recipient')), 'ben@test.de');
    await tester.enterText(find.byKey(const Key('amount')), '5');
    await tester.enterText(find.byKey(const Key('purpose')), 'Kaffee');
    await tester.tap(find.byIcon(Icons.send));
    await tester.pumpAndSettle();
    expect(sent.single.containsKey('saveContact'), isFalse);
  });

  testWidgets('bei 375 px läuft nichts über (Adressbuch, Dialog, Überweisen)', (tester) async {
    tester.view.physicalSize = const Size(375, 740);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final api = ApiClient(client: MockClient((req) async => jsonResponse([
          contact(1, 'Maximiliane Schmidt-Hohenberger', nickname: 'Maxi aus der langen WG-Adresse'),
        ])));

    await tester.pumpWidget(MaterialApp(home: TransferScreen(api: api)));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);

    await tester.tap(find.byKey(const Key('openContacts')));
    await tester.pumpAndSettle();
    expect(find.text('Maxi aus der langen WG-Adresse'), findsOneWidget);
    await tester.tap(find.byKey(const Key('addContact')));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
  });

  group('Beleg', () {
    Map<String, dynamic> booking() => {
          'id': 9,
          'bookedAt': '2026-12-28T10:00:00Z',
          'type': 'TRANSFER',
          'description': 'Pizza',
          'lines': [
            {'name': 'Ben Berg', 'iban': 'DE89 **** 0001', 'amountCents': 1250, 'category': null, 'own': false},
          ],
        };

    testWidgets('PDF-Knopf lädt receipt.pdf und gibt die Bytes weiter', (tester) async {
      final pdf = Uint8List.fromList(utf8.encode('%PDF-1.4 test'));
      String? savedName;
      Uint8List? savedBytes;
      final api = ApiClient(client: MockClient((req) async {
        if (req.url.path == '/api/bookings/9/receipt.pdf') return http.Response.bytes(pdf, 200);
        return jsonResponse(booking());
      }));
      await tester.pumpWidget(MaterialApp(
        home: BookingDetailScreen(
          bookingId: 9,
          api: api,
          saver: (bytes, name, mimeType) async {
            savedBytes = bytes;
            savedName = name;
          },
        ),
      ));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('receipt')));
      await tester.pumpAndSettle();
      expect(savedName, 'Beleg-9.pdf');
      expect(savedBytes, pdf);
    });

    testWidgets('fremde Buchung (403) zeigt Fehlertext', (tester) async {
      var saved = false;
      final api = ApiClient(client: MockClient((req) async {
        if (req.url.path.endsWith('receipt.pdf')) return jsonResponse({'message': 'Kein Zugriff'}, 403);
        return jsonResponse(booking());
      }));
      await tester.pumpWidget(MaterialApp(
        home: BookingDetailScreen(bookingId: 9, api: api, saver: (b, n, m) async => saved = true),
      ));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('receipt')));
      await tester.pumpAndSettle();
      expect(saved, isFalse);
      expect(find.text('Kein Zugriff'), findsOneWidget);
    });
  });
}
