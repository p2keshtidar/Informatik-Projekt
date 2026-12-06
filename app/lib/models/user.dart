class User {
  final int id;
  final String email;
  final String firstName;
  final String lastName;
  final String phone;
  final DateTime? birthDate;
  final String role;
  final int monthlySalaryCents;

  const User({
    required this.id,
    required this.email,
    required this.firstName,
    required this.lastName,
    this.phone = '',
    this.birthDate,
    this.role = 'USER',
    this.monthlySalaryCents = 0,
  });

  factory User.fromJson(Map<String, dynamic> json) => User(
        id: json['id'] as int,
        email: json['email'] as String,
        firstName: json['firstName'] as String,
        lastName: json['lastName'] as String,
        phone: json['phone'] as String? ?? '',
        birthDate: json['birthDate'] == null ? null : DateTime.parse(json['birthDate'] as String),
        role: json['role'] as String? ?? 'USER',
        monthlySalaryCents: json['monthlySalaryCents'] as int? ?? 0,
      );
}
