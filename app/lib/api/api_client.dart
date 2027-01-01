import 'dart:convert';
import 'dart:typed_data';

import 'package:http/http.dart' as http;

import '../models/account.dart';
import '../models/analysis.dart';
import '../models/app_notification.dart';
import '../models/savings_plan.dart';
import '../models/sim_state.dart';
import '../models/user.dart';
import '../models/booking.dart';
import '../models/card.dart';
import '../models/category.dart';
import '../models/contact.dart';
import '../models/deletion_check.dart';
import '../models/loan.dart';
import '../models/shared_account.dart';
import '../models/shop.dart';
import '../models/statement.dart';
import 'server_url.dart';
import 'token_store.dart';

class ApiException implements Exception {
  final int statusCode;
  final String message;
  // Zeitpunkt des Fehlers laut Server (Feld "timestamp"), damit man ihn im Server-Log wiederfindet
  final DateTime? time;
  const ApiException(this.statusCode, this.message, {this.time});

  // 428: Code per Mail nötig, 403: E-Mail noch nicht bestätigt
  bool get codeRequired => statusCode == 428;
  bool get emailNotVerified => statusCode == 403;

  @override
  String toString() => message;
}

class ApiClient {
  // Serveradresse je Plattform, siehe server_url.dart
  static String get baseUrl => serverUrl();

  // Wird aufgerufen, wenn die Anmeldung abgelaufen ist (auch der Refresh klappt nicht mehr).
  // main.dart setzt hier "zurück zum Login".
  static void Function()? onSessionExpired;

  // Läuft gerade ein Refresh, warten alle anderen Requests darauf. Der Server macht den
  // alten Refresh-Token beim Erneuern ungültig, zwei gleichzeitige Refreshs würden also scheitern.
  static Future<bool>? _refreshing;

  // Tokens liegen in token_store.dart, gemeinsam für alle Screens
  static Future<bool> isLoggedIn() async =>
      await TokenStore.instance.readAccessToken() != null;

  static Future<void> clearTokens() => TokenStore.instance.clear();

  final http.Client _http;
  final TokenStore _tokens = TokenStore.instance;

  ApiClient({http.Client? client}) : _http = client ?? http.Client();

  // Schritt 1: legt den Nutzer an, der Server schickt einen Code per Mail
  Future<void> register({
    required String email,
    required String password,
    required String firstName,
    required String lastName,
    required String phone,
    required DateTime birthDate,
  }) async {
    await _post('/api/auth/register', {
      'email': email,
      'password': password,
      'firstName': firstName,
      'lastName': lastName,
      'phone': phone,
      'birthDate': birthDate.toIso8601String().substring(0, 10),
    });
  }

  // Schritt 2: Code aus der Mail, danach gibt es das Girokonto und man ist direkt angemeldet
  Future<User> verifyEmail(String email, String code) async {
    final json = await _post('/api/auth/verify-email', {'email': email, 'code': code});
    return _loggedIn(json);
  }

  Future<void> resendCode(String email) => _post('/api/auth/resend-code', {'email': email});

  // ohne code: Server schickt Code und antwortet 428, mit code: angemeldet
  Future<User> login(String email, String password, {String? code}) async {
    final json = await _post('/api/auth/login', {
      'email': email,
      'password': password,
      'code': ?code,
    });
    return _loggedIn(json);
  }

  Future<void> forgotPassword(String email) => _post('/api/auth/password/forgot', {'email': email});

  Future<void> resetPassword(String email, String code, String newPassword) =>
      _post('/api/auth/password/reset', {'email': email, 'code': code, 'newPassword': newPassword});

  // ---------- Umsätze + Überweisung (DA1) ----------

