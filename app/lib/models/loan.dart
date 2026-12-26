// §3.4 Kreditkonto – Antworten von /api/loans (docs/api-kredit.md)

// Rechnung: Einnahmen − Ausgaben = frei verfügbar
class Affordability {
  final int incomeCents;
  final int fixedExpensesCents;
  final int savingsRatesCents;
  final int loanRatesCents;
  final int otherObligationsCents;
  final int freeCents;
  final int maxRateCents; // 50 % von frei verfügbar

  const Affordability({
    required this.incomeCents,
    required this.fixedExpensesCents,
    required this.savingsRatesCents,
    required this.loanRatesCents,
    required this.otherObligationsCents,
    required this.freeCents,
    required this.maxRateCents,
  });

  factory Affordability.fromJson(Map<String, dynamic> json) => Affordability(
        incomeCents: json['incomeCents'] as int,
        fixedExpensesCents: json['fixedExpensesCents'] as int,
        savingsRatesCents: json['savingsRatesCents'] as int,
        loanRatesCents: json['loanRatesCents'] as int,
        otherObligationsCents: json['otherObligationsCents'] as int,
        freeCents: json['freeCents'] as int,
        maxRateCents: json['maxRateCents'] as int,
      );
}

class LoanOffer {
  final String bankName;
  final double interestRate;
  final int monthlyRateCents;
  final int totalInterestCents;
  final Affordability affordability;
  final bool affordable;
  final String? reason;

  const LoanOffer({
    required this.bankName,
    required this.interestRate,
    required this.monthlyRateCents,
    required this.totalInterestCents,
    required this.affordability,
    required this.affordable,
    this.reason,
  });

  factory LoanOffer.fromJson(Map<String, dynamic> json) => LoanOffer(
        bankName: json['bankName'] as String,
        interestRate: (json['interestRate'] as num).toDouble(),
        monthlyRateCents: json['monthlyRateCents'] as int,
        totalInterestCents: json['totalInterestCents'] as int,
        affordability: Affordability.fromJson(json['affordability'] as Map<String, dynamic>),
        affordable: json['affordable'] as bool,
        reason: json['reason'] as String?,
      );
}

class Loan {
  final int id;
  final String bankName;
  final String purpose; // CAR, HOME, OTHER
  final int principalCents;
  final double interestRate;
  final int termMonths;
  final int monthlyRateCents;
  final int remainingCents;
  final int paidInstallments;
  final DateTime? nextDueDate;
  final String status; // ACTIVE, PAID_OFF
  final List<Installment> installments; // nur bei /api/loans/{id}

  const Loan({
    required this.id,
    required this.bankName,
    required this.purpose,
    required this.principalCents,
    required this.interestRate,
    required this.termMonths,
    required this.monthlyRateCents,
    required this.remainingCents,
    required this.paidInstallments,
    required this.nextDueDate,
    required this.status,
    required this.installments,
  });

  bool get paidOff => status == 'PAID_OFF';

  factory Loan.fromJson(Map<String, dynamic> json) => Loan(
        id: json['id'] as int,
        bankName: json['bankName'] as String,
        purpose: json['purpose'] as String,
        principalCents: json['principalCents'] as int,
        interestRate: (json['interestRate'] as num).toDouble(),
        termMonths: json['termMonths'] as int,
        monthlyRateCents: json['monthlyRateCents'] as int,
        remainingCents: json['remainingCents'] as int,
        paidInstallments: json['paidInstallments'] as int,
        nextDueDate: json['nextDueDate'] == null ? null : DateTime.parse(json['nextDueDate'] as String),
        status: json['status'] as String,
        installments: ((json['installments'] as List?) ?? [])
            .map((e) => Installment.fromJson(e as Map<String, dynamic>))
            .toList(),
      );
}

// eine Rate im Tilgungsplan
class Installment {
  final int number;
  final DateTime dueDate;
  final int principalCents;
  final int interestCents;
  final bool paid;

  const Installment({
    required this.number,
    required this.dueDate,
    required this.principalCents,
    required this.interestCents,
    required this.paid,
  });

  int get totalCents => principalCents + interestCents;

  factory Installment.fromJson(Map<String, dynamic> json) => Installment(
        number: json['number'] as int,
        dueDate: DateTime.parse(json['dueDate'] as String),
        principalCents: json['principalCents'] as int,
        interestCents: json['interestCents'] as int,
        paid: json['paid'] as bool,
      );
}
