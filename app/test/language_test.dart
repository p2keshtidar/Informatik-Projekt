import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:girokonto_app/l10n/language.dart';
import 'package:girokonto_app/l10n/strings.dart';
import 'package:girokonto_app/screens/accounts_screen.dart';
import 'package:girokonto_app/screens/login_screen.dart';
import 'package:girokonto_app/widgets/language_switch.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

// Text, der sich mit der Sprache ändert – wie in jedem Screen
class _Probe extends StatelessWidget {
  const _Probe();

  @override
  Widget build(BuildContext context) => Text(S.of(context).navTransfer);
}

void main() {
  setUp(() {
    SharedPreferences.setMockInitialValues({});
    Language.notifier.value = const Locale('de');
  });

  testWidgets('EN antippen übersetzt sofort, ohne Neustart', (tester) async {
    await tester.pumpWidget(LanguageScope(
      child: const MaterialApp(home: Scaffold(body: Column(children: [LanguageSwitch(), _Probe()]))),
    ));
    expect(find.text('Überweisen'), findsOneWidget);

    await tester.tap(find.text('EN'));
    await tester.pumpAndSettle();
    expect(find.text('Transfer'), findsOneWidget);
    expect(find.text('Überweisen'), findsNothing);

    await tester.tap(find.text('DE'));
    await tester.pumpAndSettle();
    expect(find.text('Überweisen'), findsOneWidget);
  });

  testWidgets('Umschalter im Dashboard übersetzt sofort (Handy-Breite)', (tester) async {
    tester.view.physicalSize = const Size(375, 812);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final api = ApiClient(client: MockClient((req) async => http.Response('[]', 200)));
    await tester.pumpWidget(LanguageScope(child: MaterialApp(home: AccountsScreen(api: api))));
    await tester.pumpAndSettle();
    expect(find.text('Gesamtvermögen'), findsOneWidget);

    await tester.tap(find.text('EN'));
    await tester.pumpAndSettle();
    expect(find.text('Total assets'), findsOneWidget);

    await tester.tap(find.text('DE'));
    await tester.pumpAndSettle();
    expect(find.text('Gesamtvermögen'), findsOneWidget);
  });

  testWidgets('Umschalter auf dem Login übersetzt den ganzen Screen', (tester) async {
    await tester.pumpWidget(LanguageScope(child: const MaterialApp(home: LoginScreen())));
    expect(find.text('Anmelden'), findsOneWidget);
    expect(find.text('Passwort vergessen?'), findsOneWidget);

    await tester.tap(find.text('EN'));
    await tester.pumpAndSettle();
    expect(find.text('Log in'), findsOneWidget);
    expect(find.text('Password'), findsOneWidget);
    expect(find.text('No account yet? Register'), findsOneWidget);
    expect(find.text('Anmelden'), findsNothing);
  });

  test('Auswahl bleibt nach einem Neustart erhalten', () async {
    await Language.set('en');
    Language.notifier.value = const Locale('de'); // "Neustart": Wert im Speicher weg
    await Language.load();
    expect(Language.notifier.value.languageCode, 'en');
  });

  testWidgets('Ohne LanguageScope bleibt alles deutsch (alte Tests)', (tester) async {
    await tester.pumpWidget(const MaterialApp(home: _Probe()));
    expect(find.text('Überweisen'), findsOneWidget);
  });
}