  // Seite 0, 1, 2 ... mit optionaler Suche q
  // Filter (UM1, §2): from/to = Tage (einschließlich), minCents/maxCents = Betrag ohne Vorzeichen
  Future<BookingPage> bookings(int accountId,
      {String? q, int page = 0, DateTime? from, DateTime? to, int? minCents, int? maxCents}) async {
    String day(DateTime d) => d.toIso8601String().substring(0, 10);
    final query = Uri(queryParameters: {
      'page': '$page',
      if (q != null && q.isNotEmpty) 'q': q,
      if (from != null) 'from': day(from),
      if (to != null) 'to': day(to),
      if (minCents != null) 'minCents': '$minCents',
      if (maxCents != null) 'maxCents': '$maxCents',
    }).query;
    final json = await _get('/api/accounts/$accountId/bookings?$query');
    return BookingPage.fromJson(json as Map<String, dynamic>);
  }

  Future<BookingDetail> booking(int id) async =>
      BookingDetail.fromJson(await _get('/api/bookings/$id') as Map<String, dynamic>);

  // IBAN, E-Mail oder Telefon -> Name + maskierte IBAN (404: kein PHD-Kontor-Nutzer)
  Future<Recipient> checkRecipient(String recipient) async => Recipient.fromJson(
      await _post('/api/transfers/check', {'recipient': recipient}) as Map<String, dynamic>);

  // Gleicher idempotencyKey zweimal = nur eine Buchung. Antwort: neuer Kontostand
  // saveContact: true → Empfänger danach im Adressbuch (AB1a)
  Future<int> transfer({
    required String recipient,
    required int amountCents,
    required String purpose,
    required String idempotencyKey,
    bool saveContact = false,
  }) async {
    final json = await _post('/api/transfers', {
      'recipient': recipient,
      'amountCents': amountCents,
      'purpose': purpose,
      'idempotencyKey': idempotencyKey,
      if (saveContact) 'saveContact': true,
    }) as Map<String, dynamic>;
    return json['newBalanceCents'] as int;
  }
  
  // ---------- Adressbuch + Beleg (AB1a, docs/api-adressbuch-loeschen.md) ----------
  Future<List<Contact>> contacts() async =>
      ((await _get('/api/contacts')) as List).map((e) => Contact.fromJson(e as Map<String, dynamic>)).toList();

  // recipient = IBAN, E-Mail oder Telefon. Doppelt → 409, sich selbst → 400, unbekannt → 404
  Future<Contact> addContact(String recipient, {String? nickname}) async =>
      Contact.fromJson(await _post('/api/contacts', {
        'recipient': recipient,
        if (nickname != null && nickname.trim().isNotEmpty) 'nickname': nickname.trim(),
      }) as Map<String, dynamic>);

  Future<void> deleteContact(int id) => _delete('/api/contacts/$id');

  // PDF-Beleg einer Buchung als Bytes (403 fremde Buchung, 404 unbekannt)
  Future<Uint8List> receiptPdf(int bookingId) async {
    final path = '/api/bookings/$bookingId/receipt.pdf';
    Future<http.Response> load() async => _http.get(_uri(path), headers: await _headers());
    var res = await load();
    if (res.statusCode == 401 && await _refresh()) res = await load();
    if (res.statusCode >= 200 && res.statusCode < 300) return res.bodyBytes;
    return _decode(res) as Uint8List; // _decode wirft die ApiException mit dem Text vom Server
  }

  // ---------- Kontoauszüge + CSV (AU1a, docs/api-kontoauszug.md) ----------
  // Datei (PDF/CSV) als Bytes laden – wie receiptPdf, aber für jeden Pfad
  Future<Uint8List> _getBytes(String path) async {
    Future<http.Response> load() async => _http.get(_uri(path), headers: await _headers());
    var res = await load();
    if (res.statusCode == 401 && await _refresh()) res = await load();
    if (res.statusCode >= 200 && res.statusCode < 300) return res.bodyBytes;
    return _decode(res) as Uint8List; // _decode wirft die ApiException mit dem Text vom Server
  }

  // neueste zuerst, complete: false = laufender Monat
  Future<List<StatementMonth>> statements(int accountId) async =>
      ((await _get('/api/accounts/$accountId/statements')) as List)
          .map((e) => StatementMonth.fromJson(e as Map<String, dynamic>))
          .toList();

