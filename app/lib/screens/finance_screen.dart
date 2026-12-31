import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/analysis.dart';
import '../theme/app_theme.dart';
import '../util/money.dart';
import '../widgets/category_icon.dart';
import 'loan_screen.dart';
import 'savings_screen.dart';

// FA1a Finanzanalyse: Monat wählen · Einnahmen/Ausgaben/frei verfügbar · Ausgaben nach Kategorie mit Vormonat ·
// feste Ausgaben + eigene Fixkosten bearbeiten · Empfehlungen mit "Sparplan anlegen" / "Kredit prüfen".
// Daten: GET /api/analysis und /api/fixed-costs (docs/api-finanzanalyse.md).
class FinanceScreen extends StatefulWidget {
  final ApiClient? api;
  const FinanceScreen({super.key, this.api});

  @override
  State<FinanceScreen> createState() => _FinanceScreenState();
}

class _FinanceScreenState extends State<FinanceScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  String? _month; // null = laufender Simulationsmonat
  late Future<Analysis> _analysis = _api.analysis();
  late Future<FixedCostList> _fixedCosts = _api.fixedCosts();

  S get s => S.of(context);

  void _show(String text) => ScaffoldMessenger.of(context)
    ..hideCurrentSnackBar() // neue Meldung sofort zeigen, nicht hinter der alten anstellen
    ..showSnackBar(SnackBar(content: Text(text)));

  void _reload() {
    setState(() {
      _analysis = _api.analysis(month: _month);
      _fixedCosts = _api.fixedCosts();
    });
  }

  // "2026-12" ± n Monate
  static String _shift(String month, int delta) {
    final y = int.parse(month.substring(0, 4));
    final m = int.parse(month.substring(5, 7)) - 1 + delta;
    final year = y + (m < 0 ? (m - 11) ~/ 12 : m ~/ 12);
    final mon = ((m % 12) + 12) % 12 + 1;
    return '$year-${mon.toString().padLeft(2, '0')}';
  }

  void _goTo(String month) {
    setState(() {
      _month = month;
      _analysis = _api.analysis(month: month);
    });
  }

  Future<void> _editFixedCost([FixedCost? existing]) async {
    final result = await showDialog<_FixedCostInput>(
      context: context,
      builder: (_) => _FixedCostDialog(api: _api, existing: existing),
    );
    if (result == null || !mounted) return;
    try {
      if (existing == null) {
        await _api.addFixedCost(result.name, result.cents, result.category);
      } else {
        await _api.updateFixedCost(existing.id, result.name, result.cents, result.category);
      }
      if (!mounted) return;
      _show(s.fixedCostSaved);
      _reload();
    } on ApiException catch (e) {
      if (mounted) _show(e.message);
    }
  }

  Future<void> _deleteFixedCost(FixedCost c) async {
    try {
      await _api.deleteFixedCost(c.id);
      if (!mounted) return;
      _show(s.fixedCostDeleted);
      _reload();
    } on ApiException catch (e) {
      if (mounted) _show(e.message);
    }
  }

  Future<void> _open(Widget screen) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
    if (mounted) _reload(); // neuer Sparplan oder Kredit ändert die festen Ausgaben
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(s.financeAnalysis)),
      body: FutureBuilder<Analysis>(
        future: _analysis,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) return Center(child: Text('${snap.error}'));
          final a = snap.data!;
          return RefreshIndicator(
            onRefresh: () async => _reload(),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(12, 8, 12, 24),
              children: [
                _monthBar(a),
                _summary(a),
                const SizedBox(height: 8),
                _categories(a),
                const SizedBox(height: 8),
                _fixed(a),
                const SizedBox(height: 8),
                _suggestions(a),
                Padding(
                  padding: const EdgeInsets.all(12),
                  child: Text(s.noFinancialAdvice,
                      key: const Key('noAdvice'), style: Theme.of(context).textTheme.bodySmall),
                ),
              ],
            ),
          );
        },
      ),
    );
  }

  Widget _monthBar(Analysis a) => Row(
        children: [
          IconButton(
            key: const Key('prevMonth'),
            icon: const Icon(Icons.chevron_left),
            onPressed: () => _goTo(_shift(a.month, -1)),
          ),
          Expanded(
            child: Text(
              a.complete ? a.label : '${a.label} (${s.preliminary})',
              key: const Key('monthLabel'),
              textAlign: TextAlign.center,
              style: Theme.of(context).textTheme.titleMedium,
            ),
          ),
          IconButton(
            key: const Key('nextMonth'),
            icon: const Icon(Icons.chevron_right),
            onPressed: a.complete ? () => _goTo(_shift(a.month, 1)) : null, // keine Zukunft
          ),
        ],
      );

  Widget _summary(Analysis a) {
    final max = [a.incomeCents, a.expensesCents, 1].reduce((x, y) => x > y ? x : y);
    Widget bar(String label, int cents, Color color, Key key) => Padding(
          padding: const EdgeInsets.symmetric(vertical: 4),
          child: Row(
            children: [
              SizedBox(width: 90, child: Text(label, overflow: TextOverflow.ellipsis)),
              Expanded(
                child: ClipRRect(
                  borderRadius: BorderRadius.circular(4),
                  child: LinearProgressIndicator(
                    value: cents / max,
                    minHeight: 12,
                    color: color,
                    backgroundColor: color.withValues(alpha: 0.12),
                  ),
                ),
              ),
              const SizedBox(width: 8),
              SizedBox(
                width: 104,
                child: Text(formatCents(cents), key: key, textAlign: TextAlign.right),
              ),
            ],
          ),
        );
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(s.freeAmount, style: Theme.of(context).textTheme.labelLarge),
            Text(
              formatCents(a.freeCents),
              key: const Key('freeAmount'),
              style: Theme.of(context).textTheme.headlineMedium?.copyWith(
                    color: a.freeCents < 0 ? Theme.of(context).colorScheme.error : null,
                    fontWeight: FontWeight.bold,
                  ),
            ),
            Text(s.freeAmountHint, style: Theme.of(context).textTheme.bodySmall),
            const SizedBox(height: 12),
            bar(s.faIncome, a.incomeCents, Colors.green, const Key('incomeValue')),
            bar(s.expenses, a.expensesCents, Colors.red, const Key('expensesValue')),
            if (a.savingsQuotePercent != null)
              Padding(
                padding: const EdgeInsets.only(top: 8),
                child: Text('${s.savingsQuote}: ${a.savingsQuotePercent!.toStringAsFixed(1).replaceAll('.', ',')} %'),
              ),
          ],
        ),
      ),
    );
  }

  Widget _categories(Analysis a) => Card(
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 8),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
                child: Text(s.expensesByCategory, style: Theme.of(context).textTheme.titleMedium),
              ),
              if (a.byCategory.isEmpty)
                Padding(padding: const EdgeInsets.all(16), child: Text(s.noExpenses))
              else
                for (final c in a.byCategory) _CategoryRow(c, key: Key('cat-${c.category}')),
            ],
          ),
        ),
      );

  Widget _fixed(Analysis a) {
    Widget row(String label, int cents, {bool bold = false}) => Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 2),
          child: Row(
            children: [
              Expanded(child: Text(label, style: bold ? const TextStyle(fontWeight: FontWeight.bold) : null)),
              Text(formatCents(cents), style: bold ? const TextStyle(fontWeight: FontWeight.bold) : null),
            ],
          ),
        );
    return Card(
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 8),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
              child: Text(s.fixedCostsTitle, style: Theme.of(context).textTheme.titleMedium),
            ),
            row(s.ownFixedCosts, a.ownFixedCents),
            row(s.subscriptions, a.subscriptionsCents),
            row(s.savingsRates, a.savingsRatesCents),
            row(s.loanRates, a.loanRatesCents),
            row(s.total, a.fixedTotalCents, bold: true),
            const Divider(),
            FutureBuilder<FixedCostList>(
              future: _fixedCosts,
              builder: (context, snap) {
                if (snap.connectionState != ConnectionState.done) {
                  return const Padding(padding: EdgeInsets.all(16), child: LinearProgressIndicator());
                }
                if (snap.hasError) return Padding(padding: const EdgeInsets.all(16), child: Text('${snap.error}'));
                final list = snap.data!.items;
                return Column(
                  children: [
                    if (list.isEmpty) Padding(padding: const EdgeInsets.all(16), child: Text(s.noFixedCosts)),
                    for (final c in list)
                      ListTile(
                        key: Key('fixed-${c.id}'),
                        leading: CategoryIcon(category: c.category),
                        title: Text(c.name, overflow: TextOverflow.ellipsis),
                        subtitle: Text(c.category),
                        trailing: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Text(formatCents(c.amountCents)),
                            IconButton(
                              key: Key('deleteFixed-${c.id}'),
                              tooltip: s.delete,
                              icon: const Icon(Icons.delete_outline),
                              onPressed: () => _deleteFixedCost(c),
                            ),
                          ],
                        ),
                        onTap: () => _editFixedCost(c),
                      ),
                    Align(
                      alignment: Alignment.centerLeft,
                      child: Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 8),
                        child: TextButton.icon(
                          key: const Key('addFixedCost'),
                          onPressed: () => _editFixedCost(),
                          icon: const Icon(Icons.add),
                          label: Text(s.addFixedCost),
                        ),
                      ),
                    ),
                  ],
                );
              },
            ),
          ],
        ),
      ),
    );
  }

  Widget _suggestions(Analysis a) {
    if (a.suggestions.isEmpty) return const SizedBox.shrink();
    return Card(
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 8),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
              child: Text(s.suggestionsTitle, style: Theme.of(context).textTheme.titleMedium),
            ),
            for (final sug in a.suggestions)
              ListTile(
                key: Key('sug-${sug.type}${sug.category == null ? '' : '-${sug.category}'}'),
                leading: Icon(_icon(sug.type)),
                title: Text(sug.text),
                subtitle: switch (sug.type) {
                  'SAVINGS_RATE' => Align(
                      alignment: Alignment.centerLeft,
                      child: TextButton(
                        key: const Key('createSavingsPlan'),
                        onPressed: () => _open(CreateSavingsScreen(api: _api, initialRateCents: sug.cents)),
                        child: Text(s.createSavingsPlan),
                      ),
                    ),
                  'MAX_LOAN_RATE' => Align(
                      alignment: Alignment.centerLeft,
                      child: TextButton(
                        key: const Key('checkLoan'),
                        onPressed: () => _open(LoanCalculatorScreen(
                          api: _api,
                          initialFixedCents: a.ownFixedCents,
                          initialOtherCents: a.subscriptionsCents,
                        )),
                        child: Text(s.checkLoan),
                      ),
                    ),
                  _ => null,
                },
              ),
          ],
        ),
      ),
    );
  }

  static IconData _icon(String type) => switch (type) {
        'SAVINGS_RATE' => Icons.savings_outlined,
        'MAX_LOAN_RATE' => Icons.request_quote_outlined,
        'CATEGORY_UP' => Icons.trending_up,
        'SUBSCRIPTIONS' => Icons.subscriptions_outlined,
        'EMERGENCY_FUND' => Icons.health_and_safety_outlined,
        'OVER_BUDGET' => Icons.warning_amber,
        _ => Icons.info_outline,
      };
}

