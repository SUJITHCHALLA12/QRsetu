import 'package:flutter_test/flutter_test.dart';

import 'package:qrsetu/main.dart';

void main() {
  testWidgets('QRsetu home shows the converter entry points',
      (WidgetTester tester) async {
    await tester.pumpWidget(const QRsetuApp());

    expect(find.text('QRsetu'), findsOneWidget);
    expect(find.text('Scan with camera'), findsOneWidget);
    expect(find.text('Pick from gallery'), findsOneWidget);
    expect(find.text('Paste payload'), findsOneWidget);
  });
}
