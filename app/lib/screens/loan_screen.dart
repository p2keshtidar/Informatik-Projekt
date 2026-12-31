import 'package:flutter/material.dart';
import 'package:uuid/uuid.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/loan.dart';
import '../theme/app_theme.dart';
import '../util/money.dart';
import '../widgets/amount_text.dart';

String _purposeText(S s, String purpose) => switch (purpose) {
      'CAR' => s.purposeCar,
      'HOME' => s.purposeHome,
      _ => s.purposeOther,
    };

IconData _purposeIcon(String purpose) => switch (purpose) {
      'CAR' => Icons.directions_car_outlined,
      'HOME' => Icons.home_outlined,
      _ => Icons.request_quote_outlined,
    };

String _date(DateTime d) => '${d.day}.${d.month}.${d.year}';

// §3.4 Kredite: Liste → Rechner → Detail mit Tilgungsplan
class LoansScreen extends StatefulWidget {
  final ApiClient? api;
  const LoansScreen({super.key, this.api});

  @override
  State<LoansScreen> createState() => _LoansScreenState();
}

class _LoansScreenState extends State<LoansScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  late Future<List<Loan>> _loans = _api.loans();

  Future<void> _open(Widget screen) async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
    if (!mounted) return;
    setState(() {
      _loans = _api.loans();
    });
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return Scaffold(
      appBar: AppBar(title: Text(s.loans)),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => _open(LoanCalculatorScreen(api: _api)),
        icon: const Icon(Icons.add),
        label: Text(s.newLoan),
      ),
      body: FutureBuilder<List<Loan>>(
        future: _loans,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) return Center(child: Text('${snap.error}'));
          final loans = snap.data!;
          if (loans.isEmpty) return Center(child: Text(s.noLoans));
          return ListView(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 88),
            children: [
              for (final loan in loans)
                Card(
                  child: ListTile(
                    leading: CircleAvatar(child: Icon(_purposeIcon(loan.purpose))),
                    title: Text('${_purposeText(s, loan.purpose)} · ${formatCents(loan.principalCents)}'),
                    subtitle: Text(loan.paidOff
                        ? s.paidOff
                        : '${s.remainingDebt} ${formatCents(loan.remainingCents)}'
                            '${loan.nextDueDate == null ? '' : ' · ${s.nextDue} ${_date(loan.nextDueDate!)}'}'),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () => _open(LoanDetailScreen(loanId: loan.id, api: _api)),
                  ),
                ),
            ],
          );
        },
      ),
    );
  }
}

class LoanCalculatorScreen extends StatefulWidget {
  final ApiClient? api;
  // FA1a: aus der Finanzanalyse vorausgefüllt (Fixausgaben = eigene Fixkosten, Sonstige = Abos)
  final int? initialFixedCents;
  final int? initialOtherCents;
  const LoanCalculatorScreen({super.key, this.api, this.initialFixedCents, this.initialOtherCents});

  @override
  State<LoanCalculatorScreen> createState() => _LoanCalculatorScreenState();
}

