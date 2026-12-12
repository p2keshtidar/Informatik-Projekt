import 'package:flutter/material.dart';
import 'package:uuid/uuid.dart';

import '../api/api_client.dart';
import '../models/shop.dart';
import '../util/money.dart';

// §3.1 Online-Shop: Händler → Produkte → mit der Karte kaufen · eigene Abos kündigen
class ShopScreen extends StatefulWidget {
  final ApiClient? api;

  const ShopScreen({super.key, this.api});

  @override
  State<ShopScreen> createState() => _ShopScreenState();
}

class _ShopScreenState extends State<ShopScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  late final Future<List<Merchant>> _merchants = _api.merchants();
  late Future<List<Subscription>> _subscriptions = _api.subscriptions();

  void _reloadSubscriptions() {
    setState(() {
      _subscriptions = _api.subscriptions();
    });
  }

  Future<void> _cancel(Subscription s) async {
    try {
      await _api.cancelSubscription(s.id);
      if (!mounted) return;
      ScaffoldMessenger.of(context)
          .showSnackBar(SnackBar(content: Text('${s.merchant} gekündigt')));
      _reloadSubscriptions();
    } on ApiException catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(SnackBar(content: Text(e.message)));
      }
    }
  }

  Future<void> _openMerchant(Merchant m) async {
    await Navigator.of(context).push(
        MaterialPageRoute(builder: (_) => ProductsScreen(merchant: m, api: _api)));
    if (mounted) _reloadSubscriptions();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Shop')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Text('Händler', style: Theme.of(context).textTheme.titleMedium),
          FutureBuilder<List<Merchant>>(
            future: _merchants,
            builder: (context, snapshot) {
              if (snapshot.hasError) return Text('${snapshot.error}');
              if (!snapshot.hasData) return const LinearProgressIndicator();
              return Column(children: [
                for (final m in snapshot.data!)
                  Card(
                    child: ListTile(
                      leading: const Icon(Icons.storefront),
                      title: Text(m.name),
                      subtitle: Text(m.category),
                      trailing: const Icon(Icons.chevron_right),
                      onTap: () => _openMerchant(m),
                    ),
                  ),
              ]);
            },
          ),
          const SizedBox(height: 16),
          Text('Meine Abos', style: Theme.of(context).textTheme.titleMedium),
          FutureBuilder<List<Subscription>>(
            future: _subscriptions,
            builder: (context, snapshot) {
              if (snapshot.hasError) return Text('${snapshot.error}');
              if (!snapshot.hasData) return const LinearProgressIndicator();
              final active = snapshot.data!.where((s) => s.active).toList();
              if (active.isEmpty) {
                return const Padding(
                    padding: EdgeInsets.all(8), child: Text('Keine aktiven Abos'));
              }
              return Column(children: [
                for (final s in active)
                  ListTile(
                    leading: const Icon(Icons.autorenew),
                    title: Text('${s.merchant} · ${s.product}'),
                    subtitle: Text('${formatCents(s.monthlyCents)} pro Monat'),
                    trailing: TextButton(
                        onPressed: () => _cancel(s), child: const Text('Kündigen')),
                  ),
              ]);
            },
          ),
        ],
      ),
    );
  }
}

// Produkte eines Händlers, Kauf mit Bestätigung
class ProductsScreen extends StatelessWidget {
  final Merchant merchant;
  final ApiClient? api;

  const ProductsScreen({super.key, required this.merchant, this.api});

  Future<void> _buy(BuildContext context, ApiClient api, Product p) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(p.subscription ? 'Abo abschließen?' : 'Kaufen?'),
        content: Text('${merchant.name} · ${p.name}\n${formatCents(p.priceCents)}'
            '${p.subscription ? ' pro Monat' : ''} mit deiner Karte bezahlen.'),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: const Text('Abbrechen')),
          FilledButton(
              onPressed: () => Navigator.pop(context, true),
              child: const Text('Bezahlen')),
        ],
      ),
    );
    if (ok != true || !context.mounted) return;
    try {
      final balance = await api.purchase(
          productId: p.id, idempotencyKey: const Uuid().v4());
      if (!context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Bezahlt. Neuer Kontostand: ${formatCents(balance)}')),
      );
    } on ApiException catch (e) {
      if (context.mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(SnackBar(content: Text(e.message)));
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final client = api ?? ApiClient();
    return Scaffold(
      appBar: AppBar(title: Text(merchant.name)),
      body: FutureBuilder<List<Product>>(
        future: client.products(merchant.id),
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snapshot.hasError) return Center(child: Text('${snapshot.error}'));
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              for (final p in snapshot.data!)
                Card(
                  child: ListTile(
                    title: Text(p.name),
                    subtitle: Text(p.subscription
                        ? '${formatCents(p.priceCents)} pro Monat (Abo)'
                        : formatCents(p.priceCents)),
                    trailing: FilledButton(
                      onPressed: () => _buy(context, client, p),
                      child: Text(p.subscription ? 'Abo' : 'Kaufen'),
                    ),
                  ),
                ),
            ],
          );
        },
      ),
    );
  }
}