import 'package:flutter_test/flutter_test.dart';

import 'package:qrsetu/main.dart';

void main() {
  testWidgets('QRSetu home shows the converter entry points',
      (WidgetTester tester) async {
    await tester.pumpWidget(const QRSetuApp());

    expect(find.text('QRSetu'), findsOneWidget);
    expect(find.text('Scan with camera'), findsOneWidget);
    expect(find.text('Pick from gallery'), findsOneWidget);
    expect(find.text('Paste payload'), findsOneWidget);
  });
}
