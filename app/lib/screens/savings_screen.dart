import 'dart:async';

import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../models/savings_plan.dart';
import '../util/money.dart';

// §3.2 Sparpläne: Liste, anlegen mit Prognose, Detail mit Fondsanteilen und Auflösen
class SavingsScreen extends StatefulWidget {
  final ApiClient? api;
  const SavingsScreen({super.key, this.api});

  @override
  State<SavingsScreen> createState() => _SavingsScreenState();
}

class _SavingsScreenState extends State<SavingsScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  late Future<List<SavingsPlan>> _plans = _api.savings();

  void _reload() {
    setState(() {
      _plans = _api.savings();
    });
  }

  Future<void> _open(Widget screen) async {
    final changed =
        await Navigator.of(context).push<bool>(MaterialPageRoute(builder: (_) => screen));
    if (changed == true) _reload();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Sparpläne')),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => _open(CreateSavingsScreen(api: _api)),
        icon: const Icon(Icons.add),
        label: const Text('Neuer Sparplan'),
      ),
      body: FutureBuilder<List<SavingsPlan>>(
        future: _plans,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snapshot.hasError) return Center(child: Text('${snapshot.error}'));
          final plans = snapshot.data!;
          if (plans.isEmpty) return const Center(child: Text('Noch kein Sparplan'));
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              for (final p in plans)
                Card(
                  child: ListTile(
                    title: Text(p.name),
                    subtitle: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        const SizedBox(height: 6),
                        LinearProgressIndicator(value: p.progressPercent / 100),
                        const SizedBox(height: 6),
                        Text('${formatCents(p.totalCents)} von ${formatCents(p.targetCents)} '
                            '· Spar ${formatCents(p.savedCents)} · Depot ${formatCents(p.depotValueCents)}'),
                      ],
                    ),
                    trailing: Text('${p.progressPercent} %'),
                    onTap: () => _open(SavingsDetailScreen(plan: p, api: _api)),
                  ),
                ),
            ],
          );
        },
      ),
    );
  }
}

// Neuer Sparplan: Prognose wird beim Tippen neu gerechnet
class CreateSavingsScreen extends StatefulWidget {
  final ApiClient? api;
  final int? initialRateCents; // FA1a: empfohlene Sparrate aus der Finanzanalyse
  const CreateSavingsScreen({super.key, this.api, this.initialRateCents});

  @override
  State<CreateSavingsScreen> createState() => _CreateSavingsScreenState();
}

