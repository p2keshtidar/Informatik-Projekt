// §3.3 Gemeinschaftskonto – siehe docs/api-gemeinschaftskonten.md
class SharedMember {
  final int userId;
  final String name;
  final String role; // CO_OWNER, ADMIN, RESTRICTED
  final String status; // INVITED, ACTIVE
  final int? dailyLimitCents;

  const SharedMember({
    required this.userId,
    required this.name,
    required this.role,
    required this.status,
    this.dailyLimitCents,
  });

  factory SharedMember.fromJson(Map<String, dynamic> json) => SharedMember(
        userId: json['userId'] as int,
        name: json['name'] as String,
        role: json['role'] as String,
        status: json['status'] as String,
        dailyLimitCents: json['dailyLimitCents'] as int?,
      );
}

class SharedAccount {
  final int id;
  final String name;
  final String iban;
  final String model; // A oder B
  final int? balanceCents; // null, solange man nur eingeladen ist
  final String? myRole;
  final String? myStatus;
  final List<SharedMember> members;

  const SharedAccount({
    required this.id,
    required this.name,
    required this.iban,
    required this.model,
    this.balanceCents,
    this.myRole,
    this.myStatus,
    this.members = const [],
  });

  bool get invited => myStatus == 'INVITED';
  bool get isAdmin => myRole == 'ADMIN';
  bool get isRestricted => myRole == 'RESTRICTED';

  factory SharedAccount.fromJson(Map<String, dynamic> json) => SharedAccount(
        id: json['id'] as int,
        name: json['name'] as String,
        iban: json['iban'] as String,
        model: json['model'] as String,
        balanceCents: json['balanceCents'] as int?,
        myRole: json['myRole'] as String?,
        myStatus: json['myStatus'] as String?,
        members: ((json['members'] as List?) ?? [])
            .map((e) => SharedMember.fromJson(e as Map<String, dynamic>))
            .toList(),
      );
}
