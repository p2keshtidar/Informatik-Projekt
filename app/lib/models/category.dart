// §3.1 Kategorien – GET /api/categories (docs/api-karte-kategorien.md, Abschnitt 2)
class Category {
  final int id;
  final String name;
  final bool own; // false = Standardkategorie, true = selbst angelegt

  const Category({required this.id, required this.name, required this.own});

  factory Category.fromJson(Map<String, dynamic> json) => Category(
        id: json['id'] as int,
        name: json['name'] as String,
        own: json['own'] as bool,
      );
}