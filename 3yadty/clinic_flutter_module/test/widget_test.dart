import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:clinic_flutter_module/main.dart';

void main() {
  testWidgets('Analytics screen opens as the only initial route', (
    tester,
  ) async {
    await tester.pumpWidget(const ClinicFlutterApp());
    expect(find.text('التحليلات والتقارير'), findsOneWidget);
    expect(find.text('إجمالي المواعيد'), findsOneWidget);

    final navigator = tester.state<NavigatorState>(find.byType(Navigator));
    expect(navigator.canPop(), isFalse);
  });

  testWidgets('AI assistant screen opens with its summary and action card', (
    tester,
  ) async {
    await tester.pumpWidget(const ClinicFlutterApp());
    await tester.pumpAndSettle();

    final navigator = tester.state<NavigatorState>(find.byType(Navigator));
    navigator.pushNamed('/ai-assistant');
    await tester.pumpAndSettle();

    expect(navigator.canPop(), isTrue);
    expect(find.text('مساعد إدارة العيادة'), findsOneWidget);
    expect(find.text('ملخص أداء ديسمبر'), findsOneWidget);
    expect(find.text('تأكيد الإرسال'), findsOneWidget);
    expect(find.text('إلغاء'), findsOneWidget);
  });

  testWidgets('Patient AI assistant opens with patient-focused content', (
    tester,
  ) async {
    await tester.pumpWidget(const ClinicFlutterApp());
    await tester.pumpAndSettle();

    final navigator = tester.state<NavigatorState>(find.byType(Navigator));
    navigator.pushNamed('/patient-ai-assistant');
    await tester.pumpAndSettle();

    expect(find.text('مساعدك الذكي'), findsOneWidget);
    expect(find.text('مساعد خدمات المريض'), findsOneWidget);
    expect(find.text('إجراءات سريعة'), findsOneWidget);
    expect(find.text('البحث عن عيادة'), findsOneWidget);
  });
}