class _LoanCalculatorScreenState extends State<LoanCalculatorScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  final _amount = TextEditingController();
  final _months = TextEditingController(text: '24');
  late final _fixed = TextEditingController(text: centsToInput(widget.initialFixedCents ?? 0));
  late final _other = TextEditingController(text: centsToInput(widget.initialOtherCents ?? 0));
  String _purpose = 'CAR';
  LoanOffer? _offer;
  String? _error;
  bool _busy = false;
  // pro Antrag ein Schlüssel → doppelt tippen gibt trotzdem nur einen Kredit
  final _key = const Uuid().v4();

  // Selbstauskunft für den Server, null wenn eine Eingabe keine Zahl ist
  Map<String, dynamic>? _input() {
    final amount = parseEuro(_amount.text);
    final months = int.tryParse(_months.text.trim());
    final fixed = parseEuro(_fixed.text);
    final other = parseEuro(_other.text);
    if (amount == null || months == null || fixed == null || other == null) return null;
    return {
      'purpose': _purpose,
      'amountCents': amount,
      'termMonths': months,
      'fixedExpensesCents': fixed,
      'otherObligationsCents': other,
    };
  }

  Future<void> _calculate() async {
    final input = _input();
    if (input == null) {
      setState(() => _error = S.of(context).invalidAmount);
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      _offer = await _api.loanOffer(input);
    } on ApiException catch (e) {
      _error = e.message;
    }
    if (mounted) setState(() => _busy = false);
  }

  Future<void> _contract() async {
    setState(() => _busy = true);
    try {
      final loan = await _api.createLoan({..._input()!, 'idempotencyKey': _key});
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(S.of(context).loanPaidOut)));
      Navigator.of(context)
          .pushReplacement(MaterialPageRoute(builder: (_) => LoanDetailScreen(loanId: loan.id, api: _api)));
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _error = e.message;
        _busy = false;
      });
    }
  }

  @override
  void initState() {
    super.initState();
    if (widget.initialFixedCents == null) _prefillFixedCosts();
  }

  // FA1a: gespeicherte Fixkosten als Fixausgaben eintragen, solange der Nutzer noch nichts geändert hat
  Future<void> _prefillFixedCosts() async {
    try {
      final total = (await _api.fixedCosts()).totalCents;
      if (!mounted || total == 0 || _fixed.text != centsToInput(0)) return;
      setState(() {
        _fixed.text = centsToInput(total);
        _offer = null;
      });
    } catch (_) {
      // ohne Fixkosten geht der Rechner trotzdem
    }
  }

  // andere Eingabe → altes Angebot passt nicht mehr
  void _changed() {
    if (_offer != null) setState(() => _offer = null);
  }

  Widget _field(String key, TextEditingController controller, String label, {String? suffix}) => Padding(
        padding: const EdgeInsets.only(bottom: 12),
        child: TextField(
          key: Key(key),
          controller: controller,
          onChanged: (_) => _changed(),
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          decoration: InputDecoration(labelText: label, suffixText: suffix, border: const OutlineInputBorder()),
        ),
      );

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    final offer = _offer;
    return Scaffold(
      appBar: AppBar(title: Text(s.newLoan)),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          SegmentedButton<String>(
            segments: [
              for (final p in ['CAR', 'HOME', 'OTHER'])
                ButtonSegment(value: p, icon: Icon(_purposeIcon(p)), label: Text(_purposeText(s, p))),
            ],
            selected: {_purpose},
            showSelectedIcon: false,
            onSelectionChanged: (selected) {
              setState(() => _purpose = selected.first);
              _changed();
            },
          ),
          const SizedBox(height: 16),
          _field('amount', _amount, s.loanAmount, suffix: '€'),
          _field('months', _months, s.termMonths),
          _field('fixed', _fixed, s.fixedExpenses, suffix: '€'),
          _field('other', _other, s.otherObligations, suffix: '€'),
          FilledButton.tonalIcon(
            key: const Key('calculate'),
            onPressed: _busy ? null : _calculate,
            icon: const Icon(Icons.calculate_outlined),
            label: Text(s.calculate),
          ),
          if (_error != null)
            Padding(
              padding: const EdgeInsets.only(top: 12),
              child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
            ),
          if (offer != null) ...[
            const SizedBox(height: 16),
            _OfferCard(offer: offer),
            const SizedBox(height: 12),
            FilledButton(
              key: const Key('contract'),
              onPressed: offer.affordable && !_busy ? _contract : null,
              child: Text(s.contractLoan),
            ),
          ],
        ],
      ),
    );
  }
}

// Angebot mit der ganzen Rechnung (§3.4 "nachvollziehbar")
class _OfferCard extends StatelessWidget {
  final LoanOffer offer;
  const _OfferCard({required this.offer});

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    final a = offer.affordability;
    final ok = offer.affordable;
    final color = ok ? amountColor(context, 1) : Theme.of(context).colorScheme.error;

