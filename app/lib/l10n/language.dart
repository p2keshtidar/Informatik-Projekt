import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

// Gewählte Sprache der App (Deutsch oder Englisch), gespeichert in shared_preferences.
// Ein Tipp auf DE | EN ändert den Wert, alle Screens bauen sich sofort neu – ohne Neustart.
class Language {
  static const _key = 'language';
  static final notifier = ValueNotifier<Locale>(const Locale('de'));

  static const supported = [Locale('de'), Locale('en')];

  // beim App-Start einmal aufrufen (main.dart)
  static Future<void> load() async {
    final prefs = await SharedPreferences.getInstance();
    notifier.value = Locale(prefs.getString(_key) ?? 'de');
  }

  static Future<void> set(String code) async {
    notifier.value = Locale(code);
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_key, code);
  }
}

// Steht ganz oben über der MaterialApp. Jeder Screen, der S.of(context) benutzt,
// hängt davon ab und wird beim Umschalten automatisch neu gebaut.
class LanguageScope extends InheritedNotifier<ValueNotifier<Locale>> {
  LanguageScope({super.key, required super.child}) : super(notifier: Language.notifier);
}
