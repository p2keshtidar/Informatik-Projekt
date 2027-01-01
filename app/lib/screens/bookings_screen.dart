import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/booking.dart';
import '../util/money.dart';
import '../util/save_file.dart';
import '../widgets/amount_text.dart';
import '../widgets/booking_filter.dart';
import '../widgets/category_icon.dart';
import 'booking_detail_screen.dart';
import 'categories_screen.dart';

// Umsätze eines Kontos. Ohne accountId: das Girokonto (MAIN) des Nutzers.
// Auch für Sparkonto, Kreditkonto und Gemeinschaftskonto (accountId mitgeben).
class BookingsScreen extends StatefulWidget {
  final int? accountId;
  final ApiClient? api;
  final String? title;
  final BookingFilter filter; // Startfilter (z. B. aus Tests)
  final FileSaver saver; // CSV-Export (AU1a); Tests übergeben eine eigene Funktion

  const BookingsScreen(
      {super.key,
      this.accountId,
      this.api,
      this.title,
      this.filter = const BookingFilter(),
      this.saver = saveFile});

  @override
  State<BookingsScreen> createState() => _BookingsScreenState();
}

class _BookingsScreenState extends State<BookingsScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  final _search = TextEditingController();
  final _items = <BookingItem>[];
  int? _accountId;
  late BookingFilter _filter = widget.filter;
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
      final result = await _api.bookings(_accountId!,
          q: _search.text.trim(),
          page: page,
          from: _filter.from,
          to: _filter.to,
          minCents: _filter.minCents,
          maxCents: _filter.maxCents);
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

  void _setFilter(BookingFilter f) {
    setState(() => _filter = f);
    _load(reset: true);
  }

  // §7 CSV-Export (AU1a): genau die Umsätze, die gerade gefiltert/gesucht sind
  Future<void> _exportCsv() async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      _accountId ??= widget.accountId ??
          (await _api.accounts()).firstWhere((a) => a.type == 'MAIN').id;
      final bytes = await _api.bookingsCsv(_accountId!,
          q: _search.text.trim(),
          from: _filter.from,
          to: _filter.to,
          minCents: _filter.minCents,
          maxCents: _filter.maxCents);
      await widget.saver(bytes, 'Umsaetze-$_accountId.csv', 'text/csv');
    } on ApiException catch (e) {
      messenger.hideCurrentSnackBar();
      messenger.showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  Future<void> _openFilter() async {
    final f = await showBookingFilterDialog(context, _filter);
    if (f != null) _setFilter(f);
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return Scaffold(
      appBar: AppBar(
        title: Text(widget.title ?? s.navBookings),
        actions: [
          IconButton(
            key: const Key('categoriesButton'),
            onPressed: () => Navigator.of(context).push(
              MaterialPageRoute(builder: (_) => CategoriesScreen(api: _api)),
            ),
            tooltip: s.categories,
            icon: const Icon(Icons.label_outline),
          ),
          IconButton(
            key: const Key('csvButton'),
            onPressed: _exportCsv,
            tooltip: s.exportCsvFiltered,
            icon: const Icon(Icons.download),
          ),
          IconButton(
            key: const Key('filterButton'),
            onPressed: _openFilter,
            tooltip: s.filter,
            icon: Badge(isLabelVisible: !_filter.isEmpty, child: const Icon(Icons.filter_list)),
          ),
        ],
      ),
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
          if (!_filter.isEmpty)
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 12),
              child: Align(
                alignment: Alignment.centerLeft,
                child: BookingFilterChips(filter: _filter, onChanged: _setFilter),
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
                  if (i < _items.length) {
                    return _BookingTile(item: _items[i], api: _api, onChanged: () => _load(reset: true));
                  }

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
  final ApiClient api;
  final VoidCallback onChanged; // Kategorie geändert → Liste neu laden (KA1a)

  const _BookingTile({required this.item, required this.api, required this.onChanged});

  @override
  Widget build(BuildContext context) {
    return ListTile(
      leading: CategoryIcon(category: item.category),
      title: Text(item.counterpartyName.isEmpty ? item.description : item.counterpartyName),
      subtitle: Text('${formatDateTime(item.bookedAt)} · ${item.description}'
          '${item.category == null ? '' : ' · ${item.category}'}'),
      trailing: AmountText(item.amountCents),
      onTap: () async {
        final changed = await Navigator.of(context).push<bool>(
          MaterialPageRoute(builder: (_) => BookingDetailScreen(bookingId: item.id, api: api)),
        );
        if (changed == true) onChanged();
      },
    );
  }
}