class _CategoryRow extends StatelessWidget {
  final CategoryExpense c;
  const _CategoryRow(this.c, {super.key});

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    final color = AppColors.categoryColor(c.category);
    final change = c.changePercent;
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 6),
      child: Row(
        children: [
          CategoryIcon(category: c.category),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Expanded(child: Text(c.category, overflow: TextOverflow.ellipsis)),
                    Text(formatCents(c.cents), style: const TextStyle(fontWeight: FontWeight.w600)),
                  ],
                ),
                const SizedBox(height: 4),
                ClipRRect(
                  borderRadius: BorderRadius.circular(4),
                  child: LinearProgressIndicator(
                    value: c.percent / 100,
                    minHeight: 8,
                    color: color,
                    backgroundColor: color.withValues(alpha: 0.12),
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  [
                    '${c.percent.toStringAsFixed(1).replaceAll('.', ',')} %',
                    if (change != null)
                      '${change > 0 ? '▲' : change < 0 ? '▼' : '='} ${change.abs().toStringAsFixed(1).replaceAll('.', ',')} %',
                    s.previousMonthShort(formatCents(c.previousCents)),
                  ].join(' · '),
                  style: Theme.of(context).textTheme.bodySmall,
                  overflow: TextOverflow.ellipsis,
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _FixedCostInput {
  final String name;
  final int cents;
  final String category;
  const _FixedCostInput(this.name, this.cents, this.category);
}

// Dialog: Name, Betrag im Monat, Kategorie (Standard + eigene aus GET /api/categories)
class _FixedCostDialog extends StatefulWidget {
  final ApiClient api;
  final FixedCost? existing;
  const _FixedCostDialog({required this.api, this.existing});

  @override
  State<_FixedCostDialog> createState() => _FixedCostDialogState();
}

class _FixedCostDialogState extends State<_FixedCostDialog> {
  late final _name = TextEditingController(text: widget.existing?.name ?? '');
  late final _amount =
      TextEditingController(text: widget.existing == null ? '' : centsToInput(widget.existing!.amountCents));
  late String _category = widget.existing?.category ?? 'Wohnen';
  List<String> _categories = const ['Wohnen'];
  String? _error;

  @override
  void initState() {
    super.initState();
    _loadCategories();
  }

  Future<void> _loadCategories() async {
    try {
      final list = (await widget.api.categories()).map((c) => c.name).toList();
      if (!mounted || list.isEmpty) return;
      setState(() {
        _categories = list.contains(_category) ? list : [_category, ...list];
      });
    } catch (_) {
      // ohne Liste bleibt die aktuelle Kategorie wählbar
    }
  }

  @override
  void dispose() {
    _name.dispose();
    _amount.dispose();
    super.dispose();
  }

  void _save() {
    final s = S.of(context);
    final cents = parseEuro(_amount.text);
    if (_name.text.trim().isEmpty || cents == null || cents <= 0) {
      setState(() => _error = s.invalidAmount);
      return;
    }
    Navigator.of(context).pop(_FixedCostInput(_name.text.trim(), cents, _category));
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return AlertDialog(
      title: Text(widget.existing == null ? s.addFixedCost : s.editFixedCost),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(
              key: const Key('fixedName'),
              controller: _name,
              maxLength: 60,
              decoration: InputDecoration(labelText: s.name),
            ),
            TextField(
              key: const Key('fixedAmount'),
              controller: _amount,
              keyboardType: const TextInputType.numberWithOptions(decimal: true),
              decoration: InputDecoration(labelText: s.amountPerMonth, suffixText: '€', errorText: _error),
            ),
            const SizedBox(height: 8),
            DropdownButtonFormField<String>(
              key: const Key('fixedCategory'),
              initialValue: _category,
              isExpanded: true,
              decoration: InputDecoration(labelText: s.category),
              items: [for (final c in _categories) DropdownMenuItem(value: c, child: Text(c))],
              onChanged: (v) => setState(() => _category = v ?? _category),
            ),
          ],
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: Text(s.cancel)),
        FilledButton(key: const Key('fixedSave'), onPressed: _save, child: Text(s.save)),
      ],
    );
  }
}