  // month = "2026-12" (400 Zukunft / falsches Format, 404 vor Kontoeröffnung)
  Future<Uint8List> statementPdf(int accountId, String month) =>
      _getBytes('/api/accounts/$accountId/statements/$month.pdf');

  // gleiche Filter wie bookings(), ohne Seiten, älteste zuerst
  Future<Uint8List> bookingsCsv(int accountId,
      {String? q, DateTime? from, DateTime? to, int? minCents, int? maxCents}) {
    String day(DateTime d) => d.toIso8601String().substring(0, 10);
    final query = Uri(queryParameters: {
      if (q != null && q.isNotEmpty) 'q': q,
      if (from != null) 'from': day(from),
      if (to != null) 'to': day(to),
      if (minCents != null) 'minCents': '$minCents',
      if (maxCents != null) 'maxCents': '$maxCents',
    }).query;
    return _getBytes('/api/accounts/$accountId/bookings.csv${query.isEmpty ? '' : '?$query'}');
  }

  // ---------- Kategorien (KA1a, docs/api-karte-kategorien.md) ----------
  
  Future<List<Category>> categories() async =>
      ((await _get('/api/categories')) as List).map((e) => Category.fromJson(e as Map<String, dynamic>)).toList();

  // 409 "Diese Kategorie gibt es schon", 400 bei mehr als 30 Zeichen
  Future<Category> addCategory(String name) async =>
      Category.fromJson(await _post('/api/categories', {'name': name}) as Map<String, dynamic>);

  // nur die Zeile des eigenen Kontos wird geändert (204, kein Body)
  Future<void> setBookingCategory(int bookingId, String category) =>
      _put('/api/bookings/$bookingId/category', {'category': category});

  // ---------- Online-Shop (DA3a) ----------

