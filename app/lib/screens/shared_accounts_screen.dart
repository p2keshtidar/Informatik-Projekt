import 'package:flutter/material.dart';
import 'package:uuid/uuid.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/shared_account.dart';
import '../theme/app_theme.dart';
import '../util/money.dart';
import '../widgets/copy_button.dart';
import 'bookings_screen.dart';
import 'transfer_screen.dart';

// §3.3 Gemeinschaftskonten: Liste, Einladungen, Anlegen (Modell A / B)
class SharedAccountsScreen extends StatefulWidget {
  final ApiClient? api;

  const SharedAccountsScreen({super.key, this.api});

  @override
  State<SharedAccountsScreen> createState() => _SharedAccountsScreenState();
}

class _SharedAccountsScreenState extends State<SharedAccountsScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  late Future<List<SharedAccount>> _list = _api.sharedAccounts();

  Future<void> _reload() async {
    if (!mounted) return;
    setState(() {
      _list = _api.sharedAccounts();
    });
    try {
      await _list;
    } catch (_) {
      // den Fehler zeigt der FutureBuilder
    }
  }

  void _show(String text) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
  }

  Future<void> _answer(SharedAccount a, bool accept) async {
    try {
      await _api.answerInvitation(a.id, accept);
      await _reload();
    } on ApiException catch (e) {
      _show(e.message);
    }
  }

  Future<void> _create() async {
    final s = S.of(context);
    final name = TextEditingController();
    var model = 'A';
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => StatefulBuilder(
        builder: (context, setDialog) => AlertDialog(
          scrollable: true, // mit offener Tastatur wird es auf kleinen Handys eng
          title: Text(s.newSharedAccount),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              TextField(
                key: const Key('sharedName'),
                controller: name,
                decoration: InputDecoration(labelText: s.name),
              ),
              const SizedBox(height: 12),
              RadioGroup<String>(
                groupValue: model,
                onChanged: (v) => setDialog(() => model = v!),
                child: Column(children: [
                  RadioListTile(value: 'A', title: Text(s.modelA)),
                  RadioListTile(value: 'B', title: Text(s.modelB)),
                ]),
              ),
            ],
          ),
          actions: [
            TextButton(onPressed: () => Navigator.pop(context, false), child: Text(s.cancel)),
            FilledButton(onPressed: () => Navigator.pop(context, true), child: Text(s.create)),
          ],
        ),
      ),
    );
    if (ok != true || name.text.trim().isEmpty) return;
    try {
      await _api.createSharedAccount(name.text.trim(), model);
      await _reload();
    } on ApiException catch (e) {
      _show(e.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return Scaffold(
      appBar: AppBar(title: Text(s.sharedAccounts)),
      floatingActionButton: FloatingActionButton(
        key: const Key('createShared'),
        onPressed: _create,
        tooltip: s.newSharedAccount,
        child: const Icon(Icons.add),
      ),
      body: RefreshIndicator(
        onRefresh: _reload,
        child: FutureBuilder<List<SharedAccount>>(
          future: _list,
          builder: (context, snap) {
            if (snap.connectionState != ConnectionState.done) {
              return const Center(child: CircularProgressIndicator());
            }
            if (snap.hasError) {
              return ListView(children: [
                Padding(padding: const EdgeInsets.all(24), child: Text('${snap.error}')),
              ]);
            }
            final all = snap.data!;
            final invited = all.where((a) => a.invited).toList();
            final active = all.where((a) => !a.invited).toList();
            return ListView(
              padding: const EdgeInsets.all(16),
              children: [
                if (invited.isNotEmpty) ...[
                  Text(s.invitations, style: Theme.of(context).textTheme.titleMedium),
                  for (final a in invited)
                    Card(
                      child: ListTile(
                        leading: const Icon(Icons.mail_outline),
                        title: Text(a.name),
                        subtitle: Text(
                            '${a.model == 'A' ? s.modelA : s.modelB}\n${s.roleName(a.myRole ?? '')}'),
                        isThreeLine: true,
                        trailing: Wrap(spacing: 4, children: [
                          IconButton(
                            tooltip: s.decline,
                            icon: const Icon(Icons.close),
                            onPressed: () => _answer(a, false),
                          ),
                          IconButton(
                            tooltip: s.accept,
                            icon: const Icon(Icons.check),
                            onPressed: () => _answer(a, true),
                          ),
                        ]),
                      ),
                    ),
                  const SizedBox(height: 16),
                ],
                if (active.isEmpty)
                  Padding(
                    padding: const EdgeInsets.all(24),
                    child: Center(child: Text(s.noSharedAccounts)),
                  ),
                for (final a in active)
                  Card(
                    child: ListTile(
                      leading: CircleAvatar(
                        backgroundColor: accountColor('SUB'),
                        foregroundColor: Colors.white,
                        child: const Icon(Icons.group),
                      ),
                      title: Text(a.name),
                      subtitle: Text('${s.roleName(a.myRole ?? '')} · '
                          '${a.members.where((m) => m.status == 'ACTIVE').length} ${s.members}'),
                      trailing: Text(formatCents(a.balanceCents ?? 0),
                          style: const TextStyle(fontSize: 17, fontWeight: FontWeight.bold)),
                      onTap: () async {
                        await Navigator.of(context).push(MaterialPageRoute(
                            builder: (_) => SharedAccountDetailScreen(api: _api, accountId: a.id)));
                        if (mounted) _reload();
                      },
                    ),
                  ),
              ],
            );
          },
        ),
      ),
    );
  }
}

