import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/deletion_check.dart';
import 'login_screen.dart';

// §1 Konto löschen: erst zeigen, was noch fehlt (Kredite, Gemeinschaftskonten, Sparpläne, Guthaben).
// Erst wenn alles erfüllt ist: Passwort + Bestätigung → DELETE /api/users/me → zurück zum Login.
class DeleteAccountScreen extends StatefulWidget {
  final ApiClient? api;

  const DeleteAccountScreen({super.key, this.api});

  @override
  State<DeleteAccountScreen> createState() => _DeleteAccountScreenState();
}

class _DeleteAccountScreenState extends State<DeleteAccountScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  late Future<DeletionCheck> _check = _api.deletionCheck();
  final _password = TextEditingController();
  bool _busy = false;
  String? _error;

  S get s => S.of(context);

  @override
  void dispose() {
    _password.dispose();
    super.dispose();
  }

  Future<void> _delete() async {
    if (_password.text.isEmpty) {
      setState(() {
        _error = s.passwordMissing;
      });
      return;
    }
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(s.deleteReallyTitle),
        content: Text(s.deleteReallyText),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(s.cancel)),
          FilledButton(
            key: const Key('confirmDelete'),
            style: FilledButton.styleFrom(backgroundColor: Theme.of(ctx).colorScheme.error),
            onPressed: () => Navigator.pop(ctx, true),
            child: Text(s.delete),
          ),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await _api.deleteAccount(_password.text);
      if (!mounted) return;
      final messenger = ScaffoldMessenger.of(context);
      Navigator.of(context).pushAndRemoveUntil(
        MaterialPageRoute(builder: (_) => const LoginScreen()),
        (_) => false,
      );
      messenger.showSnackBar(SnackBar(content: Text(s.accountDeleted)));
    } on ApiException catch (e) {
      // 400 "Das Passwort ist falsch" oder Voraussetzung fehlt inzwischen → Text vom Server, neu prüfen
      if (!mounted) return;
      setState(() {
        _error = e.message;
        _busy = false;
        _check = _api.deletionCheck();
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final error = Theme.of(context).colorScheme.error;
    return Scaffold(
      appBar: AppBar(title: Text(s.deleteAccount)),
      body: FutureBuilder<DeletionCheck>(
        future: _check,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) return Center(child: Text('${snap.error}'));
          final check = snap.data!;
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              Text(s.deleteInfo),
              const SizedBox(height: 16),
              if (!check.possible) ...[
                Text(s.deleteNotPossible, style: const TextStyle(fontWeight: FontWeight.bold)),
                const SizedBox(height: 8),
                for (final r in check.reasons)
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    leading: Icon(Icons.error_outline, color: error),
                    title: Text(r),
                  ),
              ] else ...[
                TextField(
                  key: const Key('password'),
                  controller: _password,
                  obscureText: true,
                  decoration: InputDecoration(labelText: s.confirmWithPassword, border: const OutlineInputBorder()),
                ),
                const SizedBox(height: 12),
                FilledButton.icon(
                  key: const Key('delete'),
                  style: FilledButton.styleFrom(backgroundColor: error),
                  onPressed: _busy ? null : _delete,
                  icon: const Icon(Icons.delete_forever),
                  label: Text(s.deleteForever),
                ),
              ],
              if (_error != null)
                Padding(
                  padding: const EdgeInsets.only(top: 12),
                  child: Text(_error!, key: const Key('error'), style: TextStyle(color: error)),
                ),
            ],
          );
        },
      ),
    );
  }
}
