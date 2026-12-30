import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/contact.dart';

// §2 Adressbuch: gespeicherte Empfänger anzeigen, hinzufügen (IBAN/E-Mail/Telefon), löschen.
// Antippen gibt den Empfänger an den Überweisen-Screen zurück (Navigator.pop mit Contact).
class ContactsScreen extends StatefulWidget {
  final ApiClient? api;

  const ContactsScreen({super.key, this.api});

  @override
  State<ContactsScreen> createState() => _ContactsScreenState();
}

class _ContactsScreenState extends State<ContactsScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  late Future<List<Contact>> _contacts = _api.contacts();

  S get s => S.of(context);

  void _show(String text) => ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));

  void _reload() {
    setState(() {
      _contacts = _api.contacts();
    });
  }

  Future<void> _add() async {
    final recipient = TextEditingController();
    final nickname = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(s.addContact),
        content: Column(mainAxisSize: MainAxisSize.min, children: [
          TextField(
            key: const Key('contactRecipient'),
            controller: recipient,
            decoration: InputDecoration(labelText: s.recipientHint),
          ),
          TextField(
            key: const Key('contactNickname'),
            controller: nickname,
            decoration: InputDecoration(labelText: s.nicknameOptional),
          ),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(s.cancel)),
          FilledButton(key: const Key('contactAdd'), onPressed: () => Navigator.pop(ctx, true), child: Text(s.add)),
        ],
      ),
    );
    if (ok != true || recipient.text.trim().isEmpty) return;
    try {
      await _api.addContact(recipient.text.trim(), nickname: nickname.text);
      if (!mounted) return;
      _show(s.contactAdded);
      _reload();
    } on ApiException catch (e) {
      if (mounted) _show(e.message); // 409 schon drin, 400 sich selbst, 404 unbekannt
    }
  }

  Future<void> _delete(Contact c) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        content: Text(s.deleteContactQuestion(c.title)),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(s.cancel)),
          FilledButton(key: const Key('contactDeleteConfirm'), onPressed: () => Navigator.pop(ctx, true), child: Text(s.delete)),
        ],
      ),
    );
    if (ok != true) return;
    try {
      await _api.deleteContact(c.id);
      if (!mounted) return;
      _show(s.contactDeleted);
      _reload();
    } on ApiException catch (e) {
      if (mounted) _show(e.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(s.contacts)),
      floatingActionButton: FloatingActionButton.extended(
        key: const Key('addContact'),
        onPressed: _add,
        icon: const Icon(Icons.person_add),
        label: Text(s.addContact),
      ),
      body: FutureBuilder<List<Contact>>(
        future: _contacts,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) return Center(child: Text('${snap.error}'));
          final list = snap.data!;
          if (list.isEmpty) return Center(child: Text(s.noContacts));
          return ListView(
            padding: const EdgeInsets.fromLTRB(8, 8, 8, 88),
            children: [
              for (final c in list)
                Card(
                  child: ListTile(
                    leading: CircleAvatar(child: Text(c.title.isEmpty ? '?' : c.title[0].toUpperCase())),
                    title: Text(c.title, overflow: TextOverflow.ellipsis),
                    subtitle: Text(
                      c.nickname == null ? c.maskedIban : '${c.name} · ${c.maskedIban}',
                      overflow: TextOverflow.ellipsis,
                    ),
                    trailing: IconButton(
                      key: Key('deleteContact${c.id}'),
                      tooltip: s.delete,
                      icon: const Icon(Icons.delete_outline),
                      onPressed: () => _delete(c),
                    ),
                    onTap: () => Navigator.of(context).pop(c),
                  ),
                ),
            ],
          );
        },
      ),
    );
  }
}
