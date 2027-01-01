import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/account.dart';
import '../models/booking.dart';
import '../models/savings_plan.dart';
import '../models/user.dart';
import '../theme/app_theme.dart';
import '../util/money.dart';
import '../widgets/amount_text.dart';
import '../widgets/category_icon.dart';
import '../widgets/copy_button.dart';
import '../widgets/language_switch.dart';
import 'notifications_screen.dart';
import 'card_screen.dart';
import 'finance_screen.dart';
import 'loan_screen.dart';
import 'savings_screen.dart';
import 'shared_accounts_screen.dart';
import 'shop_screen.dart';
import 'statements_screen.dart';

class AccountsScreen extends StatefulWidget {
  final User? user;
  final ApiClient? api;

  const AccountsScreen({super.key, this.user, this.api});

  @override
  State<AccountsScreen> createState() => _AccountsScreenState();
}

class _AccountsScreenState extends State<AccountsScreen> with WidgetsBindingObserver {
  // RF1 (§5 „in Echtzeit“): alle 30 s und beim Zurückkommen in die App neu laden
  static const refreshEvery = Duration(seconds: 30);
  late final ApiClient _api = widget.api ?? ApiClient();
  Timer? _timer;
  late Future<List<Account>> _accounts;
  late Future<List<BookingItem>> _latest;
  late Future<int> _unread;
  late Future<List<SavingsPlan>> _plans;

  @override
  void initState() {
    super.initState();
    _load();
    WidgetsBinding.instance.addObserver(this);
    _timer = Timer.periodic(refreshEvery, (_) => _refreshQuietly());
  }

  @override
  void dispose() {
    _timer?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  // App kommt aus dem Hintergrund zurück (Handy) → sofort neu laden
  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _refreshQuietly();
  }

  // neu laden ohne Ladekreis: erst wenn alle neuen Daten da sind, wird getauscht.
  // SynchronousFuture statt Future.value: sonst zeigt der FutureBuilder kurz den Ladekreis
  // und die Liste springt alle 30 s nach oben.
  Future<void> _refreshQuietly() async {
    if (!mounted) return;
    try {
      final accounts = await _api.accounts();
      final unread = await _api.unreadCount();
      final latest = await _loadLatest(Future.value(accounts));
      final plans = await _loadPlans();
      if (!mounted) return;
      setState(() {
        _accounts = SynchronousFuture(accounts);
        _unread = SynchronousFuture(unread);
        _latest = SynchronousFuture(latest);
        _plans = SynchronousFuture(plans);
      });
    } catch (_) {
      // offline oder Server weg: alte Daten stehen lassen
    }
  }

  void _load() {
    _accounts = _api.accounts();
    _latest = _loadLatest(_accounts);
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

  Future<List<BookingItem>> _loadLatest(Future<List<Account>> future) async {
    try {
      final accounts = await future;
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
                Card(
                  child: ListTile(
                    leading: const Icon(Icons.group_outlined),
                    title: Text(s.sharedAccounts),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () async {
                      await Navigator.of(context).push(
                        MaterialPageRoute(builder: (_) => SharedAccountsScreen(api: _api)),
                      );
                      if (mounted) _reload();
                    },
                  ),
                ),
                Card(
                  child: ListTile(
                    leading: const Icon(Icons.credit_card),
                    title: Text(s.card),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () async {
                      await Navigator.of(context).push(
                        MaterialPageRoute(builder: (_) => CardScreen(api: _api)),
                      );
                      if (mounted) _reload(); // Gebühr der physischen Karte ändert den Kontostand
                    },
                  ),
                ),
                Card(
                  child: ListTile(
                    leading: const Icon(Icons.request_quote_outlined),
                    title: Text(s.loans),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () async {
                      await Navigator.of(context).push(
                        MaterialPageRoute(builder: (_) => LoansScreen(api: _api)),
                      );
                      if (mounted) _reload();
                    },
                  ),
                ),
                for (final a in accounts) _AccountCard(account: a),
                // FA1a Finanzanalyse: Wohin geht das Geld, was ist frei, was kann ich sparen?
                Card(
                  child: ListTile(
                    key: const Key('financeAnalysis'),
                    leading: const Icon(Icons.insights),
                    title: Text(s.financeAnalysis),
                    subtitle: Text(s.financeSubtitle),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () async {
                      await Navigator.of(context).push(
                        MaterialPageRoute(builder: (_) => FinanceScreen(api: _api)),
                      );
                      if (mounted) _reload();
                    },
                  ),
                ),
                // AU1a Kontoauszüge: monatlich als PDF, Umsätze als CSV (§7)
                Card(
                  child: ListTile(
                    key: const Key('statements'),
                    leading: const Icon(Icons.description_outlined),
                    title: Text(s.statements),
                    subtitle: Text(s.statementsSubtitle),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () => Navigator.of(context).push(
                      MaterialPageRoute(builder: (_) => StatementsScreen(api: _api)),
                    ),
                  ),
                ),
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
      clipBehavior: Clip.antiAlias,
      child: Container(
        // Verlauf Grün → Blau: Gesamtvermögen sticht als erstes ins Auge
        decoration: BoxDecoration(
          gradient: LinearGradient(colors: [scheme.primary, scheme.secondary]),
        ),
        padding: const EdgeInsets.all(20),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(S.of(context).totalAssets, style: TextStyle(color: scheme.onPrimary, fontSize: 16)),
            const SizedBox(height: 8),
            Text(
              formatCents(totalCents),
              style: TextStyle(color: scheme.onPrimary, fontSize: 34, fontWeight: FontWeight.bold),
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
    const onCard = Colors.white; // auf den farbigen Karten in hell und dunkel gut lesbar
    return Card(
      clipBehavior: Clip.antiAlias,
      child: Container(
        // jede Kontoart hat ihre eigene Farbe (Girokonto grün, Sparkonto blau, Gemeinschaft lila, Kredit orange)
        decoration: BoxDecoration(
          gradient: LinearGradient(colors: AppColors.accountGradient(account.type)),
        ),
        padding: const EdgeInsets.all(20),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(account.name, style: const TextStyle(color: onCard, fontSize: 18, fontWeight: FontWeight.w600)),
            const SizedBox(height: 4),
            Row(
              children: [
                // Flexible: auf schmalen Handys (375 px) wird die IBAN gekürzt statt überzulaufen
                Flexible(
                  child: Text(formatIban(account.iban),
                      overflow: TextOverflow.ellipsis, style: const TextStyle(color: onCard, fontSize: 15)),
                ),
                // kopiert die IBAN ohne Leerzeichen, passt direkt ins Überweisen-Feld
                CopyButton(text: account.iban, label: 'IBAN', color: onCard),
              ],
            ),
            const SizedBox(height: 16),
            Text(formatCents(account.balanceCents),
                style: const TextStyle(color: onCard, fontSize: 28, fontWeight: FontWeight.bold)),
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
                leading: CategoryIcon(category: b.category),
                title: Text(b.counterpartyName.isEmpty ? b.description : b.counterpartyName),
                subtitle: Text(formatDateTime(b.bookedAt)),
                trailing: AmountText(b.amountCents),
              ),
          ],
        );
      },
    );
  }
}
