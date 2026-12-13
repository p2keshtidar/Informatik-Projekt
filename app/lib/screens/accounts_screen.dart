import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/account.dart';
import '../models/booking.dart';
import '../models/savings_plan.dart';
import '../models/user.dart';
import '../util/money.dart';
import '../widgets/copy_button.dart';
import '../widgets/language_switch.dart';
import 'notifications_screen.dart';
import 'savings_screen.dart';
import 'shop_screen.dart';

class AccountsScreen extends StatefulWidget {
  final User? user;
  final ApiClient? api;

  const AccountsScreen({super.key, this.user, this.api});

  @override
  State<AccountsScreen> createState() => _AccountsScreenState();
}

class _AccountsScreenState extends State<AccountsScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  late Future<List<Account>> _accounts;
  late Future<List<BookingItem>> _latest;
  late Future<int> _unread;
  late Future<List<SavingsPlan>> _plans;

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() {
    _accounts = _api.accounts();
    _latest = _loadLatest();
    _unread = _api.unreadCount();
    _plans = _loadPlans();
  }

  // Sparpläne für den Depotwert im Gesamtvermögen, bei Fehler einfach ohne Depot
  Future<List<SavingsPlan>> _loadPlans() async {
    try {
      return await _api.savings();
    } catch (_) {
      return [];
    }
  }

  Future<List<BookingItem>> _loadLatest() async {
    try {
      final accounts = await _accounts;
      final main = accounts.where((a) => a.type == 'MAIN');
      if (main.isEmpty) return [];
      final page = await _api.bookings(main.first.id);
      return page.items.take(5).toList();
    } catch (_) {
      return [];
    }
  }

  Future<void> _reload() async {
    setState(_load);
    await _accounts;
  }

  Future<void> _openNotifications() async {
    await Navigator.of(context).push(
      MaterialPageRoute(builder: (_) => NotificationsScreen(api: _api)),
    );
    if (!mounted) return;
    setState(() {
      _unread = _api.unreadCount();
    });
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return Scaffold(
      appBar: AppBar(
        title: Text(widget.user == null ? s.myAccounts : s.hello(widget.user!.firstName)),
        actions: [
          const LanguageSwitch(),
          IconButton(
            onPressed: () => Navigator.of(context)
                .push(MaterialPageRoute(builder: (_) => ShopScreen(api: _api)))
                .then((_) => _reload()),
            icon: const Icon(Icons.shopping_bag_outlined),
            tooltip: 'Shop',
          ),
          // Aktualisieren-Knopf: lädt Konten, Buchungen, Glocke und Sparpläne neu
          IconButton(
            onPressed: _reload,
            tooltip: s.refresh,
            icon: const Icon(Icons.refresh),
          ),
          FutureBuilder<int>(
            future: _unread,
            builder: (context, snapshot) {
              final count = snapshot.data ?? 0;
              return IconButton(
                onPressed: _openNotifications,
                tooltip: s.notifications,
                icon: Badge(
                  isLabelVisible: count > 0,
                  label: Text('$count'),
                  child: const Icon(Icons.notifications_outlined),
                ),
              );
            },
          ),
        ],
      ),
      body: RefreshIndicator(
        onRefresh: _reload,
        child: FutureBuilder<List<Account>>(
          future: _accounts,
          builder: (context, snapshot) {
            if (snapshot.connectionState != ConnectionState.done) {
              return const Center(child: CircularProgressIndicator());
            }
            if (snapshot.hasError) {
              return ListView(children: [
                Padding(
                  padding: const EdgeInsets.all(24),
                  child: Text('${snapshot.error}'),
                ),
              ]);
            }
            final accounts = snapshot.data!;
            return ListView(
              padding: const EdgeInsets.all(16),
              children: [
                FutureBuilder<List<SavingsPlan>>(
                  future: _plans,
                  builder: (context, snap) =>
                      _TotalCard(totalCents: totalWithDepot(accounts, snap.data ?? [])),
                ),
                const SizedBox(height: 8),
                Card(
                  child: ListTile(
                    leading: const Icon(Icons.savings_outlined),
                    title: Text(s.savingsPlans),
                    trailing: const Icon(Icons.chevron_right),
                    // nach dem Zurückkommen neu laden (z. B. nach "Auflösen" ist das Geld auf dem Girokonto)
                    onTap: () async {
                      await Navigator.of(context).push(
                        MaterialPageRoute(builder: (_) => SavingsScreen(api: _api)),
                      );
                      if (mounted) _reload();
                    },
                  ),
                ),
                for (final a in accounts) _AccountCard(account: a),
                const SizedBox(height: 16),
                Text(s.latestBookings, style: Theme.of(context).textTheme.titleMedium),
                _LatestBookings(future: _latest),
              ],
            );
          },
        ),
      ),
    );
  }
}

class _TotalCard extends StatelessWidget {
  final int totalCents;

  const _TotalCard({required this.totalCents});

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Card(
      color: scheme.primary,
      child: Padding(
        padding: const EdgeInsets.all(20),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(S.of(context).totalAssets, style: TextStyle(color: scheme.onPrimary)),
            const SizedBox(height: 8),
            Text(
              formatCents(totalCents),
              style: Theme.of(context).textTheme.headlineMedium?.copyWith(color: scheme.onPrimary),
            ),
          ],
        ),
      ),
    );
  }
}

class _AccountCard extends StatelessWidget {
  final Account account;

  const _AccountCard({required this.account});

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(20),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(account.name, style: text.titleMedium),
            const SizedBox(height: 4),
            Row(
              children: [
                Text(formatIban(account.iban), style: text.bodySmall),
                // kopiert die IBAN ohne Leerzeichen, passt direkt ins Überweisen-Feld
                CopyButton(text: account.iban, label: 'IBAN'),
              ],
            ),
            const SizedBox(height: 16),
            Text(formatCents(account.balanceCents), style: text.headlineSmall),
          ],
        ),
      ),
    );
  }
}

class _LatestBookings extends StatelessWidget {
  final Future<List<BookingItem>> future;

  const _LatestBookings({required this.future});

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<List<BookingItem>>(
      future: future,
      builder: (context, snapshot) {
        if (snapshot.connectionState != ConnectionState.done) return const SizedBox();
        final items = snapshot.data ?? [];
        if (items.isEmpty) {
          return Padding(
            padding: const EdgeInsets.all(8),
            child: Text(S.of(context).noBookings),
          );
        }
        return Column(
          children: [
            for (final b in items)
              ListTile(
                title: Text(b.counterpartyName.isEmpty ? b.description : b.counterpartyName),
                subtitle: Text('${b.bookedAt.day}.${b.bookedAt.month}.${b.bookedAt.year}'),
                trailing: Text(
                  formatCents(b.amountCents),
                  style: TextStyle(color: b.amountCents < 0 ? Colors.red : Colors.green),
                ),
              ),
          ],
        );
      },
    );
  }
}