  Future<List<Merchant>> merchants() async {
    final body = await _get('/api/shop/merchants');
    return (body as List)
        .map((e) => Merchant.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<List<Product>> products(int merchantId) async {
    final body = await _get('/api/shop/merchants/$merchantId/products');
    return (body as List)
        .map((e) => Product.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  // Kaufen mit der Karte, Antwort: neuer Kontostand
  Future<int> purchase({required int productId, required String idempotencyKey}) async =>
      (await _post('/api/shop/purchases',
              {'productId': productId, 'idempotencyKey': idempotencyKey})
          as Map<String, dynamic>)['newBalanceCents'] as int;

  Future<List<Subscription>> subscriptions() async {
    final body = await _get('/api/shop/subscriptions');
    return (body as List)
        .map((e) => Subscription.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<void> cancelSubscription(int id) => _delete('/api/shop/subscriptions/$id');

  // Konten des angemeldeten Nutzers (der Server erkennt ihn am Token)
  Future<List<Account>> accounts() async {
    final body = await _get('/api/accounts');
    return (body as List)
        .map((e) => Account.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  // ---------- Profil + Benachrichtigungen (H3) ----------

  Future<User> me() async => User.fromJson(await _get('/api/users/me') as Map<String, dynamic>);

  Future<User> updateProfile({
    required String firstName,
    required String lastName,
    required String phone,
    required DateTime birthDate,
  }) async {
    final json = await _put('/api/users/me', {
      'firstName': firstName,
      'lastName': lastName,
      'phone': phone,
      'birthDate': birthDate.toIso8601String().substring(0, 10),
    });
    return User.fromJson(json as Map<String, dynamic>);
  }

  Future<User> changePassword(String currentPassword, String newPassword) async =>
      _loggedIn(await _put('/api/users/me/password', {
        'currentPassword': currentPassword,
        'newPassword': newPassword,
      }));

  Future<void> requestEmailChange(String newEmail) =>
      _put('/api/users/me/email', {'email': newEmail});

  Future<User> confirmEmailChange(String code) async => User.fromJson(
      await _post('/api/users/me/email/confirm', {'code': code}) as Map<String, dynamic>);

  Future<User> changeSalary(int cents) async => User.fromJson(
      await _put('/api/users/me/salary', {'monthlySalaryCents': cents}) as Map<String, dynamic>);

  Future<void> logout() async {
    final token = await _tokens.readRefreshToken();
    try {
      if (token != null) await _post('/api/auth/logout', {'refreshToken': token});
    } catch (_) {
      // offline: lokal trotzdem abmelden
    }
    await _tokens.clear();
  }

  Future<List<AppNotification>> notifications() async {
    final body = await _get('/api/notifications');
    return (body as List)
        .map((e) => AppNotification.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<int> unreadCount() async =>
      (await _get('/api/notifications/unread-count') as Map<String, dynamic>)['count'] as int;

  Future<void> markRead(int id) => _post('/api/notifications/$id/read', {});

  // ---------- Konto löschen (LO2, docs/api-adressbuch-loeschen.md) ----------
  Future<DeletionCheck> deletionCheck() async =>
      DeletionCheck.fromJson(await _get('/api/users/me/deletion-check') as Map<String, dynamic>);

  // DELETE mit Body (Passwort). Falsches Passwort / Voraussetzung fehlt → 400, kein 401.
  // Danach gelten keine Tokens mehr → lokal löschen.
  Future<void> deleteAccount(String password) async {
    await _send('/api/users/me', () async {
      final req = http.Request('DELETE', _uri('/api/users/me'))
        ..headers.addAll(await _headers())
        ..body = jsonEncode({'password': password});
      return http.Response.fromStream(await _http.send(req));
    });
    await _tokens.clear();
  }

  // ---------- Karte (KC1a, docs/api-karte-kategorien.md) ----------
  PaymentCard _card(dynamic json) => PaymentCard.fromJson(json as Map<String, dynamic>);

  Future<PaymentCard> card() async => _card(await _get('/api/card'));
  Future<PaymentCard> lockCard() async => _card(await _put('/api/card/lock', {}));
  Future<PaymentCard> unlockCard() async => _card(await _put('/api/card/unlock', {}));
  Future<PaymentCard> setCardLimit(int dailyLimitCents) async =>
      _card(await _put('/api/card/limit', {'dailyLimitCents': dailyLimitCents}));
  // 10 € Gebühr, nur einmal (sonst 409 "Die physische Karte ist schon bestellt")
  Future<PaymentCard> orderPhysicalCard() async => _card(await _post('/api/card/physical', {}));

  // ---------- Admin: Simulationszeit (AD1, §8) ----------
  // nur für die Rolle ADMIN, sonst 403 "Nur für Administratoren"
  SimState _sim(dynamic json) => SimState.fromJson(json as Map<String, dynamic>);

  Future<SimState> simState() async => _sim(await _get('/api/admin/sim'));
  // Uhr +1 Monat, danach Gehalt, Sparraten, Kreditraten, Abos, Kurse, Kontoauszüge
  Future<SimState> advanceMonth() async => _sim(await _post('/api/admin/sim/advance-month', {}));
  // falls ein Lauf abgebrochen ist: fehlende Jobs für heute nachholen
  Future<SimState> runJobs() async => _sim(await _post('/api/admin/sim/run-jobs', {}));

  // ---------- Kredit (KR2) ----------
  Future<List<Loan>> loans() async {
    final body = await _get('/api/loans');
    return (body as List).map((e) => Loan.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<Loan> loan(int id) async => Loan.fromJson(await _get('/api/loans/$id') as Map<String, dynamic>);

  // nur rechnen, bucht nichts
  Future<LoanOffer> loanOffer(Map<String, dynamic> input) async =>
      LoanOffer.fromJson(await _post('/api/loans/offer', input) as Map<String, dynamic>);

  // abschließen: Geld kommt sofort aufs Girokonto
  Future<Loan> createLoan(Map<String, dynamic> input) async =>
      Loan.fromJson(await _post('/api/loans', input) as Map<String, dynamic>);

  // ---------- Finanzanalyse + Fixkosten (FA1a, docs/api-finanzanalyse.md) ----------
  // month = "2026-12", null = laufender Simulationsmonat
  Future<Analysis> analysis({String? month}) async => Analysis.fromJson(
      await _get('/api/analysis${month == null ? '' : '?month=$month'}') as Map<String, dynamic>);

  Future<FixedCostList> fixedCosts() async =>
      FixedCostList.fromJson(await _get('/api/fixed-costs') as Map<String, dynamic>);

  Future<FixedCost> addFixedCost(String name, int amountCents, String category) async => FixedCost.fromJson(
      await _post('/api/fixed-costs', {'name': name, 'amountCents': amountCents, 'category': category})
          as Map<String, dynamic>);

  Future<FixedCost> updateFixedCost(int id, String name, int amountCents, String category) async =>
      FixedCost.fromJson(await _put('/api/fixed-costs/$id', {'name': name, 'amountCents': amountCents, 'category': category})
          as Map<String, dynamic>);

  Future<void> deleteFixedCost(int id) => _delete('/api/fixed-costs/$id');

  // ---------- Sparpläne (H4a) ----------
  Future<List<SavingsPlan>> savings() async {
    final body = await _get('/api/savings');
    return (body as List).map((e) => SavingsPlan.fromJson(e as Map<String, dynamic>)).toList();
  }

  // nur rechnen, nichts anlegen
  Future<SavingsForecast> forecast(
          {required int targetCents,
          required int rateCents,
          required String risk,
          required int day}) async =>
      SavingsForecast.fromJson(await _post('/api/savings/forecast', {
        'targetCents': targetCents,
        'monthlyRateCents': rateCents,
        'riskLevel': risk,
        'executionDay': day,
      }) as Map<String, dynamic>);

  Future<SavingsPlan> createSavings(
          {required String name,
          required int targetCents,
          required int rateCents,
          required String risk,
          required int day}) async =>
      SavingsPlan.fromJson(await _post('/api/savings', {
        'name': name,
        'targetCents': targetCents,
        'monthlyRateCents': rateCents,
        'riskLevel': risk,
        'executionDay': day,
      }) as Map<String, dynamic>);

  // Auflösen: alles zurück aufs Girokonto, Antwort = ausgezahlter Betrag
  Future<int> closeSavings(int id) async =>
      (await _delete('/api/savings/$id') as Map<String, dynamic>)['paidOutCents'] as int;

  // ---------- Gemeinschaftskonten (GK3, docs/api-gemeinschaftskonten.md) ----------

  SharedAccount _shared(dynamic json) => SharedAccount.fromJson(json as Map<String, dynamic>);

  Future<List<SharedAccount>> sharedAccounts() async =>
      ((await _get('/api/shared-accounts')) as List).map(_shared).toList();

  Future<SharedAccount> sharedAccount(int id) async =>
      _shared(await _get('/api/shared-accounts/$id'));

  Future<SharedAccount> createSharedAccount(String name, String model) async =>
      _shared(await _post('/api/shared-accounts', {'name': name, 'model': model}));

  // role + dailyLimitCents nur bei Modell B
  Future<SharedAccount> inviteMember(int id, String recipient,
          {String? role, int? dailyLimitCents}) async =>
      _shared(await _post('/api/shared-accounts/$id/members', {
        'recipient': recipient,
        'role': ?role,
        'dailyLimitCents': ?dailyLimitCents,
      }));

  Future<void> answerInvitation(int id, bool accept) =>
      _post('/api/shared-accounts/$id/invitation', {'accept': accept});

  // vom eigenen Girokonto aufs Gemeinschaftskonto, Antwort = neuer Saldo
  Future<int> depositShared(int id, int amountCents, String idempotencyKey) async =>
      (await _post('/api/shared-accounts/$id/deposit',
              {'amountCents': amountCents, 'idempotencyKey': idempotencyKey})
          as Map<String, dynamic>)['balanceCents'] as int;

  // wie transfer(), aber vom Gemeinschaftskonto. Antwort: neuer Saldo des Gemeinschaftskontos
  Future<int> transferShared(
    int id, {
    required String recipient,
    required int amountCents,
    required String purpose,
    required String idempotencyKey,
  }) async {
    final json = await _post('/api/shared-accounts/$id/transfers', {
      'recipient': recipient,
      'amountCents': amountCents,
      'purpose': purpose,
      'idempotencyKey': idempotencyKey,
    }) as Map<String, dynamic>;
    return json['newBalanceCents'] as int;
  }

  Future<SharedAccount> setMemberLimit(int id, int userId, int dailyLimitCents) async =>
      _shared(await _put('/api/shared-accounts/$id/members/$userId/limit',
          {'dailyLimitCents': dailyLimitCents}));

  Future<void> closeSharedAccount(int id) => _delete('/api/shared-accounts/$id');

  // Antwort von Login, Bestätigung und Refresh: { accessToken, refreshToken, user }
  Future<User> _loggedIn(dynamic json) async {
    final map = json as Map<String, dynamic>;
    await _tokens.save(map['accessToken'] as String, map['refreshToken'] as String);
    return User.fromJson(map['user'] as Map<String, dynamic>);
  }

  Future<dynamic> _get(String path) =>
      _send(path, () async => _http.get(_uri(path), headers: await _headers()));

  Future<dynamic> _post(String path, Map<String, dynamic> data) => _send(
      path,
      () async => _http.post(_uri(path), headers: await _headers(), body: jsonEncode(data)));

  Future<dynamic> _put(String path, Map<String, dynamic> data) => _send(
      path,
      () async => _http.put(_uri(path), headers: await _headers(), body: jsonEncode(data)));

  Future<dynamic> _delete(String path) =>
      _send(path, () async => _http.delete(_uri(path), headers: await _headers()));

  // Jeder Request schickt den Token mit. Bei 401 einmal /api/auth/refresh und den Request
  // wiederholen, klappt das nicht: Tokens löschen und zurück zum Login.
  // Für /api/auth/... (Login, Refresh selbst) nicht, dort heißt 401 etwas anderes.
  Future<dynamic> _send(String path, Future<http.Response> Function() request) async {
    var res = await request();
    if (res.statusCode == 401 && !path.startsWith('/api/auth/')) {
      if (await _refresh()) res = await request();
      if (res.statusCode == 401) {
        await _tokens.clear();
        onSessionExpired?.call();
      }
    }
    return _decode(res);
  }

  Future<bool> _refresh() {
    return _refreshing ??= _doRefresh().whenComplete(() => _refreshing = null);
  }

  Future<bool> _doRefresh() async {
    final token = await _tokens.readRefreshToken();
    if (token == null) return false;
    try {
      await _loggedIn(await _post('/api/auth/refresh', {'refreshToken': token}));
      return true;
    } on ApiException {
      return false;
    }
  }

  Uri _uri(String path) => Uri.parse('$baseUrl$path');

  Future<Map<String, String>> _headers() async {
    final token = await _tokens.readAccessToken();
    return {
      'Content-Type': 'application/json',
      if (token != null) 'Authorization': 'Bearer $token',
    };
  }

  // Fehler kommen vom Server immer im gleichen Format (ApiError)
  dynamic _decode(http.Response res) {
    final body = res.body.isEmpty ? null : jsonDecode(utf8.decode(res.bodyBytes));
    if (res.statusCode >= 200 && res.statusCode < 300) return body;

    var message = 'Fehler ${res.statusCode}';
    DateTime? time;
    if (body is Map<String, dynamic>) {
      message = body['message'] as String? ?? message;
      final fields = body['fields'];
      if (fields is Map && fields.isNotEmpty) {
        message += ': ${fields.entries.map((e) => '${e.key} ${e.value}').join(', ')}';
      }
      time = DateTime.tryParse(body['timestamp'] as String? ?? '')?.toLocal();
    }
    // Uhrzeit hinten anhängen: "Nicht genug Guthaben (14:32:05)". 428 ist kein Fehler, nur "Code nötig".
    if (time != null && res.statusCode != 428) {
      message += ' (${_hms(time)})';
    }
    throw ApiException(res.statusCode, message, time: time);
  }

  static String _hms(DateTime t) =>
      [t.hour, t.minute, t.second].map((v) => v.toString().padLeft(2, '0')).join(':');
}
