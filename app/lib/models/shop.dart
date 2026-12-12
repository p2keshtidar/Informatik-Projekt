// Online-Shop (Antworten von /api/shop)
class Merchant {
  final int id;
  final String name;
  final String category;

  const Merchant({required this.id, required this.name, required this.category});

  factory Merchant.fromJson(Map<String, dynamic> json) => Merchant(
        id: json['id'] as int,
        name: json['name'] as String,
        category: json['category'] as String,
      );
}

class Product {
  final int id;
  final String name;
  final int priceCents;
  final bool subscription;

  const Product({
    required this.id,
    required this.name,
    required this.priceCents,
    required this.subscription,
  });

  factory Product.fromJson(Map<String, dynamic> json) => Product(
        id: json['id'] as int,
        name: json['name'] as String,
        priceCents: json['priceCents'] as int,
        subscription: json['subscription'] as bool,
      );
}

class Subscription {
  final int id;
  final String merchant;
  final String product;
  final int monthlyCents;
  final String status;

  const Subscription({
    required this.id,
    required this.merchant,
    required this.product,
    required this.monthlyCents,
    required this.status,
  });

  bool get active => status == 'ACTIVE';

  factory Subscription.fromJson(Map<String, dynamic> json) => Subscription(
        id: json['id'] as int,
        merchant: json['merchant'] as String,
        product: json['product'] as String,
        monthlyCents: json['monthlyCents'] as int,
        status: json['status'] as String,
      );
}