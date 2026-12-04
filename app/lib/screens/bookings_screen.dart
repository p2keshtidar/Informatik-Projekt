import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../models/booking.dart';
import '../util/money.dart';
import 'booking_detail_screen.dart';

// Umsätze eines Kontos. Ohne accountId: das Girokonto (MAIN) des Nutzers.
class BookingsScreen extends StatefulWidget {
  final int? accountId;
  final ApiClient? api;

  const BookingsScreen({super.key, this.accountId, this.api});

  @override
  State<BookingsScreen> createState() => _BookingsScreenState();
}

class _BookingsScreenState extends State<BookingsScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  final _search = TextEditingController();
  final _items = <BookingItem>[];
  int? _accountId;
  int _page = 0;
  bool _hasMore = false;
  bool _loading = true;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load(reset: true);
  }

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  Future<void> _load({required bool reset}) async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      _accountId ??= widget.accountId ??
          (await _api.accounts()).firstWhere((a) => a.type == 'MAIN').id;
      final page = reset ? 0 : _page + 1;
      final result = await _api.bookings(_accountId!, q: _search.text.trim(), page: page);
      if (!mounted) return;
      setState(() {
        if (reset) _items.clear();
        _items.addAll(result.items);
        _page = page;
        _hasMore = result.hasMore;
      });
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Umsätze')),
      body: Column(
        children: [
          Padding(
            padding: const EdgeInsets.all(12),
            child: TextField(
              controller: _search,
              textInputAction: TextInputAction.search,
              onSubmitted: (_) => _load(reset: true),
              decoration: const InputDecoration(
                hintText: 'Suchen (Name, Zweck, Kategorie)',
                prefixIcon: Icon(Icons.search),
              ),
            ),
          ),
          if (_error != null) Padding(padding: const EdgeInsets.all(12), child: Text(_error!)),
          Expanded(
            child: RefreshIndicator(
              onRefresh: () => _load(reset: true),
              child: ListView.separated(
                itemCount: _items.length + 1,
                separatorBuilder: (_, _) => const Divider(height: 1),
                itemBuilder: (context, i) {
                  if (i < _items.length) return _BookingTile(item: _items[i]);
                  if (_loading) {
                    return const Padding(
                      padding: EdgeInsets.all(24),
                      child: Center(child: CircularProgressIndicator()),
                    );
                  }
                  if (_hasMore) {
                    return TextButton(
                        onPressed: () => _load(reset: false), child: const Text('Mehr laden'));
                  }
                  return Padding(
                    padding: const EdgeInsets.all(24),
                    child: Center(
                        child: Text(_items.isEmpty ? 'Keine Umsätze' : 'Keine weiteren Umsätze')),
                  );
                },
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _BookingTile extends StatelessWidget {
  final BookingItem item;

  const _BookingTile({required this.item});

  @override
  Widget build(BuildContext context) {
    final d = item.bookedAt;
    final incoming = item.amountCents >= 0;
    return ListTile(
      title: Text(item.counterpartyName.isEmpty ? item.description : item.counterpartyName),
      subtitle: Text('${d.day}.${d.month}.${d.year} · ${item.description}'
          '${item.category == null ? '' : ' · ${item.category}'}'),
      trailing: Text(
        '${incoming ? '+' : ''}${formatCents(item.amountCents)}',
        style: TextStyle(
          fontWeight: FontWeight.bold,
          color: incoming ? Colors.green.shade700 : Colors.red.shade700,
        ),
      ),
      onTap: () => Navigator.of(context).push(
        MaterialPageRoute(builder: (_) => BookingDetailScreen(bookingId: item.id)),
      ),
    );
  }
}
