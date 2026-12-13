import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/api_client.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';

http.Response _json(int status, Map<String, dynamic> body) =>
    http.Response.bytes(utf8.encode(jsonEncode(body)), status, headers: {'content-type': 'application/json'});

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  test('Fehler vom Server bekommt die Uhrzeit angehängt', () async {
    final time = DateTime(2026, 12, 11, 14, 32, 5);
    final api = ApiClient(client: MockClient((_) async => _json(400, {
          'timestamp': time.toUtc().toIso8601String(),
          'status': 400,
          'message': 'Nicht genug Guthaben',
        })));

    try {
      await api.forgotPassword('a@b.de');
      fail('ApiException erwartet');
    } on ApiException catch (e) {
      expect(e.time, time);
      expect(e.message, 'Nicht genug Guthaben (14:32:05)');
    }
  });

  test('ohne timestamp bleibt die Meldung wie sie ist', () async {
    final api = ApiClient(client: MockClient((_) async => _json(404, {'message': 'Nicht gefunden'})));
    expect(
      () => api.forgotPassword('a@b.de'),
      throwsA(isA<ApiException>().having((e) => e.message, 'message', 'Nicht gefunden')),
    );
  });
}
