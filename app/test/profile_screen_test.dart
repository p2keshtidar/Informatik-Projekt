import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/api/token_store.dart';
import 'package:girokonto_app/screens/profile_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

const meJson = '{"id":1,"email":"anna@test.de","firstName":"Anna","lastName":"Muster",'
    '"phone":"015112345678","birthDate":"2000-05-17","role":"USER","emailVerified":true,'
    '"monthlySalaryCents":0}';

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    await TokenStore.instance.save('a', 'r-1');
  });

  testWidgets('Abmelden löscht Tokens und zeigt Login', (tester) async {
    String? sentToken;
    final api = ApiClient(client: MockClient((req) async {
      if (req.url.path == '/api/auth/logout') {
        sentToken = jsonDecode(req.body)['refreshToken'] as String;
        return http.Response('', 204);
      }
      return http.Response(meJson, 200);
    }));
    await tester.pumpWidget(MaterialApp(home: ProfileScreen(api: api)));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Abmelden'));
    await tester.pumpAndSettle();

    expect(sentToken, 'r-1');
    expect(await ApiClient.isLoggedIn(), isFalse);
    expect(find.widgetWithText(FilledButton, 'Anmelden'), findsOneWidget);
  });

  testWidgets('Falsches altes Passwort -> Fehlertext sichtbar', (tester) async {
    final api = ApiClient(client: MockClient((req) async {
      if (req.url.path == '/api/users/me/password') {
        return http.Response('{"message":"Aktuelles Passwort ist falsch"}', 400);
      }
      return http.Response(meJson, 200);
    }));
    await tester.pumpWidget(MaterialApp(home: ProfileScreen(api: api)));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Passwort ändern'));
    await tester.pumpAndSettle();
    await tester.enterText(find.widgetWithText(TextField, 'Aktuelles Passwort'), 'falsch');
    await tester.enterText(find.widgetWithText(TextField, 'Neues Passwort'), 'Kontor!Blau7Wald');
    await tester.pumpAndSettle();
    await tester.tap(find.text('Speichern'));
    await tester.pumpAndSettle();

    expect(find.text('Aktuelles Passwort ist falsch'), findsOneWidget);
  });
}
