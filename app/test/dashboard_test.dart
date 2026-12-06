import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/models/account.dart';
import 'package:girokonto_app/util/money.dart';

Account konto(int id, String type, int cents) =>
    Account(id: id, type: type, name: type, iban: 'DE00', balanceCents: cents);

void main() {
  test('totalCents: keine Konten = 0', () {
    expect(totalCents([]), 0);
  });

  test('totalCents: Kreditkonto ist schon negativ', () {
    final accounts = [konto(1, 'MAIN', 1000000), konto(2, 'SAVINGS', 50000), konto(3, 'LOAN', -200000)];
    expect(totalCents(accounts), 850000);
  });
}
