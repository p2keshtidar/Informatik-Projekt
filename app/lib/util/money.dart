import '../models/account.dart';
import '../models/savings_plan.dart';

// Beträge kommen als Cent (int) vom Server: 123456 -> "1.234,56 €"
String formatCents(int cents) {
  final negative = cents < 0;
  final abs = cents.abs();
  final euros = (abs ~/ 100).toString();
  final rest = (abs % 100).toString().padLeft(2, '0');

  final buffer = StringBuffer();
  for (var i = 0; i < euros.length; i++) {
    if (i > 0 && (euros.length - i) % 3 == 0) buffer.write('.');
    buffer.write(euros[i]);
  }
  return '${negative ? '-' : ''}$buffer,$rest €';
}

// Zeitpunkt einer Buchung/Benachrichtigung: 2026-12-14 09:05 -> "14.12.2026, 09:05"
String formatDateTime(DateTime d) {
  String two(int v) => v.toString().padLeft(2, '0');
  return '${two(d.day)}.${two(d.month)}.${d.year}, ${two(d.hour)}:${two(d.minute)}';
}

// DE89370400440532013000 -> DE89 3704 0044 0532 0130 00
String formatIban(String iban) {
  final parts = <String>[];
  for (var i = 0; i < iban.length; i += 4) {
    parts.add(iban.substring(i, i + 4 > iban.length ? iban.length : i + 4));
  }
  return parts.join(' ');
}

// Cent -> Text für ein Eingabefeld: 65000 -> "650,00" (FA1a: Felder vorausfüllen)
String centsToInput(int cents) => '${cents ~/ 100},${(cents % 100).toString().padLeft(2, '0')}';

// Eingabe in Euro -> Cent: "12" -> 1200, "12,5" -> 1250, "1.234,56" -> 123456, "12.50" -> 1250.
// Ungültig (Buchstaben, mehr als 2 Nachkommastellen, leer) -> null
int? parseEuro(String input) {
  var s = input.replaceAll('€', '').replaceAll(' ', '').trim();
  if (s.contains(',')) {
    s = s.replaceAll('.', '');
  } else if (RegExp(r'^\d+\.\d{1,2}$').hasMatch(s)) {
    s = s.replaceAll('.', ',');
  } else {
    s = s.replaceAll('.', '');
  }
  final m = RegExp(r'^(\d+)(?:,(\d{1,2}))?$').firstMatch(s);
  if (m == null) return null;
  final cents = (m.group(2) ?? '').padRight(2, '0');
  return int.parse(m.group(1)!) * 100 + int.parse(cents);
}

// Gesamtvermögen = Summe aller Salden (Kreditkonto ist schon negativ)
int totalCents(List<Account> accounts) =>
    accounts.fold(0, (sum, a) => sum + a.balanceCents);

// Gesamtvermögen inkl. Musterdepot (§2): Salden aller Konten + Depotwert aller Sparpläne.
// Das Sparguthaben steckt schon im Saldo des Sparkontos, deshalb kommt nur der Depotwert dazu.
int totalWithDepot(List<Account> accounts, List<SavingsPlan> plans) =>
    totalCents(accounts) + plans.fold(0, (sum, p) => sum + p.depotValueCents);
