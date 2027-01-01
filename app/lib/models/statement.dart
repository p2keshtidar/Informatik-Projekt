// §7 Kontoauszüge – GET /api/accounts/{id}/statements (docs/api-kontoauszug.md)
class StatementMonth {
  final String month; // "2026-12"
  final String label; // "Dezember 2026" (vom Server, deutsch)
  final bool complete; // false = laufender Monat → Auszug ist vorläufig

  const StatementMonth({required this.month, required this.label, required this.complete});

  int get year => int.parse(month.substring(0, 4));
  int get monthNumber => int.parse(month.substring(5, 7));

  factory StatementMonth.fromJson(Map<String, dynamic> json) => StatementMonth(
    month: json['month'] as String,
    label: json['label'] as String,
    complete: json['complete'] as bool? ?? true,
  );
}
