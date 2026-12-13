import 'package:flutter/material.dart';

import '../l10n/language.dart';

// Umschalter DE | EN – wirkt sofort in der ganzen App
class LanguageSwitch extends StatelessWidget {
  const LanguageSwitch({super.key});

  @override
  Widget build(BuildContext context) {
    return ValueListenableBuilder<Locale>(
      valueListenable: Language.notifier,
      builder: (context, locale, _) => SegmentedButton<String>(
        showSelectedIcon: false,
        segments: const [
          ButtonSegment(value: 'de', label: Text('DE')),
          ButtonSegment(value: 'en', label: Text('EN')),
        ],
        selected: {locale.languageCode},
        onSelectionChanged: (s) => Language.set(s.first),
      ),
    );
  }
}
