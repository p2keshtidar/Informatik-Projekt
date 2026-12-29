import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/screens/delete_account_screen.dart';
import 'package:girokonto_app/screens/login_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

http.Response jsonResponse(Object body, [int status = 200]) =>
    http.Response.bytes(utf8.encode(jsonEncode(body)), status);

Map<String, dynamic> check(List<String> reasons) => {'possible': reasons.isEmpty, 'reasons': reasons};

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r');
  });

  testWidgets('Voraussetzungen fehlen → Gründe, kein Löschen-Knopf', (tester) async {
    final api = ApiClient(client: MockClient((req) async => jsonResponse(check([
          'Erst alle Kredite abbezahlen',
          'Das Girokonto muss genau 0,00 € haben (jetzt 9.987,50 €)',
        ]))));
    await tester.pumpWidget(MaterialApp(home: DeleteAccountScreen(api: api)));
    await tester.pumpAndSettle();

    expect(find.text('Erst alle Kredite abbezahlen'), findsOneWidget);
    expect(find.textContaining('9.987,50 €'), findsOneWidget);
    expect(find.byKey(const Key('delete')), findsNothing);
  });

  testWidgets('Löschen schickt DELETE mit Passwort, löscht Tokens, zeigt Login', (tester) async {
    http.Request? sent;
    final api = ApiClient(client: MockClient((req) async {
      if (req.method == 'DELETE') {
        sent = req;
        return http.Response('', 204);
      }
      return jsonResponse(check([]));
    }));
    await tester.pumpWidget(MaterialApp(home: DeleteAccountScreen(api: api)));
    await tester.pumpAndSettle();

    await tester.enterText(find.byKey(const Key('password')), 'Kontor!Blau7Wald');
    await tester.tap(find.byKey(const Key('delete')));
    await tester.pumpAndSettle();
    expect(find.text('Wirklich löschen?'), findsOneWidget);
    await tester.tap(find.byKey(const Key('confirmDelete')));
    await tester.pumpAndSettle();

    expect(sent!.url.path, '/api/users/me');
    expect(jsonDecode(sent!.body), {'password': 'Kontor!Blau7Wald'});
    expect(await TokenStore.instance.readAccessToken(), isNull);
    expect(find.byType(LoginScreen), findsOneWidget);
  });

  testWidgets('falsches Passwort (400) zeigt den Text vom Server und bleibt angemeldet', (tester) async {
    final api = ApiClient(client: MockClient((req) async {
      if (req.method == 'DELETE') {
        return jsonResponse({'status': 400, 'message': 'Das Passwort ist falsch'}, 400);
      }
      return jsonResponse(check([]));
    }));
    await tester.pumpWidget(MaterialApp(home: DeleteAccountScreen(api: api)));
    await tester.pumpAndSettle();

    await tester.enterText(find.byKey(const Key('password')), 'falsch');
    await tester.tap(find.byKey(const Key('delete')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('confirmDelete')));
    await tester.pumpAndSettle();

    expect(find.text('Das Passwort ist falsch'), findsOneWidget);
    expect(await TokenStore.instance.readAccessToken(), 'a');
    expect(find.byType(LoginScreen), findsNothing);
  });

  testWidgets('bei 375 px läuft nichts über', (tester) async {
    tester.view.physicalSize = const Size(375, 740);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final api = ApiClient(client: MockClient((req) async => jsonResponse(check([
          'Erst aus allen Gemeinschaftskonten austreten',
          'Erst alle Sparpläne auflösen',
          'Auf „Tagesgeld“ sind noch 120,00 €',
        ]))));
    await tester.pumpWidget(MaterialApp(home: DeleteAccountScreen(api: api)));
    await tester.pumpAndSettle();

    expect(tester.takeException(), isNull);
  });
}
