import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/user.dart';
import '../util/money.dart';
import '../util/password_rules.dart';
import '../widgets/copy_button.dart';
import '../widgets/language_switch.dart';
import '../widgets/theme_switch.dart';
import '../widgets/password_checklist.dart';
import 'admin_screen.dart';
import 'delete_account_screen.dart';
import 'help_screen.dart';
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

  S get s => S.of(context);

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
          TextButton(onPressed: () => Navigator.pop(context), child: Text(s.cancel)),
          FilledButton(
            onPressed: () => Navigator.pop(context, [for (final c in controllers) c.text.trim()]),
            child: Text(s.save),
          ),
        ],
      ),
    );
  }

  Future<void> _editData(User u) async {
    final v = await _ask(
      s.editData,
      [s.firstName, s.lastName, s.phone, s.birthDateHint],
      initial: [u.firstName, u.lastName, u.phone, u.birthDate == null ? '' : _date(u.birthDate!)],
    );
    if (v == null || !mounted) return;
    final birth = _parseDate(v[3]);
    if (birth == null) {
      _show(s.birthDateInvalid);
      return;
    }
    await _run(
        () => _api.updateProfile(firstName: v[0], lastName: v[1], phone: v[2], birthDate: birth),
        s.dataSaved);
  }

  Future<void> _editEmail() async {
    final v = await _ask(s.newEmail, [s.email], keyboard: TextInputType.emailAddress);
    if (v == null) return;
    try {
      await _api.requestEmailChange(v[0]);
    } on ApiException catch (e) {
      if (mounted) _show(e.message);
      return;
    }
    if (!mounted) return;
    final code = await _ask(s.codeSentTo(v[0]), [s.sixDigitCode],
        keyboard: TextInputType.number);
    if (code == null || !mounted) return;
    await _run(() => _api.confirmEmailChange(code[0]), s.emailChanged);
  }

  Future<void> _editPassword(User u) async {
    final current = TextEditingController();
    final next = TextEditingController();
    final personal = personalParts(u.email, u.firstName, u.lastName);
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => StatefulBuilder(
        builder: (context, setDialog) => AlertDialog(
          title: Text(s.changePassword),
          content: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                TextField(
                  controller: current,
                  obscureText: true,
                  decoration: InputDecoration(labelText: s.currentPassword),
                ),
                const SizedBox(height: 12),
                TextField(
                  controller: next,
                  obscureText: true,
                  decoration: InputDecoration(labelText: s.newPassword),
                  onChanged: (_) => setDialog(() {}),
                ),
                const SizedBox(height: 12),
                PasswordChecklist(password: next.text, personal: personal),
              ],
            ),
          ),
          actions: [
            TextButton(onPressed: () => Navigator.pop(context, false), child: Text(s.cancel)),
            FilledButton(
              onPressed: isPasswordOk(next.text, personal) ? () => Navigator.pop(context, true) : null,
              child: Text(s.save),
            ),
          ],
        ),
      ),
    );
    if (ok != true || !mounted) return;
    await _run(() => _api.changePassword(current.text, next.text), s.passwordChanged);
  }

  Future<void> _editSalary(User u) async {
    final v = await _ask(s.salaryInEuro, [s.salaryExample],
        initial: [formatCents(u.monthlySalaryCents).replaceAll(' €', '')],
        keyboard: TextInputType.number);
    if (v == null || !mounted) return;
    final cents = parseEuro(v[0]);
    if (cents == null) {
      _show(s.invalidAmount);
      return;
    }
    await _run(() => _api.changeSalary(cents), s.salarySaved);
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
      appBar: AppBar(
        title: Text(s.profile),
        actions: [
          // §6 Hilfe: FAQ + simuliertes Kontaktformular (FQ1)
          IconButton(
            key: const Key('help'),
            tooltip: s.help,
            icon: const Icon(Icons.help_outline),
            onPressed: () =>
                Navigator.of(context).push(MaterialPageRoute(builder: (_) => const HelpScreen())),
          ),
        ],
      ),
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
                    CopyButton(text: '${u.firstName} ${u.lastName}', label: s.name),
                  ],
                ),
                subtitle: Row(
                  children: [
                    Text(u.phone),
                    CopyButton(text: u.phone, label: s.phone),
                  ],
                ),
                trailing: const Icon(Icons.edit),
                onTap: () => _editData(u),
              ),
              ListTile(
                leading: const Icon(Icons.cake),
                title: Text(s.birthDate),
                subtitle: Row(
                  children: [
                    Text(u.birthDate == null ? '-' : _date(u.birthDate!)),
                    if (u.birthDate != null)
                      CopyButton(text: _date(u.birthDate!), label: s.birthDate),
                  ],
                ),
                trailing: const Icon(Icons.edit),
                onTap: () => _editData(u),
              ),
              ListTile(
                leading: const Icon(Icons.mail),
                title: Text(s.email),
                subtitle: Row(
                  children: [
                    Flexible(child: Text(u.email)),
                    CopyButton(text: u.email, label: s.email),
                  ],
                ),
                trailing: const Icon(Icons.edit),
                onTap: _editEmail,
              ),
              ListTile(
                leading: const Icon(Icons.payments),
                title: Text(s.salary),
                subtitle: Text(formatCents(u.monthlySalaryCents)),
                trailing: const Icon(Icons.edit),
                onTap: () => _editSalary(u),
              ),
              ListTile(
                leading: const Icon(Icons.lock),
                title: Text(s.changePassword),
                onTap: () => _editPassword(u),
              ),
              ListTile(
                leading: const Icon(Icons.language),
                title: Text(s.language),
                trailing: const LanguageSwitch(),
              ),
              ListTile(
                leading: const Icon(Icons.palette),
                title: Text(s.design),
                trailing: const ThemeSwitch(),
              ),
              // §8 nur für den Demo-Admin (admin@phd-kontor.de): Simulationszeit vorspulen (AD1)
              if (u.role == 'ADMIN')
                ListTile(
                  key: const Key('adminSim'),
                  leading: const Icon(Icons.admin_panel_settings),
                  title: Text(s.adminSim),
                  subtitle: Text(s.adminSimSubtitle),
                  trailing: const Icon(Icons.chevron_right),
                  onTap: () => Navigator.of(context)
                      .push(MaterialPageRoute(builder: (_) => AdminScreen(api: _api))),
                ),
              const Divider(),
              ListTile(
                leading: const Icon(Icons.logout),
                title: Text(s.logout),
                onTap: _logout,
              ),
              ListTile(
                key: const Key('deleteAccount'),
                leading: Icon(Icons.delete_forever, color: Theme.of(context).colorScheme.error),
                title: Text(s.deleteAccount, style: TextStyle(color: Theme.of(context).colorScheme.error)),
                onTap: () => Navigator.of(context)
                    .push(MaterialPageRoute(builder: (_) => DeleteAccountScreen(api: _api))),
              ),
            ],
          );
        },
      ),
    );
  }
}
