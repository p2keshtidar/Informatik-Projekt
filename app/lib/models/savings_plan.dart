// Sparplan mit Musterdepot (Antwort von /api/savings)
class SavingsPlan {
  final int id;
  final String name;
  final int targetCents;
  final DateTime targetDate;
  final int monthlyRateCents;
  final int executionDay;
  final String riskLevel;
  final int savedCents;
  final int depotValueCents;
  final int totalCents;
  final int progressPercent;
  final List<FundPosition> positions;

  const SavingsPlan({
    required this.id,
    required this.name,
    required this.targetCents,
    required this.targetDate,
    required this.monthlyRateCents,
    required this.executionDay,
    required this.riskLevel,
    required this.savedCents,
    required this.depotValueCents,
    required this.totalCents,
    required this.progressPercent,
    required this.positions,
  });

  factory SavingsPlan.fromJson(Map<String, dynamic> json) => SavingsPlan(
        id: json['id'] as int,
        name: json['name'] as String,
        targetCents: json['targetCents'] as int,
        targetDate: DateTime.parse(json['targetDate'] as String),
        monthlyRateCents: json['monthlyRateCents'] as int,
        executionDay: json['executionDay'] as int,
        riskLevel: json['riskLevel'] as String,
        savedCents: json['savedCents'] as int,
        depotValueCents: json['depotValueCents'] as int,
        totalCents: json['totalCents'] as int,
        progressPercent: json['progressPercent'] as int,
        positions: (json['positions'] as List)
            .map((e) => FundPosition.fromJson(e as Map<String, dynamic>))
            .toList(),
      );
}

// Fondsanteile im Musterdepot
class FundPosition {
  final String fundName;
  final double units;
  final int priceCents;
  final int valueCents;

  const FundPosition({
    required this.fundName,
    required this.units,
    required this.priceCents,
    required this.valueCents,
  });

  factory FundPosition.fromJson(Map<String, dynamic> json) => FundPosition(
        fundName: json['fundName'] as String,
        units: (json['units'] as num).toDouble(),
        priceCents: json['priceCents'] as int,
        valueCents: json['valueCents'] as int,
      );
}

// Prognose (Antwort von /api/savings/forecast)
class SavingsForecast {
  final int months;
  final DateTime targetDate;
  final int projectedCents;

  const SavingsForecast(
      {required this.months, required this.targetDate, required this.projectedCents});

  factory SavingsForecast.fromJson(Map<String, dynamic> json) => SavingsForecast(
        months: json['months'] as int,
        targetDate: DateTime.parse(json['targetDate'] as String),
        projectedCents: json['projectedCents'] as int,
      );
}

// Risikostufen wie im Backend, mit Text für die Anzeige
const riskLevels = {
  'CAUTIOUS': 'Vorsichtig (10 % Depot)',
  'BALANCED': 'Ausgewogen (30 % Depot)',
  'BOLD': 'Mutig (60 % Depot)',
};
