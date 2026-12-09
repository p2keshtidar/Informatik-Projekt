import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../models/user.dart';
import '../util/money.dart';
import '../util/password_rules.dart';
import '../widgets/copy_button.dart';
import '../widgets/password_checklist.dart';
import 'login_screen.dart';

class ProfileScreen extends StatefulWidget {
  final ApiClient? api;

  const ProfileScreen({super.key, this.api});

  @override
  State<ProfileScreen> createState() => _ProfileScreenState();
}

class _ProfileScreenState extends State<ProfileScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  late Future<User> _user = _api.me();

  void _show(String text) =>
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));

  String _date(DateTime d) => '${d.day}.${d.month}.${d.year}';

  DateTime? _parseDate(String s) {
    final p = s.split('.');
    if (p.length != 3) return null;
    final d = int.tryParse(p[0]);
    final m = int.tryParse(p[1]);
    final y = int.tryParse(p[2]);
    if (d == null || m == null || y == null) return null;
    return DateTime(y, m, d);
  }

  Future<void> _run(Future<User> Function() action, String success) async {
    try {
      final user = await action();
      if (!mounted) return;
      setState(() {
        _user = Future.value(user);
      });
      _show(success);
    } on ApiException catch (e) {
      if (mounted) _show(e.message);
    }
  }

  Future<List<String>?> _ask(String title, List<String> labels,
      {List<String>? initial, TextInputType? keyboard}) {
    final controllers = [
      for (var i = 0; i < labels.length; i++) TextEditingController(text: initial?[i] ?? ''),
    ];
    return showDialog<List<String>>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(title),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            for (var i = 0; i < labels.length; i++)
              Padding(
                padding: const EdgeInsets.only(bottom: 12),
                child: TextField(
                  controller: controllers[i],
                  keyboardType: keyboard,
                  decoration: InputDecoration(labelText: labels[i]),
                ),
              ),
          ],
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context), child: const Text('Abbrechen')),
          FilledButton(
            onPressed: () => Navigator.pop(context, [for (final c in controllers) c.text.trim()]),
            child: const Text('Speichern'),
          ),
        ],
      ),
    );
  }

  Future<void> _editData(User u) async {
    final v = await _ask(
      'Daten ändern',
      ['Vorname', 'Nachname', 'Telefon', 'Geburtsdatum (TT.MM.JJJJ)'],
      initial: [u.firstName, u.lastName, u.phone, u.birthDate == null ? '' : _date(u.birthDate!)],
    );
    if (v == null || !mounted) return;
    final birth = _parseDate(v[3]);
    if (birth == null) {
      _show('Geburtsdatum bitte als TT.MM.JJJJ eingeben');
      return;
    }
    await _run(
        () => _api.updateProfile(firstName: v[0], lastName: v[1], phone: v[2], birthDate: birth),
        'Daten gespeichert');
  }

  Future<void> _editEmail() async {
    final v = await _ask('Neue E-Mail', ['E-Mail'], keyboard: TextInputType.emailAddress);
    if (v == null) return;
    try {
      await _api.requestEmailChange(v[0]);
    } on ApiException catch (e) {
      if (mounted) _show(e.message);
      return;
    }
    if (!mounted) return;
    final code = await _ask('Code aus der Mail an ${v[0]}', ['6-stelliger Code'],
        keyboard: TextInputType.number);
    if (code == null) return;
    await _run(() => _api.confirmEmailChange(code[0]), 'E-Mail geändert');
  }

  Future<void> _editPassword(User u) async {
    final current = TextEditingController();
    final next = TextEditingController();
    final personal = personalParts(u.email, u.firstName, u.lastName);
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => StatefulBuilder(
        builder: (context, setDialog) => AlertDialog(
          title: const Text('Passwort ändern'),
          content: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                TextField(
                  controller: current,
                  obscureText: true,
                  decoration: const InputDecoration(labelText: 'Aktuelles Passwort'),
                ),
                const SizedBox(height: 12),
                TextField(
                  controller: next,
                  obscureText: true,
                  decoration: const InputDecoration(labelText: 'Neues Passwort'),
                  onChanged: (_) => setDialog(() {}),
                ),
                const SizedBox(height: 12),
                PasswordChecklist(password: next.text, personal: personal),
              ],
            ),
          ),
          actions: [
            TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('Abbrechen')),
            FilledButton(
              onPressed: isPasswordOk(next.text, personal) ? () => Navigator.pop(context, true) : null,
              child: const Text('Speichern'),
            ),
          ],
        ),
      ),
    );
    if (ok != true || !mounted) return;
    await _run(() => _api.changePassword(current.text, next.text), 'Passwort geändert');
  }

  Future<void> _editSalary(User u) async {
    final v = await _ask('Monatliches Gehalt in Euro', ['z. B. 2500'],
        initial: [formatCents(u.monthlySalaryCents).replaceAll(' €', '')],
        keyboard: TextInputType.number);
    if (v == null || !mounted) return;
    final cents = parseEuro(v[0]);
    if (cents == null) {
      _show('Bitte einen gültigen Betrag eingeben');
      return;
    }
    await _run(() => _api.changeSalary(cents), 'Gehalt gespeichert');
  }

  Future<void> _logout() async {
    await _api.logout();
    if (!mounted) return;
    Navigator.of(context).pushAndRemoveUntil(
      MaterialPageRoute(builder: (_) => const LoginScreen()),
      (_) => false,
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Profil')),
      body: FutureBuilder<User>(
        future: _user,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snapshot.hasError) return Center(child: Text('${snapshot.error}'));
          final u = snapshot.data!;
          return ListView(
            children: [
              ListTile(
                leading: const Icon(Icons.person),
                title: Row(
                  children: [
                    Flexible(child: Text('${u.firstName} ${u.lastName}')),
                    CopyButton(text: '${u.firstName} ${u.lastName}', label: 'Name'),
                  ],
                ),
                subtitle: Row(
                  children: [
                    Text(u.phone),
                    CopyButton(text: u.phone, label: 'Telefon'),
                  ],
                ),
                trailing: const Icon(Icons.edit),
                onTap: () => _editData(u),
              ),
              ListTile(
                leading: const Icon(Icons.cake),
                title: const Text('Geburtsdatum'),
                subtitle: Row(
                  children: [
                    Text(u.birthDate == null ? '-' : _date(u.birthDate!)),
                    if (u.birthDate != null)
                      CopyButton(text: _date(u.birthDate!), label: 'Geburtsdatum'),
                  ],
                ),
                trailing: const Icon(Icons.edit),
                onTap: () => _editData(u),
              ),
              ListTile(
                leading: const Icon(Icons.mail),
                title: const Text('E-Mail'),
                subtitle: Row(
                  children: [
                    Flexible(child: Text(u.email)),
                    CopyButton(text: u.email, label: 'E-Mail'),
                  ],
                ),
                trailing: const Icon(Icons.edit),
                onTap: _editEmail,
              ),
              ListTile(
                leading: const Icon(Icons.payments),
                title: const Text('Monatliches Gehalt'),
                subtitle: Text(formatCents(u.monthlySalaryCents)),
                trailing: const Icon(Icons.edit),
                onTap: () => _editSalary(u),
              ),
              ListTile(
                leading: const Icon(Icons.lock),
                title: const Text('Passwort ändern'),
                onTap: () => _editPassword(u),
              ),
              const Divider(),
              ListTile(
                leading: const Icon(Icons.logout),
                title: const Text('Abmelden'),
                onTap: _logout,
              ),
            ],
          );
        },
      ),
    );
  }
}
