import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:girokonto_app/widgets/copy_button.dart';

void main() {
  testWidgets('Kopieren legt den Text in die Zwischenablage und zeigt "kopiert"', (tester) async {
    // die Zwischenablage gibt es im Test nicht, deshalb fangen wir den Aufruf ab
    String? copied;
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(SystemChannels.platform, (call) async {
      if (call.method == 'Clipboard.setData') {
        copied = (call.arguments as Map)['text'] as String;
      }
      return null;
    });
    addTearDown(() =>
        tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(SystemChannels.platform, null));

    await tester.pumpWidget(const MaterialApp(
      home: Scaffold(body: CopyButton(text: 'DE27990000001000000004', label: 'IBAN')),
    ));
    await tester.tap(find.byTooltip('IBAN kopieren'));
    await tester.pump();

    expect(copied, 'DE27990000001000000004');
    expect(find.text('IBAN kopiert'), findsOneWidget);
  });
}
