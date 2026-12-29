// §4 Karte – GET /api/card (docs/api-karte-kategorien.md)
// Heißt PaymentCard, weil Flutter schon ein Widget "Card" hat.
class PaymentCard {
  final String maskedNumber;
  final String last4;
  final int expiryMonth;
  final int expiryYear;
  final String status; // ACTIVE oder LOCKED
  final int dailyLimitCents;
  final bool physicalOrdered;
  final DateTime? physicalOrderedAt;

  const PaymentCard({
    required this.maskedNumber,
    required this.last4,
    required this.expiryMonth,
    required this.expiryYear,
    required this.status,
    required this.dailyLimitCents,
    this.physicalOrdered = false,
    this.physicalOrderedAt,
  });

  bool get locked => status == 'LOCKED';

  // "12/30"
  String get expiry => '${expiryMonth.toString().padLeft(2, '0')}/${(expiryYear % 100).toString().padLeft(2, '0')}';

  factory PaymentCard.fromJson(Map<String, dynamic> json) => PaymentCard(
        maskedNumber: json['maskedNumber'] as String,
        last4: json['last4'] as String,
        expiryMonth: json['expiryMonth'] as int,
        expiryYear: json['expiryYear'] as int,
        status: json['status'] as String,
        dailyLimitCents: json['dailyLimitCents'] as int,
        physicalOrdered: json['physicalOrdered'] as bool? ?? false,
        physicalOrderedAt: json['physicalOrderedAt'] == null
            ? null
            : DateTime.parse(json['physicalOrderedAt'] as String).toLocal(),
      );
}
