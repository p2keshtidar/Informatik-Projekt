import 'package:flutter/foundation.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/api/server_url.dart';

// Android-Emulator erreicht den PC nur über 10.0.2.2 – Web und iOS-Simulator über localhost
void main() {
  test('Android-Emulator → 10.0.2.2', () {
    expect(serverUrlFor(TargetPlatform.android, isWeb: false), 'http://10.0.2.2:8080');
  });

  test('iOS-Simulator → localhost', () {
    expect(serverUrlFor(TargetPlatform.iOS, isWeb: false), 'http://localhost:8080');
  });

  test('Web (auch im Browser auf dem Handy) → localhost', () {
    expect(serverUrlFor(TargetPlatform.android, isWeb: true), 'http://localhost:8080');
  });

  test('API_URL gewinnt immer (echtes Handy im WLAN)', () {
    expect(serverUrlFor(TargetPlatform.android, isWeb: false, apiUrl: 'http://192.168.178.23:8080'),
        'http://192.168.178.23:8080');
  });
}
