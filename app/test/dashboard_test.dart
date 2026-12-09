import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/models/account.dart';
import 'package:girokonto_app/models/savings_plan.dart';
import 'package:girokonto_app/util/money.dart';

Account konto(int id, String type, int cents) =>
    Account(id: id, type: type, name: type, iban: 'DE00', balanceCents: cents);

SavingsPlan plan(int depotCents) => SavingsPlan(
      id: 1, name: 'Urlaub', targetCents: 100000, targetDate: DateTime(2027),
      monthlyRateCents: 10000, executionDay: 1, riskLevel: 'BOLD',
      savedCents: 0, depotValueCents: depotCents, totalCents: depotCents,
      progressPercent: 0, positions: const [],
    );

void main() {
  test('totalCents: keine Konten = 0', () {
    expect(totalCents([]), 0);
  });

  test('totalCents: Kreditkonto ist schon negativ', () {
    final accounts = [konto(1, 'MAIN', 1000000), konto(2, 'SAVINGS', 50000), konto(3, 'LOAN', -200000)];
    expect(totalCents(accounts), 850000);
  });

  test('totalWithDepot: Salden + Depotwert, Kredit bleibt negativ', () {
    final accounts = [konto(1, 'MAIN', 1000000), konto(2, 'SAVINGS', 4000), konto(3, 'LOAN', -200000)];
    // 10.000 + 40 - 2.000 + 60 + 15 = 8.115,00 €
    expect(totalWithDepot(accounts, [plan(6000), plan(1500)]), 811500);
  });

  test('totalWithDepot: ohne Sparpläne = totalCents', () {
    final accounts = [konto(1, 'MAIN', 1000000)];
    expect(totalWithDepot(accounts, []), totalCents(accounts));
  });
}
