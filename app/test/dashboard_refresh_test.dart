import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/screens/accounts_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
  });

  testWidgets('Aktualisieren-Knopf lädt die Konten neu', (tester) async {
    var accountCalls = 0;
    final api = ApiClient(client: MockClient((req) async {
      if (req.url.path == '/api/accounts') {
        accountCalls++;
        return http.Response.bytes(
            utf8.encode(jsonEncode([
              {'id': 1, 'type': 'MAIN', 'name': 'Girokonto', 'iban': 'DE00', 'balanceCents': 1000000},
            ])),
            200);
      }
      // Glocke und Sparpläne bekommen eine gültige Antwort
      if (req.url.path == '/api/notifications/unread-count') {
        return http.Response('{"count":0}', 200);
      }
      if (req.url.path == '/api/savings') {
        return http.Response('[]', 200);
      }
      // nur noch die Buchungen bekommen 404 (das fängt das Dashboard selbst ab)
      return http.Response('', 404);
    }));
    await tester.pumpWidget(MaterialApp(home: AccountsScreen(api: api)));
    await tester.pumpAndSettle();
    expect(accountCalls, 1);

    await tester.tap(find.byTooltip('Aktualisieren'));
    await tester.pumpAndSettle();
    expect(accountCalls, 2);
  });
}
