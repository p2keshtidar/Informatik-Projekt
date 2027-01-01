import 'dart:typed_data';

import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/account.dart';
import '../models/statement.dart';
import '../util/money.dart';
import '../util/save_file.dart';

// §7 Kontoauszüge (AU1a): Konto wählen → Monate (neueste zuerst) → PDF laden und speichern/teilen.
// Oben: alle Umsätze des Kontos als CSV (für Excel). API: docs/api-kontoauszug.md
class StatementsScreen extends StatefulWidget {
  final ApiClient? api;
  final FileSaver saver; // Tests übergeben eine eigene Funktion

  const StatementsScreen({super.key, this.api, this.saver = saveFile});

  @override
  State<StatementsScreen> createState() => _StatementsScreenState();
}

class _StatementsScreenState extends State<StatementsScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  List<Account> _accounts = [];
  Account? _account;
  List<StatementMonth> _months = [];
  bool _loading = true;
  bool _busy = false; // während ein Download läuft
  String? _error;

  @override
  void initState() {
    super.initState();
    _loadAccounts();
  }

  Future<void> _loadAccounts() async {
    try {
      final accounts = await _api.accounts();
      if (!mounted) return;
      _accounts = accounts;
      // Girokonto zuerst ausgewählt
      _account = accounts.where((a) => a.type == 'MAIN').firstOrNull ?? accounts.firstOrNull;
      await _loadMonths();
    } on ApiException catch (e) {
      if (mounted) {
        setState(() {
          _error = e.message;
          _loading = false;
        });
      }
    }
  }

  Future<void> _loadMonths() async {
    final account = _account;
    if (account == null) {
      setState(() => _loading = false);
      return;
    }
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final months = await _api.statements(account.id);
      // inzwischen anderes Konto gewählt → alte Antwort ignorieren
      if (mounted && account == _account) setState(() => _months = months);
    } on ApiException catch (e) {
      if (mounted && account == _account) setState(() => _error = e.message);
    } finally {
      if (mounted && account == _account) setState(() => _loading = false);
    }
  }

  void _show(String text) {
    final messenger = ScaffoldMessenger.of(context);
    messenger.hideCurrentSnackBar();
    messenger.showSnackBar(SnackBar(content: Text(text)));
  }

  // Datei laden und speichern; Fehler vom Server als Snackbar
  Future<void> _download(Future<Uint8List> Function() load, String fileName, String mime) async {
    if (_busy) return;
    setState(() => _busy = true);
    try {
      final bytes = await load();
      await widget.saver(bytes, fileName, mime);
    } on ApiException catch (e) {
      if (mounted) _show(e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _pdf(StatementMonth m) => _download(
    () => _api.statementPdf(_account!.id, m.month),
    'Kontoauszug-${m.month}.pdf',
    'application/pdf',
  );

  Future<void> _csv() =>
      _download(() => _api.bookingsCsv(_account!.id), 'Umsaetze-${_account!.id}.csv', 'text/csv');

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return Scaffold(
      appBar: AppBar(title: Text(s.statements)),
      body: RefreshIndicator(
        onRefresh: _loadMonths,
        child: ListView(
          padding: const EdgeInsets.all(12),
          children: [
            if (_accounts.length > 1)
              DropdownButtonFormField<int>(
                key: const Key('statementAccount'),
                initialValue: _account?.id,
                isExpanded: true,
                decoration: InputDecoration(labelText: s.statementAccount),
                items: [
                  for (final a in _accounts)
                    DropdownMenuItem(
                      value: a.id,
                      child: Text('${a.name} · ${formatIban(a.iban)}', overflow: TextOverflow.ellipsis),
                    ),
                ],
                onChanged: (id) {
                  if (id == null || id == _account?.id) return;
                  setState(() {
                    _account = _accounts.firstWhere((a) => a.id == id);
                    _months = []; // sonst stehen bei einem Fehler noch die Monate vom alten Konto da
                  });
                  _loadMonths();
                },
              ),
            const SizedBox(height: 8),
            Text(s.statementInfo),
            const SizedBox(height: 8),
            if (_account != null)
              Card(
                child: ListTile(
                  key: const Key('exportCsv'),
                  leading: const Icon(Icons.table_chart_outlined),
                  title: Text(s.exportCsvAll),
                  trailing: const Icon(Icons.download),
                  enabled: !_busy,
                  onTap: _csv,
                ),
              ),
            if (_busy) const LinearProgressIndicator(),
            const SizedBox(height: 8),
            if (_error != null) Padding(padding: const EdgeInsets.all(12), child: Text(_error!)),
            if (_loading)
              const Padding(
                padding: EdgeInsets.all(24),
                child: Center(child: CircularProgressIndicator()),
              )
            else if (_error == null && _months.isEmpty)
              Padding(
                padding: const EdgeInsets.all(24),
                child: Center(child: Text(s.noStatements)),
              )
            else
              for (final m in _months)
                Card(
                  child: ListTile(
                    key: Key('statement-${m.month}'),
                    leading: const Icon(Icons.picture_as_pdf_outlined),
                    title: Text(s.monthName(m.year, m.monthNumber)),
                    subtitle: m.complete ? null : Text('${s.provisional} · ${s.provisionalHint}'),
                    trailing: const Icon(Icons.download),
                    enabled: !_busy,
                    onTap: () => _pdf(m),
                  ),
                ),
          ],
        ),
      ),
    );
  }
}
