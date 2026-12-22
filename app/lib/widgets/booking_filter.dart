import 'package:flutter/material.dart';

import '../l10n/strings.dart';
import '../util/money.dart';

// §2 Filter der Umsatzliste: Zeitraum von/bis + Betrag von/bis (ohne Vorzeichen, in Cent)
class BookingFilter {
  final DateTime? from;
  final DateTime? to;
  final int? minCents;
  final int? maxCents;

  const BookingFilter({this.from, this.to, this.minCents, this.maxCents});

  bool get isEmpty => from == null && to == null && minCents == null && maxCents == null;

  BookingFilter withoutPeriod() => BookingFilter(minCents: minCents, maxCents: maxCents);
  BookingFilter withoutMin() => BookingFilter(from: from, to: to, maxCents: maxCents);
  BookingFilter withoutMax() => BookingFilter(from: from, to: to, minCents: minCents);
}

String _day(DateTime d) =>
    '${d.day.toString().padLeft(2, '0')}.${d.month.toString().padLeft(2, '0')}.${d.year}';

// Dialog: gibt den neuen Filter zurück (oder null bei Abbrechen)
Future<BookingFilter?> showBookingFilterDialog(BuildContext context, BookingFilter current) {
  return showDialog<BookingFilter>(
    context: context,
    builder: (_) => _FilterDialog(current: current),
  );
}

class _FilterDialog extends StatefulWidget {
  final BookingFilter current;

  const _FilterDialog({required this.current});

  @override
  State<_FilterDialog> createState() => _FilterDialogState();
}

class _FilterDialogState extends State<_FilterDialog> {
  late DateTimeRange? _range = widget.current.from == null || widget.current.to == null
      ? null
      : DateTimeRange(start: widget.current.from!, end: widget.current.to!);
  late final _min = TextEditingController(text: _euro(widget.current.minCents));
  late final _max = TextEditingController(text: _euro(widget.current.maxCents));
  String? _error;

  static String _euro(int? cents) =>
      cents == null ? '' : (cents / 100).toStringAsFixed(2).replaceAll('.', ',');

  @override
  void dispose() {
    _min.dispose();
    _max.dispose();
    super.dispose();
  }

  Future<void> _pickRange() async {
    final now = DateTime.now();
    final r = await showDateRangePicker(
      context: context,
      firstDate: DateTime(now.year - 5),
      lastDate: DateTime(now.year + 5),
      initialDateRange: _range,
    );
    if (r != null && mounted) setState(() => _range = r);
  }

  void _apply() {
    final s = S.of(context);
    int? parse(TextEditingController c) => c.text.trim().isEmpty ? null : parseEuro(c.text);
    final min = parse(_min);
    final max = parse(_max);
    if ((_min.text.trim().isNotEmpty && min == null) ||
        (_max.text.trim().isNotEmpty && max == null)) {
      setState(() => _error = s.invalidAmount);
      return;
    }
    if (min != null && max != null && min > max) {
      setState(() => _error = '${s.amountFrom} > ${s.amountTo}');
      return;
    }
    Navigator.pop(context,
        BookingFilter(from: _range?.start, to: _range?.end, minCents: min, maxCents: max));
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return AlertDialog(
      title: Text(s.filter),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: const Icon(Icons.date_range),
              title: Text(s.period),
              subtitle: Text(_range == null
                  ? s.choosePeriod
                  : '${_day(_range!.start)} – ${_day(_range!.end)}'),
              onTap: _pickRange,
            ),
            TextField(
              key: const Key('minAmount'),
              controller: _min,
              keyboardType: const TextInputType.numberWithOptions(decimal: true),
              decoration: InputDecoration(labelText: s.amountFrom),
            ),
            const SizedBox(height: 8),
            TextField(
              key: const Key('maxAmount'),
              controller: _max,
              keyboardType: const TextInputType.numberWithOptions(decimal: true),
              decoration: InputDecoration(labelText: s.amountTo),
            ),
            if (_error != null)
              Padding(
                padding: const EdgeInsets.only(top: 8),
                child: Text(_error!,
                    style: TextStyle(color: Theme.of(context).colorScheme.error)),
              ),
          ],
        ),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context, const BookingFilter()),
            child: Text(s.reset)),
        FilledButton(onPressed: _apply, child: Text(s.apply)),
      ],
    );
  }
}

// aktive Filter als Chips; antippen auf das x entfernt den Filter
class BookingFilterChips extends StatelessWidget {
  final BookingFilter filter;
  final ValueChanged<BookingFilter> onChanged;

  const BookingFilterChips({super.key, required this.filter, required this.onChanged});

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return Wrap(
      spacing: 8,
      runSpacing: 4,
      children: [
        if (filter.from != null && filter.to != null)
          InputChip(
            label: Text('${_day(filter.from!)} – ${_day(filter.to!)}'),
            onDeleted: () => onChanged(filter.withoutPeriod()),
          ),
        if (filter.minCents != null)
          InputChip(
            label: Text(s.fromAmount(formatCents(filter.minCents!))),
            onDeleted: () => onChanged(filter.withoutMin()),
          ),
        if (filter.maxCents != null)
          InputChip(
            label: Text(s.toAmount(formatCents(filter.maxCents!))),
            onDeleted: () => onChanged(filter.withoutMax()),
          ),
      ],
    );
  }
}
