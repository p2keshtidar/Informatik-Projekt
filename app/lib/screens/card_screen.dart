import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/card.dart';
import '../theme/app_theme.dart';
import '../util/money.dart';

// §4 Karte: Ansicht (letzte 4 Ziffern, Ablauf, Status, Tageslimit), sperren/entsperren (Notfall),
// Tageslimit ändern, physische Karte bestellen (10 €, nur einmal). Kein NFC.
class CardScreen extends StatefulWidget {
  final ApiClient? api;
  const CardScreen({super.key, this.api});

  @override
  State<CardScreen> createState() => _CardScreenState();
}

class _CardScreenState extends State<CardScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  late Future<PaymentCard> _card = _api.card();
  bool _busy = false;

  S get s => S.of(context);

  void _show(String text) => ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));

  // Aktion ausführen, neue Karte anzeigen, Fehlertext vom Server zeigen (z. B. 409 "schon bestellt")
  Future<void> _run(Future<PaymentCard> Function() action, String success) async {
    setState(() {
      _busy = true;
    });
    try {
      final card = await action();
      if (!mounted) return;
      setState(() {
        _card = Future.value(card);
      });
      _show(success);
    } on ApiException catch (e) {
      if (mounted) _show(e.message);
    } finally {
      if (mounted) {
        setState(() {
          _busy = false;
        });
      }
    }
  }

  Future<void> _changeLimit(PaymentCard card) async {
    final controller = TextEditingController(text: (card.dailyLimitCents ~/ 100).toString());
    final cents = await showDialog<int>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(s.changeLimit),
        content: TextField(
          key: const Key('limit'),
          controller: controller,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          decoration: InputDecoration(labelText: s.cardDailyLimit, helperText: s.limitHint, suffixText: '€'),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx), child: Text(s.cancel)),
          FilledButton(
            key: const Key('saveLimit'),
            onPressed: () => Navigator.pop(ctx, parseEuro(controller.text)),
            child: Text(s.save),
          ),
        ],
      ),
    );
    if (cents == null) return;
    await _run(() => _api.setCardLimit(cents), s.limitSaved);
  }

  Future<void> _orderPhysical() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(s.orderPhysical),
        content: Text(s.orderPhysicalHint),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(s.cancel)),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: Text(s.order)),
        ],
      ),
    );
    if (ok == true) await _run(_api.orderPhysicalCard, s.orderDone);
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(s.card)),
      body: FutureBuilder<PaymentCard>(
        future: _card,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) return Center(child: Text('${snap.error}'));
          final card = snap.data!;
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              // auf breiten Bildschirmen (Web) nicht riesig
              Center(
                child: ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 420),
                  child: _CardFace(card: card),
                ),
              ),
              const SizedBox(height: 16),
              Card(
                child: ListTile(
                  key: const Key('limitTile'),
                  leading: const Icon(Icons.speed),
                  title: Text(s.cardDailyLimit),
                  subtitle: Text(formatCents(card.dailyLimitCents)),
                  trailing: const Icon(Icons.edit),
                  onTap: _busy ? null : () => _changeLimit(card),
                ),
              ),
              const SizedBox(height: 8),
              card.locked
                  ? FilledButton.icon(
                      key: const Key('unlock'),
                      onPressed: _busy ? null : () => _run(_api.unlockCard, s.cardUnlockedInfo),
                      icon: const Icon(Icons.lock_open),
                      label: Text(s.unlockCard),
                    )
                  : FilledButton.icon(
                      key: const Key('lock'),
                      style: FilledButton.styleFrom(backgroundColor: Theme.of(context).colorScheme.error),
                      onPressed: _busy ? null : () => _run(_api.lockCard, s.cardLockedInfo),
                      icon: const Icon(Icons.lock),
                      label: Text(s.lockCard),
                    ),
              const SizedBox(height: 8),
              if (card.physicalOrdered && card.physicalOrderedAt != null)
                ListTile(
                  leading: const Icon(Icons.local_shipping_outlined),
                  title: Text(s.physicalOrderedOn(formatDateTime(card.physicalOrderedAt!))),
                )
              else
                OutlinedButton.icon(
                  key: const Key('order'),
                  onPressed: _busy ? null : _orderPhysical,
                  icon: const Icon(Icons.credit_card),
                  label: Text(s.orderPhysical),
                ),
              const SizedBox(height: 16),
              Text(s.noNfc, style: Theme.of(context).textTheme.bodySmall),
            ],
          );
        },
      ),
    );
  }
}

// Die Karte als farbige Fläche, gesperrt = grau
class _CardFace extends StatelessWidget {
  final PaymentCard card;
  const _CardFace({required this.card});

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    final colors = card.locked ? [Colors.grey.shade700, Colors.grey.shade500] : AppColors.accountGradient('MAIN');
    const white = TextStyle(color: Colors.white);

    return AspectRatio(
      aspectRatio: 1.586, // Scheckkarten-Format
      child: Container(
        padding: const EdgeInsets.all(20),
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(16),
          gradient: LinearGradient(colors: colors, begin: Alignment.topLeft, end: Alignment.bottomRight),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(children: [
              const Expanded(
                child: Text('PHD Kontor', style: TextStyle(color: Colors.white, fontWeight: FontWeight.bold)),
              ),
              Chip(
                avatar: Icon(card.locked ? Icons.lock : Icons.check_circle, size: 18),
                label: Text(card.locked ? s.cardLocked : s.cardActive),
              ),
            ]),
            const Spacer(),
            FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(card.maskedNumber,
                  style: white.copyWith(fontSize: 24, letterSpacing: 2, fontWeight: FontWeight.w600)),
            ),
            const SizedBox(height: 8),
            Text('${s.validUntil} ${card.expiry}', style: white),
          ],
        ),
      ),
    );
  }
}
