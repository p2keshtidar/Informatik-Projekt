// FA1 Finanzanalyse – GET /api/analysis und /api/fixed-costs (docs/api-finanzanalyse.md)

class FixedCost {
  final int id;
  final String name;
  final int amountCents;
  final String category;

  const FixedCost({required this.id, required this.name, required this.amountCents, required this.category});

  factory FixedCost.fromJson(Map<String, dynamic> json) => FixedCost(
        id: json['id'] as int,
        name: json['name'] as String,
        amountCents: json['amountCents'] as int,
        category: json['category'] as String,
      );
}

class FixedCostList {
  final List<FixedCost> items;
  final int totalCents;

  const FixedCostList(this.items, this.totalCents);

  factory FixedCostList.fromJson(Map<String, dynamic> json) => FixedCostList(
        (json['items'] as List).map((e) => FixedCost.fromJson(e as Map<String, dynamic>)).toList(),
        json['totalCents'] as int,
      );
}

class CategoryExpense {
  final String category;
  final int cents;
  final double percent;
  final int previousCents;
  final double? changePercent; // null = im Vormonat nichts

  const CategoryExpense(this.category, this.cents, this.percent, this.previousCents, this.changePercent);

  factory CategoryExpense.fromJson(Map<String, dynamic> j) => CategoryExpense(
        j['category'] as String,
        j['cents'] as int,
        (j['percent'] as num).toDouble(),
        j['previousCents'] as int,
        (j['changePercent'] as num?)?.toDouble(),
      );
}

class Suggestion {
  final String type; // SAVINGS_RATE, MAX_LOAN_RATE, CATEGORY_UP, SUBSCRIPTIONS, EMERGENCY_FUND, OVER_BUDGET, SET_SALARY
  final int? cents;
  final String? category;
  final String text;

  const Suggestion(this.type, this.cents, this.category, this.text);

  factory Suggestion.fromJson(Map<String, dynamic> j) =>
      Suggestion(j['type'] as String, j['cents'] as int?, j['category'] as String?, j['text'] as String);
}

class Analysis {
  final String month; // "2026-12"
  final String label; // "Dezember 2026"
  final bool complete;
  final int salaryCents;
  final int incomeCents;
  final int expensesCents;
  final int previousExpensesCents;
  final List<CategoryExpense> byCategory;
  final int ownFixedCents;
  final int subscriptionsCents;
  final int savingsRatesCents;
  final int loanRatesCents;
  final int fixedTotalCents;
  final int freeCents;
  final double? savingsQuotePercent;
  final int balanceCents;
  final List<Suggestion> suggestions;

  const Analysis({
    required this.month,
    required this.label,
    required this.complete,
    required this.salaryCents,
    required this.incomeCents,
    required this.expensesCents,
    required this.previousExpensesCents,
    required this.byCategory,
    required this.ownFixedCents,
    required this.subscriptionsCents,
    required this.savingsRatesCents,
    required this.loanRatesCents,
    required this.fixedTotalCents,
    required this.freeCents,
    required this.savingsQuotePercent,
    required this.balanceCents,
    required this.suggestions,
  });

  Suggestion? suggestion(String type) {
    for (final s in suggestions) {
      if (s.type == type) return s;
    }
    return null;
  }

  factory Analysis.fromJson(Map<String, dynamic> j) {
    final income = j['income'] as Map<String, dynamic>;
    final expenses = j['expenses'] as Map<String, dynamic>;
    final fixed = j['fixed'] as Map<String, dynamic>;
    return Analysis(
      month: j['month'] as String,
      label: j['label'] as String,
      complete: j['complete'] as bool,
      salaryCents: j['salaryCents'] as int,
      incomeCents: income['totalCents'] as int,
      expensesCents: expenses['totalCents'] as int,
      previousExpensesCents: expenses['previousTotalCents'] as int,
      byCategory: (expenses['byCategory'] as List)
          .map((e) => CategoryExpense.fromJson(e as Map<String, dynamic>))
          .toList(),
      ownFixedCents: fixed['ownCents'] as int,
      subscriptionsCents: fixed['subscriptionsCents'] as int,
      savingsRatesCents: fixed['savingsRatesCents'] as int,
      loanRatesCents: fixed['loanRatesCents'] as int,
      fixedTotalCents: fixed['totalCents'] as int,
      freeCents: j['freeCents'] as int,
      savingsQuotePercent: (j['savingsQuotePercent'] as num?)?.toDouble(),
      balanceCents: j['balanceCents'] as int,
      suggestions: (j['suggestions'] as List).map((e) => Suggestion.fromJson(e as Map<String, dynamic>)).toList(),
    );
  }
}