    Widget row(String label, int cents, {bool minus = false, bool bold = false}) {
      final style = TextStyle(fontWeight: bold ? FontWeight.bold : null);
      return Padding(
        padding: const EdgeInsets.symmetric(vertical: 2),
        child: Row(children: [
          Expanded(child: Text(label, style: style)),
          Text('${minus ? '− ' : ''}${formatCents(cents)}', style: style),
        ]),
      );
    }

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(offer.bankName, style: Theme.of(context).textTheme.titleMedium),
            Text('${s.interestRate} ${offer.interestRate.toStringAsFixed(2).replaceAll('.', ',')} % p. a.'),
            const Divider(height: 24),
            row(s.income, a.incomeCents),
            row(s.fixedExpenses, a.fixedExpensesCents, minus: true),
            row(s.savingsRates, a.savingsRatesCents, minus: true),
            row(s.loanRates, a.loanRatesCents, minus: true),
            row(s.otherObligations, a.otherObligationsCents, minus: true),
            const Divider(height: 24),
            row(s.freeAmount, a.freeCents, bold: true),
            row(s.maxRate, a.maxRateCents),
            const SizedBox(height: 8),
            Row(children: [
              Expanded(child: Text(s.monthlyRate, style: const TextStyle(fontWeight: FontWeight.bold))),
              AmountText(-offer.monthlyRateCents),
            ]),
            row(s.totalInterest, offer.totalInterestCents),
            const SizedBox(height: 12),
            Container(
              padding: const EdgeInsets.all(12),
              decoration: BoxDecoration(
                color: color.withValues(alpha: 0.12),
                borderRadius: BorderRadius.circular(12),
              ),
              child: Row(children: [
                Icon(ok ? Icons.check_circle : Icons.cancel, color: color),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    ok ? s.affordable : (offer.reason ?? s.notAffordable),
                    style: TextStyle(fontWeight: FontWeight.bold, color: color),
                  ),
                ),
              ]),
            ),
          ],
        ),
      ),
    );
  }
}

class LoanDetailScreen extends StatelessWidget {
  final int loanId;
  final ApiClient? api;
  const LoanDetailScreen({super.key, required this.loanId, this.api});

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return Scaffold(
      appBar: AppBar(title: Text(s.loans)),
      body: FutureBuilder<Loan>(
        future: (api ?? ApiClient()).loan(loanId),
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) return Center(child: Text('${snap.error}'));
          final loan = snap.data!;
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: CircleAvatar(child: Icon(_purposeIcon(loan.purpose))),
                title: Text(_purposeText(s, loan.purpose), style: Theme.of(context).textTheme.titleLarge),
                subtitle: Text('${loan.bankName} · ${formatCents(loan.principalCents)}'),
              ),
              const SizedBox(height: 8),
              Text(s.remainingDebt),
              AmountText(-loan.remainingCents, fontSize: 28),
              const SizedBox(height: 12),
              // Fortschritt: wie viele Raten schon bezahlt sind
              ClipRRect(
                borderRadius: BorderRadius.circular(4),
                child: LinearProgressIndicator(value: loan.paidInstallments / loan.termMonths, minHeight: 8),
              ),
              const SizedBox(height: 4),
              Text('${s.installmentsPaid(loan.paidInstallments, loan.termMonths)} · '
                  '${s.monthlyRate} ${formatCents(loan.monthlyRateCents)}'),
              const SizedBox(height: 16),
              Text(s.repaymentPlan, style: Theme.of(context).textTheme.titleMedium),
              for (final rate in loan.installments)
                ListTile(
                  dense: true,
                  leading: Icon(rate.paid ? Icons.check_circle : Icons.schedule,
                      color: rate.paid ? amountColor(context, 1) : null),
                  title: Text('${rate.number}. · ${_date(rate.dueDate)} · ${formatCents(rate.totalCents)}'),
                  subtitle: Text('${s.principal} ${formatCents(rate.principalCents)} · '
                      '${s.interest} ${formatCents(rate.interestCents)}'),
                ),
            ],
          );
        },
      ),
    );
  }
}
