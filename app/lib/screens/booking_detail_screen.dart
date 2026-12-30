import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/booking.dart';
import '../util/money.dart';
import '../util/save_file.dart';

// Eine Buchung mit allen Zeilen (wer hat wie viel bekommen/gegeben)
class BookingDetailScreen extends StatelessWidget {
  final int bookingId;
  final ApiClient? api;
  final FileSaver saver; // Tests übergeben eine eigene Funktion

  const BookingDetailScreen({super.key, required this.bookingId, this.api, this.saver = saveFile});

  // §2 PDF-Beleg laden und speichern/teilen (AB1a)
  Future<void> _receipt(BuildContext context) async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      final bytes = await (api ?? ApiClient()).receiptPdf(bookingId);
      await saver(bytes, 'Beleg-$bookingId.pdf', 'application/pdf');
    } on ApiException catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Buchung'),
        actions: [
          Builder(
            builder: (context) => IconButton(
              key: const Key('receipt'),
              tooltip: S.of(context).receiptPdf,
              icon: const Icon(Icons.picture_as_pdf),
              onPressed: () => _receipt(context),
            ),
          ),
        ],
      ),
      body: FutureBuilder<BookingDetail>(
        future: (api ?? ApiClient()).booking(bookingId),
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snapshot.hasError) return Center(child: Text('${snapshot.error}'));
          final b = snapshot.data!;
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
            ],
          );
        },
      ),
    );
  }
}
