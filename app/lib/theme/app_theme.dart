import 'package:flutter/material.dart';

// Design der App: Hell und Dunkel, mehr Farbe, größere Zahlen.
// Farben NIE fest in Screens eintippen (kein Colors.white / Colors.green), sondern:
//   Theme.of(context).colorScheme.…   oder   AppColors.of(context).income / .expense
class AppTheme {
  static const seed = Color(0xFF1F6B52); // PHD-Grün

  static ThemeData light() => _build(Brightness.light);

  static ThemeData dark() => _build(Brightness.dark);

  static ThemeData _build(Brightness brightness) {
    final dark = brightness == Brightness.dark;
    final scheme = ColorScheme.fromSeed(
      seedColor: seed,
      brightness: brightness,
      secondary: dark
          ? const Color(0xFF7FB8FF)
          : const Color(0xFF1565C0), // Blau als zweite Farbe
      tertiary: dark
          ? const Color(0xFFFFB86B)
          : const Color(0xFFE65100), // Orange als Akzent
    );
    final base = ThemeData(useMaterial3: true, colorScheme: scheme);
    return base.copyWith(
      scaffoldBackgroundColor: dark
          ? const Color(0xFF101413)
          : const Color(0xFFF6F8F7),
      appBarTheme: const AppBarTheme(centerTitle: true),
      cardTheme: base.cardTheme.copyWith(elevation: dark ? 1 : 2),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: scheme.surfaceContainerHighest,
        border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
      ),
      // größere Schrift: kleine Zahlen (Datum, IBAN, Prozent) mind. 14, normale Texte 16
      textTheme: base.textTheme.copyWith(
        bodySmall: base.textTheme.bodySmall?.copyWith(fontSize: 14),
        bodyMedium: base.textTheme.bodyMedium?.copyWith(fontSize: 16),
        bodyLarge: base.textTheme.bodyLarge?.copyWith(fontSize: 17),
        labelSmall: base.textTheme.labelSmall?.copyWith(fontSize: 13),
        labelMedium: base.textTheme.labelMedium?.copyWith(fontSize: 14),
        titleMedium: base.textTheme.titleMedium?.copyWith(
          fontSize: 18,
          fontWeight: FontWeight.w600,
        ),
      ),
      listTileTheme: ListTileThemeData(
        titleTextStyle: base.textTheme.bodyLarge?.copyWith(
          fontSize: 17,
          color: scheme.onSurface,
        ),
        subtitleTextStyle: base.textTheme.bodyMedium?.copyWith(
          fontSize: 15,
          color: scheme.onSurfaceVariant,
        ),
      ),
      extensions: [dark ? AppColors.darkColors : AppColors.lightColors],
    );
  }

  // Gleiche Farben auch als AppTheme.… (so steht es in den PDFs von David: UM1, GK3, KA1a)
  static Color amountColor(BuildContext context, int cents) =>
      cents >= 0 ? AppColors.of(context).income : AppColors.of(context).expense;

  static Color accountColor(String type) => AppColors.accountGradient(type).first;

  static Icon categoryIcon(String? category) =>
      Icon(AppColors.categoryIcon(category), color: AppColors.categoryColor(category));
}

// Kurzformen für die Screens (UM1, GK3, KR2 …):
//   amountColor(context, cents) → grün (rein) / rot (raus)
//   accountColor('SUB')         → Hauptfarbe der Kontoart
Color amountColor(BuildContext context, int cents) =>
    cents >= 0 ? AppColors.of(context).income : AppColors.of(context).expense;

Color accountColor(String type) => AppColors.accountGradient(type).first;

// Zusätzliche Farben, die es im ColorScheme nicht gibt – passen sich hell/dunkel an
class AppColors extends ThemeExtension<AppColors> {
  final Color income; // Geld kommt rein
  final Color expense; // Geld geht raus

  const AppColors({required this.income, required this.expense});

  static const lightColors = AppColors(
    income: Color(0xFF1B7F3B),
    expense: Color(0xFFC62828),
  );
  static const darkColors = AppColors(
    income: Color(0xFF6EE7A0),
    expense: Color(0xFFFF8A80),
  );

  static AppColors of(BuildContext context) =>
      Theme.of(context).extension<AppColors>() ?? lightColors;

  // Kontokarte: jeder Kontotyp hat eigene Farben (Verlauf)
  static List<Color> accountGradient(String type) => switch (type) {
    'MAIN' => const [Color(0xFF1F6B52), Color(0xFF2E9C76)],
    'SAVINGS' => const [Color(0xFF1565C0), Color(0xFF42A5F5)],
    'SUB' => const [Color(0xFF6A1B9A), Color(0xFFAB47BC)],
    'LOAN' => const [Color(0xFFBF360C), Color(0xFFFF7043)],
    _ => const [Color(0xFF37474F), Color(0xFF78909C)],
  };

  // Kategorie → Farbe + Icon (Umsätze, später Auswertung KA1)
  static Color categoryColor(String? category) => switch (category) {
    'Lebensmittel' => const Color(0xFF43A047),
    'Shopping' => const Color(0xFFEC407A),
    'Abonnements' => const Color(0xFF7E57C2),
    'Wohnen' => const Color(0xFF8D6E63),
    'Mobilität' => const Color(0xFF29B6F6),
    'Freizeit' => const Color(0xFFFFA726),
    'Sparen' => const Color(0xFF26A69A),
    'Kredit' => const Color(0xFFEF5350),
    'Einnahmen' => const Color(0xFF66BB6A),
    _ => const Color(0xFF90A4AE),
  };

  static IconData categoryIcon(String? category) => switch (category) {
    'Lebensmittel' => Icons.shopping_basket,
    'Shopping' => Icons.shopping_bag,
    'Abonnements' => Icons.subscriptions,
    'Wohnen' => Icons.home,
    'Mobilität' => Icons.directions_car,
    'Freizeit' => Icons.sports_esports,
    'Sparen' => Icons.savings,
    'Kredit' => Icons.account_balance,
    'Einnahmen' => Icons.payments,
    _ => Icons.swap_horiz,
  };

  @override
  AppColors copyWith({Color? income, Color? expense}) => AppColors(
    income: income ?? this.income,
    expense: expense ?? this.expense,
  );

  @override
  AppColors lerp(AppColors? other, double t) => other == null
      ? this
      : AppColors(
          income: Color.lerp(income, other.income, t)!,
          expense: Color.lerp(expense, other.expense, t)!,
        );
}
