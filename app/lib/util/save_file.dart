import 'package:flutter/foundation.dart';
import 'package:share_plus/share_plus.dart';

// Datei speichern: Web → Download, Android/iOS → Teilen-Menü (dort "In Dateien sichern").
// Als Typ, damit Tests eine eigene Funktion übergeben können.
typedef FileSaver = Future<void> Function(Uint8List bytes, String fileName, String mimeType);

Future<void> saveFile(Uint8List bytes, String fileName, String mimeType) async {
  final file = XFile.fromData(bytes, mimeType: mimeType, name: fileName);
  if (kIsWeb) return file.saveTo(fileName);
  await SharePlus.instance.share(ShareParams(
    files: [file],
    fileNameOverrides: [fileName],
  ));
}
