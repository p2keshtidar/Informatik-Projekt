import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

// Hell / Dunkel / wie das Gerät – gespeichert in shared_preferences (wie die Sprache)
class ThemeSetting {
  static const _key = 'theme_mode';
  static final notifier = ValueNotifier<ThemeMode>(ThemeMode.system);

  static Future<void> load() async {
    final prefs = await SharedPreferences.getInstance();
    notifier.value = ThemeMode.values.firstWhere(
      (m) => m.name == prefs.getString(_key),
      orElse: () => ThemeMode.system,
    );
  }

  static Future<void> set(ThemeMode mode) async {
    notifier.value = mode;
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_key, mode.name);
  }
}
