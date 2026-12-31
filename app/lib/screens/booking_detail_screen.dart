import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/booking.dart';
import '../util/money.dart';
import '../util/save_file.dart';
import '../widgets/category_icon.dart';
import 'categories_screen.dart';

// Eine Buchung mit allen Zeilen (wer hat wie viel bekommen/gegeben)
// KA1a: Kategorie der eigenen Zeile ändern. Zurück gibt true, wenn sich etwas geändert hat.
class BookingDetailScreen extends StatefulWidget {
  final int bookingId;
  final ApiClient? api;
  final FileSaver saver; // Tests übergeben eine eigene Funktion

  const BookingDetailScreen({super.key, required this.bookingId, this.api, this.saver = saveFile});

  @override
  State<BookingDetailScreen> createState() => _BookingDetailScreenState();
}

class _BookingDetailScreenState extends State<BookingDetailScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  late Future<BookingDetail> _booking = _api.booking(widget.bookingId);
  bool _changed = false;

  // §2 PDF-Beleg laden und speichern/teilen (AB1a)
  Future<void> _receipt() async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      final bytes = await _api.receiptPdf(widget.bookingId);
      await widget.saver(bytes, 'Beleg-${widget.bookingId}.pdf', 'application/pdf');
    } on ApiException catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  // §3.1 Kategorie ändern (KA1a): auswählen oder neu anlegen → PUT → neu laden
  Future<void> _changeCategory(String? current) async {
    final s = S.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final picked = await pickCategory(context, _api, current);
    if (picked == null || picked == current || !mounted) return;
    try {
      await _api.setBookingCategory(widget.bookingId, picked);
      if (!mounted) return;
      setState(() {
        _changed = true;
        _booking = _api.booking(widget.bookingId);
      });
      messenger.showSnackBar(SnackBar(content: Text(s.categoryChanged)));
    } on ApiException catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return PopScope<bool>(
      canPop: false,
      onPopInvokedWithResult: (didPop, result) {
        if (!didPop) Navigator.of(context).pop(_changed);
      },
      child: Scaffold(
        appBar: AppBar(
          title: const Text('Buchung'),
          actions: [
            IconButton(
              key: const Key('receipt'),
              tooltip: s.receiptPdf,
              icon: const Icon(Icons.picture_as_pdf),
              onPressed: _receipt,
            ),
          ],
        ),
        body: FutureBuilder<BookingDetail>(
          future: _booking,
          builder: (context, snapshot) {
            if (snapshot.connectionState != ConnectionState.done) {
              return const Center(child: CircularProgressIndicator());
            }
            if (snapshot.hasError) return Center(child: Text('${snapshot.error}'));
            final b = snapshot.data!;
            // Kategorie gehört zur Zeile des eigenen Kontos (nur die darf man ändern)
            final own = b.lines.where((l) => l.own).toList();
            return ListView(
              padding: const EdgeInsets.all(16),
              children: [
                Text(b.description, style: Theme.of(context).textTheme.titleLarge),
                const SizedBox(height: 4),
                Text('${formatDateTime(b.bookedAt)} · ${b.type}'),
                const SizedBox(height: 16),
                for (final line in b.lines)
                  Card(
                    child: ListTile(
                      leading: Icon(line.own ? Icons.account_balance_wallet : Icons.person),
                      title: Text(line.name),
                      subtitle: Text([
                        // fremde IBANs kommen schon maskiert ("DE89 **** 3000"), nur eigene formatieren
                        if (line.iban.isNotEmpty) line.own ? formatIban(line.iban) : line.iban,
                        ?line.category,
                      ].join(' · ')),
                      trailing: Text(formatCents(line.amountCents)),
                    ),
                  ),
                if (own.isNotEmpty) ...[
                  const SizedBox(height: 8),
                  Card(
                    child: ListTile(
                      key: const Key('changeCategory'),
                      leading: CategoryIcon(category: own.first.category),
                      title: Text(own.first.category ?? '–'),
                      subtitle: Text(s.category),
                      trailing: TextButton.icon(
                        onPressed: () => _changeCategory(own.first.category),
                        icon: const Icon(Icons.edit),
                        label: Text(s.changeCategory),
                      ),
                      onTap: () => _changeCategory(own.first.category),
                    ),
                  ),
                ],
              ],
            );
          },
        ),
      ),
    );
  }
}