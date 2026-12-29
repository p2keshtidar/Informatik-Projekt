import 'package:flutter/material.dart';
import 'package:uuid/uuid.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/booking.dart';
import '../models/contact.dart';
import '../theme/app_theme.dart';
import '../util/money.dart';
import 'contacts_screen.dart';

// Überweisung an andere PHD-Kontor-Nutzer (IBAN, E-Mail oder Telefon).
// Mit fromSharedAccountId: vom Gemeinschaftskonto (GK3), sonst vom Girokonto.
class TransferScreen extends StatefulWidget {
  final ApiClient? api;
  final int? fromSharedAccountId;

  const TransferScreen({super.key, this.api, this.fromSharedAccountId});

  @override
  State<TransferScreen> createState() => _TransferScreenState();
}

class _TransferScreenState extends State<TransferScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  final _form = GlobalKey<FormState>();
  final _recipient = TextEditingController();
  final _amount = TextEditingController();
  final _purpose = TextEditingController();

  // Ein Key pro Überweisung: doppelt tippen bucht nicht doppelt
  String _key = const Uuid().v4();
  Recipient? _checked;
  bool _sending = false;
  String? _error;
  bool _saveContact = false; // AB1a: Empfänger nach der Überweisung ins Adressbuch

  @override
  void dispose() {
    _recipient.dispose();
    _amount.dispose();
    _purpose.dispose();
    super.dispose();
  }

  Future<void> _check() async {
    setState(() {
      _error = null;
      _checked = null;
    });
    try {
      final r = await _api.checkRecipient(_recipient.text.trim());
      if (mounted) setState(() => _checked = r);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  Future<void> _send() async {
    if (!_form.currentState!.validate()) return;
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      final shared = widget.fromSharedAccountId;
      final balance = shared == null
          ? await _api.transfer(
              recipient: _recipient.text.trim(),
              amountCents: parseEuro(_amount.text)!,
              purpose: _purpose.text.trim(),
              idempotencyKey: _key,
              saveContact: _saveContact,
            )
          : await _api.transferShared(
              shared,
              recipient: _recipient.text.trim(),
              amountCents: parseEuro(_amount.text)!,
              purpose: _purpose.text.trim(),
              idempotencyKey: _key,
            );
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Überwiesen. Neuer Kontostand: ${formatCents(balance)}')),
      );
      _form.currentState!.reset();
      _recipient.clear();
      _amount.clear();
      _purpose.clear();
      setState(() {
        _checked = null;
        _saveContact = false;
        _key = const Uuid().v4();
      });
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  // Adressbuch öffnen, angetippten Empfänger übernehmen
  Future<void> _pickContact() async {
    final c = await Navigator.of(context).push<Contact>(
      MaterialPageRoute(builder: (_) => ContactsScreen(api: _api)),
    );
    if (c == null || !mounted) return;
    setState(() {
      _recipient.text = c.iban;
      _checked = null;
    });
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return Scaffold(
      appBar: AppBar(
        title: const Text('Überweisen'),
        actions: [
          IconButton(
            key: const Key('openContacts'),
            tooltip: s.contacts,
            icon: const Icon(Icons.contacts),
            onPressed: _pickContact,
          ),
        ],
      ),
      body: Form(
        key: _form,
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            TextFormField(
              key: const Key('recipient'),
              controller: _recipient,
              onChanged: (_) {
                if (_checked != null) setState(() => _checked = null);
              },
              decoration: InputDecoration(
                labelText: 'Empfänger: IBAN, E-Mail oder Telefon',
                suffixIcon: IconButton(
                  onPressed: _check,
                  tooltip: 'Prüfen',
                  icon: const Icon(Icons.person_search),
                ),
              ),
              validator: (v) => (v ?? '').trim().isEmpty ? 'Bitte Empfänger eingeben' : null,
            ),
            if (_checked != null)
              ListTile(
                leading: Icon(Icons.verified_user, color: AppColors.of(context).income),
                title: Text(_checked!.name),
                subtitle: Text(_checked!.maskedIban),
              ),
            const SizedBox(height: 12),
            TextFormField(
              key: const Key('amount'),
              controller: _amount,
              keyboardType: const TextInputType.numberWithOptions(decimal: true),
              decoration: const InputDecoration(labelText: 'Betrag in €', hintText: '12,50'),
              validator: (v) {
                final cents = parseEuro(v ?? '');
                if (cents == null) return 'Ungültiger Betrag';
                if (cents <= 0) return 'Der Betrag muss größer als 0 sein';
                return null;
              },
            ),
            const SizedBox(height: 12),
            TextFormField(
              key: const Key('purpose'),
              controller: _purpose,
              maxLength: 140,
              decoration: const InputDecoration(labelText: 'Verwendungszweck'),
              validator: (v) => (v ?? '').trim().isEmpty ? 'Bitte Verwendungszweck eingeben' : null,
            ),
            // nur vom Girokonto (das Backend speichert nur bei /api/transfers)
            if (widget.fromSharedAccountId == null)
              CheckboxListTile(
                key: const Key('saveContact'),
                contentPadding: EdgeInsets.zero,
                controlAffinity: ListTileControlAffinity.leading,
                value: _saveContact,
                onChanged: (v) => setState(() => _saveContact = v ?? false),
                title: Text(s.saveRecipient),
              ),
            if (_error != null)
              Padding(
                padding: const EdgeInsets.only(bottom: 12),
                child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
              ),
            FilledButton.icon(
              onPressed: _sending ? null : _send,
              icon: const Icon(Icons.send),
              label: Text(_sending ? 'Wird gesendet…' : 'Überweisen'),
            ),
          ],
        ),
      ),
    );
  }
}
