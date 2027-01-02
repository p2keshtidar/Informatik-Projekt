import 'package:flutter/material.dart';

import '../l10n/faq.dart';
import '../l10n/strings.dart';
import 'contact_screen.dart';

// §6 Hilfe (FQ1): statischer FAQ-Bereich mit Suche + Weg zum simulierten Kontaktformular.
// Kein Server-Aufruf – die Fragen stehen fest in l10n/faq.dart (DE + EN).
class HelpScreen extends StatefulWidget {
  const HelpScreen({super.key});

  @override
  State<HelpScreen> createState() => _HelpScreenState();
}

class _HelpScreenState extends State<HelpScreen> {
  final _search = TextEditingController();
  String _query = '';

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  bool _matches(FaqEntry e) {
    if (_query.isEmpty) return true;
    final q = _query.toLowerCase();
    return e.question.toLowerCase().contains(q) || e.answer.toLowerCase().contains(q);
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    // nur Abschnitte mit mindestens einer passenden Frage
    final sections = [
      for (final section in faqSections(s))
        if (section.entries.any(_matches))
          FaqSection(section.title, section.entries.where(_matches).toList()),
    ];
    return Scaffold(
      appBar: AppBar(title: Text(s.help)),
      body: ListView(
        padding: const EdgeInsets.all(12),
        children: [
          TextField(
            key: const Key('faqSearch'),
            controller: _search,
            decoration: InputDecoration(
              labelText: s.faqSearch,
              prefixIcon: const Icon(Icons.search),
              suffixIcon: _query.isEmpty
                  ? null
                  : IconButton(
                      icon: const Icon(Icons.clear),
                      onPressed: () {
                        _search.clear();
                        setState(() => _query = '');
                      },
                    ),
            ),
            onChanged: (v) => setState(() => _query = v.trim()),
          ),
          const SizedBox(height: 8),
          if (sections.isEmpty)
            Padding(padding: const EdgeInsets.all(24), child: Center(child: Text(s.faqNoResult))),
          for (final section in sections) ...[
            Padding(
              padding: const EdgeInsets.fromLTRB(4, 16, 4, 4),
              child: Text(section.title, style: Theme.of(context).textTheme.titleMedium),
            ),
            Card(
              child: Column(
                children: [
                  for (final e in section.entries)
                    ExpansionTile(
                      key: Key('faq-${e.question}'),
                      // bei einer Suche gleich aufgeklappt
                      initiallyExpanded: _query.isNotEmpty,
                      title: Text(e.question),
                      childrenPadding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
                      expandedCrossAxisAlignment: CrossAxisAlignment.start,
                      children: [Text(e.answer)],
                    ),
                ],
              ),
            ),
          ],
          const SizedBox(height: 16),
          Card(
            child: ListTile(
              key: const Key('openContact'),
              leading: const Icon(Icons.mail_outline),
              title: Text(s.contactTitle),
              subtitle: Text(s.contactIntro),
              trailing: const Icon(Icons.chevron_right),
              onTap: () => Navigator.of(context)
                  .push(MaterialPageRoute(builder: (_) => const ContactScreen())),
            ),
          ),
        ],
      ),
    );
  }
}