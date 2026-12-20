import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';

import 'api/api_client.dart';
import 'l10n/language.dart';
import 'screens/home_shell.dart';
import 'screens/login_screen.dart';
import 'theme/app_theme.dart';
import 'theme/theme_setting.dart';

final navigatorKey = GlobalKey<NavigatorState>();

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await Language.load(); // zuletzt gewählte Sprache (DE oder EN)
  await ThemeSetting.load(); // zuletzt gewählt: hell, dunkel oder wie das Gerät
  runApp(LanguageScope(child: const GirokontoApp()));
}

class GirokontoApp extends StatefulWidget {
  const GirokontoApp({super.key});

  @override
  State<GirokontoApp> createState() => _GirokontoAppState();
}

class _GirokontoAppState extends State<GirokontoApp> {
  final Future<bool> _loggedIn = ApiClient.isLoggedIn();

  @override
  void initState() {
    super.initState();
    // Sitzung abgelaufen -> zurück zum Login
    ApiClient.onSessionExpired = () {
      navigatorKey.currentState?.pushAndRemoveUntil(
        MaterialPageRoute(builder: (_) => const LoginScreen()),
        (_) => false,
      );
    };
  }

  @override
  Widget build(BuildContext context) {
    // Sprache oder Hell/Dunkel ändert sich → MaterialApp baut sich neu
    return ListenableBuilder(
      listenable: Listenable.merge([Language.notifier, ThemeSetting.notifier]),
      builder: (context, _) {
        final locale = Language.notifier.value;
        final themeMode = ThemeSetting.notifier.value;
        return MaterialApp(
          title: 'PHD Kontor',
          navigatorKey: navigatorKey,
          debugShowCheckedModeBanner: false,
          locale: locale,
          supportedLocales: Language.supported,
          localizationsDelegates: GlobalMaterialLocalizations.delegates,
          theme: AppTheme.light(),
          darkTheme: AppTheme.dark(),
          themeMode: themeMode,
          home: FutureBuilder<bool>(
            future: _loggedIn,
            builder: (context, snapshot) {
              if (snapshot.connectionState != ConnectionState.done) {
                return const Scaffold(
                  body: Center(child: CircularProgressIndicator()),
                );
              }
              if (snapshot.data == true) {
                return const HomeShell();
              }
              return const LoginScreen();
            },
          ),
        );
      },
    );
  }
}