// Ein Gemeinschaftskonto: Saldo, Mitglieder, Umsätze, Einzahlen, Überweisen.
// Modell B: Einladen, Limit ändern, Auflösen nur für den Admin sichtbar.
class SharedAccountDetailScreen extends StatefulWidget {
  final ApiClient api;
  final int accountId;

  const SharedAccountDetailScreen({super.key, required this.api, required this.accountId});

  @override
  State<SharedAccountDetailScreen> createState() => _SharedAccountDetailScreenState();
}

class _SharedAccountDetailScreenState extends State<SharedAccountDetailScreen> {
  late Future<SharedAccount> _account = widget.api.sharedAccount(widget.accountId);

  void _reload() {
    if (!mounted) return;
    setState(() {
      _account = widget.api.sharedAccount(widget.accountId);
    });
  }

  void _show(String text) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
  }

  // kleiner Dialog mit Textfeldern, gibt die Eingaben zurück (null = abgebrochen)
  Future<List<String>?> _ask(String title, List<String> labels,
      {required List<String> keys, String? lastHelper}) {
    final s = S.of(context);
    final controllers = [for (final _ in labels) TextEditingController()];
    return showDialog<List<String>>(
      context: context,
      builder: (context) => AlertDialog(
        scrollable: true,
        title: Text(title),
        content: Column(mainAxisSize: MainAxisSize.min, children: [
          for (var i = 0; i < labels.length; i++) ...[
            if (i > 0) const SizedBox(height: 12),
            TextField(
              key: Key(keys[i]),
              controller: controllers[i],
              decoration: InputDecoration(
                labelText: labels[i],
                helperText: i == labels.length - 1 ? lastHelper : null,
                helperMaxLines: 2,
              ),
            ),
          ],
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context), child: Text(s.cancel)),
          FilledButton(
            onPressed: () => Navigator.pop(context, [for (final c in controllers) c.text.trim()]),
            child: Text(s.save),
          ),
        ],
      ),
    );
  }

  Future<void> _run(Future<void> Function() action) async {
    try {
      await action();
      _reload();
    } on ApiException catch (e) {
      _show(e.message);
    }
  }

  Future<void> _deposit(SharedAccount a) async {
    final s = S.of(context);
    final v = await _ask(s.deposit, [s.amountInEuro], keys: ['depositAmount']);
    if (v == null) return;
    final cents = parseEuro(v[0]);
    if (cents == null) return _show(s.invalidAmount);
    await _run(() => widget.api.depositShared(a.id, cents, const Uuid().v4()));
  }

  Future<void> _invite(SharedAccount a) async {
    final s = S.of(context);
    final isB = a.model == 'B';
    final v = await _ask(s.invite, [s.recipientHint, if (isB) s.dailyLimit],
        keys: ['inviteRecipient', 'inviteLimit'], lastHelper: isB ? s.emptyMeansAdmin : null);
    if (v == null || v[0].isEmpty) return;
    // Modell B: mit Limit → RESTRICTED, ohne Limit → ADMIN
    final limit = isB ? parseEuro(v[1]) : null;
    // Tippfehler im Limit darf niemanden zum Admin machen
    if (isB && v[1].isNotEmpty && limit == null) return _show(s.invalidAmount);
    await _run(() => widget.api.inviteMember(a.id, v[0],
        role: isB ? (limit == null ? 'ADMIN' : 'RESTRICTED') : null, dailyLimitCents: limit));
  }

  Future<void> _limit(SharedAccount a, SharedMember m) async {
    final s = S.of(context);
    final v = await _ask('${m.name} – ${s.dailyLimit}', [s.dailyLimit], keys: ['limitAmount']);
    if (v == null) return;
    final cents = parseEuro(v[0]);
    if (cents == null) return _show(s.invalidAmount);
    await _run(() => widget.api.setMemberLimit(a.id, m.userId, cents));
  }

  Future<void> _close(SharedAccount a) async {
    try {
      await widget.api.closeSharedAccount(a.id);
      if (mounted) Navigator.pop(context);
    } on ApiException catch (e) {
      _show(e.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return FutureBuilder<SharedAccount>(
      future: _account,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) {
          return const Scaffold(body: Center(child: CircularProgressIndicator()));
        }
        if (snap.hasError) {
          return Scaffold(appBar: AppBar(), body: Center(child: Text('${snap.error}')));
        }
        final a = snap.data!;
        final canManage = a.model == 'A' || a.isAdmin; // Modell B: nur Admin
        return Scaffold(
          appBar: AppBar(title: Text(a.name)),
          body: ListView(
            padding: const EdgeInsets.all(16),
            children: [
              Card(
                clipBehavior: Clip.antiAlias,
                child: Container(
                  decoration: BoxDecoration(
                    gradient: LinearGradient(colors: AppColors.accountGradient('SUB')),
                  ),
                  padding: const EdgeInsets.all(20),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(a.model == 'A' ? s.modelA : s.modelB,
                        style: const TextStyle(color: Colors.white, fontSize: 15)),
                    Row(children: [
                      Flexible(
                        child: Text(formatIban(a.iban),
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(color: Colors.white, fontSize: 15)),
                      ),
                      CopyButton(text: a.iban, label: 'IBAN', color: Colors.white),
                    ]),
                    const SizedBox(height: 8),
                    Text(formatCents(a.balanceCents ?? 0),
                        style: const TextStyle(
                            color: Colors.white, fontSize: 28, fontWeight: FontWeight.bold)),
                  ]),
                ),
              ),
              Wrap(spacing: 8, runSpacing: 8, children: [
                FilledButton.icon(
                  key: const Key('depositButton'),
                  onPressed: () => _deposit(a),
                  icon: const Icon(Icons.add),
                  label: Text(s.deposit),
                ),
                FilledButton.tonalIcon(
                  key: const Key('transferButton'),
                  onPressed: () async {
                    await Navigator.of(context).push(MaterialPageRoute(
                        builder: (_) =>
                            TransferScreen(api: widget.api, fromSharedAccountId: a.id)));
                    _reload();
                  },
                  icon: const Icon(Icons.send),
                  label: Text(s.navTransfer),
                ),
                OutlinedButton.icon(
                  onPressed: () => Navigator.of(context).push(MaterialPageRoute(
                      builder: (_) =>
                          BookingsScreen(api: widget.api, accountId: a.id, title: a.name))),
                  icon: const Icon(Icons.receipt_long),
                  label: Text(s.transactions),
                ),
                if (canManage)
                  OutlinedButton.icon(
                    key: const Key('inviteButton'),
                    onPressed: () => _invite(a),
                    icon: const Icon(Icons.person_add),
                    label: Text(s.invite),
                  ),
              ]),
              const SizedBox(height: 16),
              Text(s.members, style: Theme.of(context).textTheme.titleMedium),
              for (final m in a.members)
                ListTile(
                  leading: Icon(m.role == 'ADMIN' ? Icons.star : Icons.person),
                  title: Text(m.name),
                  subtitle: Text([
                    s.roleName(m.role),
                    if (m.status == 'INVITED') s.invited,
                    if (m.dailyLimitCents != null) s.limitPerDay(formatCents(m.dailyLimitCents!)),
                  ].join(' · ')),
                  // nur der Admin (Modell B) sieht den Limit-Knopf bei eingeschränkten Mitgliedern
                  trailing: a.isAdmin && m.role == 'RESTRICTED'
                      ? IconButton(
                          key: Key('limit-${m.userId}'),
                          tooltip: s.dailyLimit,
                          icon: const Icon(Icons.tune),
                          onPressed: () => _limit(a, m),
                        )
                      : null,
                ),
              if (canManage) ...[
                const Divider(),
                TextButton.icon(
                  onPressed: () => _close(a),
                  icon: const Icon(Icons.delete_outline),
                  label: Text(s.closeAccount),
                ),
              ],
            ],
          ),
        );
      },
    );
  }
}
