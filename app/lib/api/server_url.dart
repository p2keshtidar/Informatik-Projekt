import 'package:flutter/foundation.dart';

// Adresse des Backends.
//   1. --dart-define=API_URL=http://192.168.178.23:8080  (echtes Handy im WLAN) → genau diese
//   2. Android-Emulator → http://10.0.2.2:8080 (so heißt der PC aus Sicht des Emulators)
//   3. sonst (Web, iOS-Simulator, Desktop) → http://localhost:8080
const _apiUrl = String.fromEnvironment('API_URL');

String serverUrl() => serverUrlFor(defaultTargetPlatform, isWeb: kIsWeb, apiUrl: _apiUrl);

// getrennt, damit der Test jede Plattform durchspielen kann
String serverUrlFor(TargetPlatform platform, {required bool isWeb, String apiUrl = ''}) {
  if (apiUrl.isNotEmpty) return apiUrl;
  if (!isWeb && platform == TargetPlatform.android) return 'http://10.0.2.2:8080';
  return 'http://localhost:8080';
}
