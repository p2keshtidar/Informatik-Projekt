import 'package:flutter/material.dart';

import '../theme/app_theme.dart';
import '../util/money.dart';

// Betrag mit Vorzeichen, grün (rein) oder rot (raus), fett und gut lesbar – überall gleich
class AmountText extends StatelessWidget {
  final int cents;
  final double fontSize;

  const AmountText(this.cents, {super.key, this.fontSize = 17});

  @override
  Widget build(BuildContext context) {
    final incoming = cents >= 0;
    return Text(
      '${incoming ? '+' : ''}${formatCents(cents)}',
      style: TextStyle(
        fontSize: fontSize,
        fontWeight: FontWeight.bold,
        color: amountColor(context, cents),
      ),
    );
  }
}