class _CreateSavingsScreenState extends State<CreateSavingsScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  final _name = TextEditingController();
  final _target = TextEditingController();
  late final _rate =
      TextEditingController(text: widget.initialRateCents == null ? '' : centsToInput(widget.initialRateCents!));
  int _day = 1;
  String _risk = 'BALANCED';
  Timer? _debounce;
  SavingsForecast? _forecast;
  String? _error;
  bool _saving = false;

  @override
  void dispose() {
    _debounce?.cancel();
    _name.dispose();
    _target.dispose();
    _rate.dispose();
    super.dispose();
  }

  // 400 ms nach der letzten Eingabe die Prognose holen
  void _changed() {
    _debounce?.cancel();
    _debounce = Timer(const Duration(milliseconds: 400), _updateForecast);
  }

  Future<void> _updateForecast() async {
    final target = parseEuro(_target.text);
    final rate = parseEuro(_rate.text);
    if (target == null || rate == null || rate <= 0) {
      setState(() => _forecast = null);
      return;
    }
    try {
      final f = await _api.forecast(targetCents: target, rateCents: rate, risk: _risk, day: _day);
      if (mounted) {
        setState(() {
          _forecast = f;
          _error = null;
        });
      }
    } on ApiException catch (e) {
      if (mounted) {
        setState(() {
          _forecast = null;
          _error = e.message;
        });
      }
    }
  }

  Future<void> _save() async {
    final target = parseEuro(_target.text);
    final rate = parseEuro(_rate.text);
    if (_name.text.trim().isEmpty || target == null || rate == null) {
      setState(() => _error = 'Bitte Sparzweck, Zielbetrag und Rate eingeben');
      return;
    }
    setState(() => _saving = true);
    try {
      await _api.createSavings(
          name: _name.text.trim(), targetCents: target, rateCents: rate, risk: _risk, day: _day);
      if (mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final f = _forecast;
    return Scaffold(
      appBar: AppBar(title: const Text('Neuer Sparplan')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          TextField(
            key: const Key('name'),
            controller: _name,
            decoration: const InputDecoration(labelText: 'Sparzweck, z. B. Urlaub'),
          ),
          const SizedBox(height: 12),
          TextField(
            key: const Key('target'),
            controller: _target,
            onChanged: (_) => _changed(),
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            decoration: const InputDecoration(labelText: 'Zielbetrag in €'),
          ),
          const SizedBox(height: 12),
          TextField(
            key: const Key('rate'),
            controller: _rate,
            onChanged: (_) => _changed(),
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            decoration: const InputDecoration(labelText: 'Monatliche Rate in €'),
          ),
          const SizedBox(height: 12),
          DropdownButtonFormField<int>(
            initialValue: _day,
            decoration: const InputDecoration(labelText: 'Ausführungstag'),
            items: [
              for (var d = 1; d <= 28; d++) DropdownMenuItem(value: d, child: Text('$d.'))
            ],
            onChanged: (v) {
              setState(() => _day = v ?? 1);
              _changed();
            },
          ),
          const SizedBox(height: 12),
          DropdownButtonFormField<String>(
            initialValue: _risk,
            decoration: const InputDecoration(labelText: 'Risikostufe'),
            items: [
              for (final e in riskLevels.entries)
                DropdownMenuItem(value: e.key, child: Text(e.value)),
            ],
            onChanged: (v) {
              setState(() => _risk = v ?? 'BALANCED');
              _changed();
            },
          ),
          const SizedBox(height: 16),
          if (f != null)
            Card(
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                        'Ziel voraussichtlich am ${f.targetDate.day}.${f.targetDate.month}.${f.targetDate.year}',
                        style: Theme.of(context).textTheme.titleMedium),
                    Text('nach ${f.months} Raten · dann ca. ${formatCents(f.projectedCents)}'),
                    const SizedBox(height: 6),
                    const Text(
                        'Modellrechnung (3,0 % p. a. auf den Depotanteil), '
                        'das tatsächliche Ergebnis kann abweichen.',
                        style: TextStyle(fontSize: 14)),
                  ],
                ),
              ),
            ),
          if (_error != null)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 8),
              child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
            ),
          const SizedBox(height: 8),
          FilledButton(
            onPressed: _saving ? null : _save,
            child: const Text('Sparplan anlegen'),
          ),
        ],
      ),
    );
  }
}

// Detail: Sparguthaben, Fondsanteile, Auflösen
class SavingsDetailScreen extends StatelessWidget {
  final SavingsPlan plan;
  final ApiClient? api;
  const SavingsDetailScreen({super.key, required this.plan, this.api});

  Future<void> _close(BuildContext context) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Sparplan auflösen?'),
        content: Text('Sparguthaben und Fondsanteile (${formatCents(plan.totalCents)}) '
            'gehen zurück aufs Girokonto.'),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context, false), child: const Text('Abbrechen')),
          FilledButton(
              onPressed: () => Navigator.pop(context, true), child: const Text('Auflösen')),
        ],
      ),
    );
    if (ok != true || !context.mounted) return;
    try {
      final paid = await (api ?? ApiClient()).closeSavings(plan.id);
      if (!context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Aufgelöst: ${formatCents(paid)} aufs Girokonto')),
      );
      Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final d = plan.targetDate;
    return Scaffold(
      appBar: AppBar(title: Text(plan.name)),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          ListTile(title: const Text('Gesamt'), trailing: Text(formatCents(plan.totalCents))),
          ListTile(
              title: const Text('Sparguthaben'), trailing: Text(formatCents(plan.savedCents))),
          ListTile(
              title: const Text('Depotwert'), trailing: Text(formatCents(plan.depotValueCents))),
          ListTile(
            title: const Text('Ziel'),
            subtitle: Text('voraussichtlich ${d.day}.${d.month}.${d.year}'),
            trailing: Text(formatCents(plan.targetCents)),
          ),
          ListTile(
            title: const Text('Rate'),
            subtitle: Text(
                '${riskLevels[plan.riskLevel] ?? plan.riskLevel} · am ${plan.executionDay}.'),
            trailing: Text(formatCents(plan.monthlyRateCents)),
          ),
          const Divider(),
          for (final f in plan.positions)
            ListTile(
              leading: const Icon(Icons.show_chart),
              title: Text(f.fundName),
              subtitle: Text('${f.units.toStringAsFixed(4)} Anteile × ${formatCents(f.priceCents)}'),
              trailing: Text(formatCents(f.valueCents)),
            ),
          const SizedBox(height: 16),
          OutlinedButton.icon(
            onPressed: () => _close(context),
            icon: const Icon(Icons.savings_outlined),
            label: const Text('Sparplan auflösen'),
          ),
        ],
      ),
    );
  }
}
