import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../models/booking.dart';
import '../util/money.dart';

// Eine Buchung mit allen Zeilen (wer hat wie viel bekommen/gegeben)
class BookingDetailScreen extends StatelessWidget {
  final int bookingId;
  final ApiClient? api;

  const BookingDetailScreen({super.key, required this.bookingId, this.api});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Buchung')),
      body: FutureBuilder<BookingDetail>(
        future: (api ?? ApiClient()).booking(bookingId),
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snapshot.hasError) return Center(child: Text('${snapshot.error}'));
          final b = snapshot.data!;
          final d = b.bookedAt;
          final minute = d.minute.toString().padLeft(2, '0');
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              Text(b.description, style: Theme.of(context).textTheme.titleLarge),
              const SizedBox(height: 4),
              Text('${d.day}.${d.month}.${d.year} ${d.hour}:$minute · ${b.type}'),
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
