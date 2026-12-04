// Eine Zeile in der Umsatzliste, immer aus Sicht EINES Kontos (+ Eingang, − Ausgang)
class BookingItem {
  final int id;
  final DateTime bookedAt;
  final String type;
  final String description;
  final int amountCents;
  final String counterpartyName;
  final String? category;

  const BookingItem({
    required this.id,
    required this.bookedAt,
    required this.type,
    required this.description,
    required this.amountCents,
    required this.counterpartyName,
    this.category,
  });

  factory BookingItem.fromJson(Map<String, dynamic> json) => BookingItem(
        id: json['id'] as int,
        bookedAt: DateTime.parse(json['bookedAt'] as String).toLocal(),
        type: json['type'] as String,
        description: json['description'] as String? ?? '',
        amountCents: json['amountCents'] as int,
        counterpartyName: json['counterpartyName'] as String? ?? '',
        category: json['category'] as String?,
      );
}

// Eine Seite der Umsatzliste
class BookingPage {
  final List<BookingItem> items;
  final bool hasMore;

  const BookingPage({required this.items, required this.hasMore});

  factory BookingPage.fromJson(Map<String, dynamic> json) => BookingPage(
        items: (json['items'] as List)
            .map((e) => BookingItem.fromJson(e as Map<String, dynamic>))
            .toList(),
        hasMore: json['hasMore'] as bool,
      );
}

// Buchung mit allen Zeilen (Detailansicht)
class BookingDetail {
  final int id;
  final DateTime bookedAt;
  final String type;
  final String description;
  final List<BookingLine> lines;

  const BookingDetail({
    required this.id,
    required this.bookedAt,
    required this.type,
    required this.description,
    required this.lines,
  });

  factory BookingDetail.fromJson(Map<String, dynamic> json) => BookingDetail(
        id: json['id'] as int,
        bookedAt: DateTime.parse(json['bookedAt'] as String).toLocal(),
        type: json['type'] as String,
        description: json['description'] as String? ?? '',
        lines: (json['lines'] as List)
            .map((e) => BookingLine.fromJson(e as Map<String, dynamic>))
            .toList(),
      );
}

class BookingLine {
  final String name;
  final String iban;
  final int amountCents;
  final String? category;
  final bool own;

  const BookingLine({
    required this.name,
    required this.iban,
    required this.amountCents,
    this.category,
    required this.own,
  });

  factory BookingLine.fromJson(Map<String, dynamic> json) => BookingLine(
        name: json['name'] as String,
        iban: json['iban'] as String? ?? '',
        amountCents: json['amountCents'] as int,
        category: json['category'] as String?,
        own: json['own'] as bool,
      );
}

// Antwort von /api/transfers/check
class Recipient {
  final String name;
  final String maskedIban;

  const Recipient({required this.name, required this.maskedIban});

  factory Recipient.fromJson(Map<String, dynamic> json) =>
      Recipient(name: json['name'] as String, maskedIban: json['maskedIban'] as String);
}
