// §2 Adressbuch – GET /api/contacts (docs/api-adressbuch-loeschen.md, Abschnitt 1)
class Contact {
  final int id;
  final String name;
  final String? nickname;
  final String iban; // zum Überweisen
  final String maskedIban; // zum Anzeigen

  const Contact({
    required this.id,
    required this.name,
    this.nickname,
    required this.iban,
    required this.maskedIban,
  });

  // Spitzname zuerst, wenn vorhanden
  String get title => nickname ?? name;

  factory Contact.fromJson(Map<String, dynamic> json) => Contact(
        id: json['id'] as int,
        name: json['name'] as String,
        nickname: json['nickname'] as String?,
        iban: json['iban'] as String,
        maskedIban: json['maskedIban'] as String,
      );
}
