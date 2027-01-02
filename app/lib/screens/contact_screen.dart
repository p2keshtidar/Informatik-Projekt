import 'dart:math';

import 'package:flutter/material.dart';

import '../l10n/strings.dart';

// §6 Simuliertes Kontaktformular (FQ1): reine GUI-Simulation.
// Nach dem Absenden nur eine simulierte Eingangsbestätigung – kein Server-Aufruf,
// nichts gespeichert, keine Antwort (so verlangt es §6, kein Ticket-System).
class ContactScreen extends StatefulWidget {
  final Random? random; // Tests übergeben Random(1) für eine feste Vorgangsnummer

  const ContactScreen({super.key, this.random});

  @override
  State<ContactScreen> createState() => _ContactScreenState();
}

class _ContactScreenState extends State<ContactScreen> {
  static const recipients = ['SERVICE', 'NORDMAIN', 'TAUNUS'];
  static const topics = ['ACCOUNT', 'CARD', 'LOAN', 'SHARED', 'OTHER'];

  final _form = GlobalKey<FormState>();
  final _subject = TextEditingController();
  final _message = TextEditingController();
  late final Random _random = widget.random ?? Random();
  String _recipient = recipients.first;
  String _topic = topics.first;
  String? _ticket; // gesetzt = Bestätigung anzeigen

  @override
  void dispose() {
    _subject.dispose();
    _message.dispose();
    super.dispose();
  }

  void _send() {
    if (!_form.currentState!.validate()) return;
    FocusScope.of(context).unfocus();
    // nur angezeigt, nirgends gespeichert
    setState(() => _ticket = 'SIM-${(100000 + _random.nextInt(900000))}');
  }

  void _reset() {
    _subject.clear();
    _message.clear();
    setState(() {
      _ticket = null;
      _recipient = recipients.first;
      _topic = topics.first;
    });
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return Scaffold(
      appBar: AppBar(title: Text(s.contactTitle)),
      body: _ticket == null ? _formView(s) : _confirmation(s),
    );
  }

  Widget _formView(S s) => Form(
        key: _form,
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            Card(
              color: Theme.of(context).colorScheme.secondaryContainer,
              child: ListTile(
                key: const Key('contactSimulation'),
                leading: const Icon(Icons.info_outline),
                title: Text(s.contactSimulation),
              ),
            ),
            const SizedBox(height: 12),
            DropdownButtonFormField<String>(
              key: const Key('contactRecipient'),
              initialValue: _recipient,
              isExpanded: true,
              decoration: InputDecoration(labelText: s.contactRecipient),
              items: [
                for (final r in recipients)
                  DropdownMenuItem(
                      value: r, child: Text(s.contactRecipientName(r), overflow: TextOverflow.ellipsis)),
              ],
              onChanged: (v) => setState(() => _recipient = v ?? recipients.first),
            ),
            const SizedBox(height: 12),
            DropdownButtonFormField<String>(
              key: const Key('contactTopic'),
              initialValue: _topic,
              isExpanded: true,
              decoration: InputDecoration(labelText: s.contactTopic),
              items: [
                for (final t in topics) DropdownMenuItem(value: t, child: Text(s.contactTopicName(t))),
              ],
              onChanged: (v) => setState(() => _topic = v ?? topics.first),
            ),
            const SizedBox(height: 12),
            TextFormField(
              key: const Key('contactSubject'),
              controller: _subject,
              maxLength: 80,
              decoration: InputDecoration(labelText: s.contactSubject),
              validator: (v) => (v == null || v.trim().isEmpty) ? s.contactSubjectMissing : null,
            ),
            TextFormField(
              key: const Key('contactMessage'),
              controller: _message,
              minLines: 4,
              maxLines: 8,
              maxLength: 1000,
              decoration: InputDecoration(labelText: s.contactMessage, alignLabelWithHint: true),
              validator: (v) => (v == null || v.trim().length < 10) ? s.contactMessageShort : null,
            ),
            const SizedBox(height: 8),
            FilledButton.icon(
              key: const Key('contactSend'),
              onPressed: _send,
              icon: const Icon(Icons.send),
              label: Text(s.contactSend),
            ),
          ],
        ),
      );

  Widget _confirmation(S s) => ListView(
        padding: const EdgeInsets.all(24),
        children: [
          Icon(Icons.check_circle, size: 64, color: Theme.of(context).colorScheme.primary),
          const SizedBox(height: 16),
          Text(s.contactSentTitle,
              textAlign: TextAlign.center, style: Theme.of(context).textTheme.headlineSmall),
          const SizedBox(height: 12),
          Text(s.contactSentText(s.contactRecipientName(_recipient), _ticket!),
              key: const Key('contactSent'), textAlign: TextAlign.center),
          const SizedBox(height: 4),
          Text('${s.contactTopicName(_topic)} · ${_subject.text.trim()}',
              textAlign: TextAlign.center, style: Theme.of(context).textTheme.bodySmall),
          const SizedBox(height: 16),
          Text(s.contactSentNote,
              textAlign: TextAlign.center, style: Theme.of(context).textTheme.bodySmall),
          const SizedBox(height: 24),
          FilledButton(
            key: const Key('contactDone'),
            onPressed: () => Navigator.of(context).pop(),
            child: Text(s.done),
          ),
          const SizedBox(height: 8),
          OutlinedButton(key: const Key('contactNew'), onPressed: _reset, child: Text(s.contactNew)),
        ],
      );
}