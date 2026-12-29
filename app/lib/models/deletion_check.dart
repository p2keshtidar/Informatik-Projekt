// §1 Konto löschen – GET /api/users/me/deletion-check (docs/api-adressbuch-loeschen.md, Abschnitt 3)
class DeletionCheck {
  final bool possible;
  final List<String> reasons; // was noch fehlt, Texte kommen fertig vom Server

  const DeletionCheck({required this.possible, required this.reasons});

  factory DeletionCheck.fromJson(Map<String, dynamic> json) => DeletionCheck(
        possible: json['possible'] as bool,
        reasons: (json['reasons'] as List).cast<String>(),
      );
}
