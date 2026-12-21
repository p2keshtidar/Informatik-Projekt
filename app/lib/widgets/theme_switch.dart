import 'package:flutter/material.dart';

import '../l10n/strings.dart';
import '../theme/theme_setting.dart';

// Umschalter Hell | Dunkel | System – wirkt sofort in der ganzen App
class ThemeSwitch extends StatelessWidget {
  const ThemeSwitch({super.key});

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return ValueListenableBuilder<ThemeMode>(
      valueListenable: ThemeSetting.notifier,
      builder: (context, mode, _) => SegmentedButton<ThemeMode>(
        showSelectedIcon: false,
        segments: [
          ButtonSegment(
            value: ThemeMode.light,
            icon: const Icon(Icons.light_mode),
            tooltip: s.themeLight,
          ),
          ButtonSegment(
            value: ThemeMode.dark,
            icon: const Icon(Icons.dark_mode),
            tooltip: s.themeDark,
          ),
          ButtonSegment(
            value: ThemeMode.system,
            icon: const Icon(Icons.phone_android),
            tooltip: s.themeSystem,
          ),
        ],
        selected: {mode},
        onSelectionChanged: (m) => ThemeSetting.set(m.first),
      ),
    );
  }
}
