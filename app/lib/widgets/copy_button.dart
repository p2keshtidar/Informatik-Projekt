import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../l10n/strings.dart';

// Kleiner Kopieren-Knopf: legt den Text in die Zwischenablage und zeigt kurz "... kopiert"
class CopyButton extends StatelessWidget {
  final String text;
  final String label; // was kopiert wird, z. B. "IBAN"
  final Color? color; // z. B. weiß auf den farbigen Kontokarten

  const CopyButton({super.key, required this.text, required this.label, this.color});

  @override
  Widget build(BuildContext context) {
    return IconButton(
      icon: Icon(Icons.copy, size: 18, color: color),
      tooltip: S.of(context).copyTooltip(label),
      visualDensity: VisualDensity.compact,
      onPressed: () async {
        final copied = S.of(context).copied(label);
        await Clipboard.setData(ClipboardData(text: text));
        if (!context.mounted) return;
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(copied)));
      },
    );
  }
}
