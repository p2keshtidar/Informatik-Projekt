import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/sim_state.dart';

// §8 Admin (AD1): Simulationsdatum ansehen, Monat vorspulen, fehlende Läufe nachholen.
// Nur für die Rolle ADMIN sichtbar (Profil). API: /api/admin/sim (AdminController)
class AdminScreen extends StatefulWidget {
  final ApiClient? api;

  const AdminScreen({super.key, this.api});

  @override
  State<AdminScreen> createState() => _AdminScreenState();
}

class _AdminScreenState extends State<AdminScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  SimState? _state;
  List<String> _lastJobs = []; // was beim letzten Vorspulen/Nachholen gelaufen ist
  bool _busy = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      final state = await _api.simState();
      if (mounted) setState(() => _state = state);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  static String _date(DateTime d) =>
      '${d.day.toString().padLeft(2, '0')}.${d.month.toString().padLeft(2, '0')}.${d.year}';

  void _show(String text) {
    final messenger = ScaffoldMessenger.of(context);
    messenger.hideCurrentSnackBar();
    messenger.showSnackBar(SnackBar(content: Text(text)));
  }

  // gemeinsamer Ablauf für Vorspulen und Nachholen
  Future<void> _run(Future<SimState> Function() action, String Function(SimState) success) async {
    setState(() => _busy = true);
    try {
      final state = await action();
      if (!mounted) return;
      setState(() {
        _state = state;
        _lastJobs = state.jobsRun;
        _error = null;
      });
      _show(success(state));
    } on ApiException catch (e) {
      if (mounted) _show(e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _advance() async {
    final s = S.of(context);
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(s.advanceMonthQuestion),
        content: Text(s.advanceMonthText),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(s.cancel)),
          FilledButton(
            key: const Key('confirmAdvance'),
            onPressed: () => Navigator.pop(ctx, true),
            child: Text(s.advance),
          ),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    await _run(_api.advanceMonth, (st) => s.advancedTo(_date(st.date)));
  }

  Future<void> _runJobs() {
    final s = S.of(context);
    return _run(_api.runJobs, (st) => st.jobsRun.isEmpty ? s.noJobsDue : s.jobName(st.jobsRun.first));
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    final state = _state;
    return Scaffold(
      appBar: AppBar(title: Text(s.adminSim)),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          if (_error != null) Text(_error!, key: const Key('adminError')),
          if (state == null && _error == null) const Center(child: CircularProgressIndicator()),
          if (state != null) ...[
            Card(
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(s.simDate),
                    const SizedBox(height: 4),
                    Text(_date(state.date),
                        key: const Key('simDate'), style: Theme.of(context).textTheme.headlineSmall),
                    Text(s.simOffset(state.offsetDays), style: Theme.of(context).textTheme.bodySmall),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 12),
            FilledButton.icon(
              key: const Key('advanceMonth'),
              onPressed: _busy ? null : _advance,
              icon: const Icon(Icons.fast_forward),
              label: Text(s.advanceMonth),
            ),
            const SizedBox(height: 8),
            OutlinedButton.icon(
              key: const Key('runJobs'),
              onPressed: _busy ? null : _runJobs,
              icon: const Icon(Icons.replay),
              label: Text(s.runJobs),
            ),
            Padding(
              padding: const EdgeInsets.only(top: 4),
              child: Text(s.runJobsHint, style: Theme.of(context).textTheme.bodySmall),
            ),
            if (_busy) const Padding(padding: EdgeInsets.only(top: 12), child: LinearProgressIndicator()),
            if (_lastJobs.isNotEmpty) ...[
              const SizedBox(height: 16),
              Text(s.lastRun, style: Theme.of(context).textTheme.titleMedium),
              for (final job in _lastJobs)
                ListTile(
                  key: Key('job-$job'),
                  dense: true,
                  leading: const Icon(Icons.check_circle_outline),
                  title: Text(s.jobName(job)),
                ),
            ],
          ],
        ],
      ),
    );
  }
}