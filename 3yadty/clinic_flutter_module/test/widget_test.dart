import 'dart:async';

import 'package:clinic_flutter_module/main.dart';
import 'package:clinic_flutter_module/screens/agent_conversation_screen.dart';
import 'package:clinic_flutter_module/screens/clinic_ai_assistant_screen.dart';
import 'package:clinic_flutter_module/screens/patient_ai_assistant_screen.dart';
import 'package:clinic_flutter_module/services/agent_chat_service.dart';
import 'package:clinic_flutter_module/services/agent_config.dart';
import 'package:clinic_flutter_module/widgets/markdown_message_text.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

class _FakeStreamingAgentClient implements AgentChatClient {
  _FakeStreamingAgentClient(
    this.eventsFactory, {
    List<SavedConversation>? initialSessions,
    Map<String, List<SavedMessage>>? initialMessages,
    Map<String, dynamic>? financialSummary,
  })  : sessions = List<SavedConversation>.from(initialSessions ?? const []),
        messagesBySession = Map<String, List<SavedMessage>>.from(
          initialMessages ?? const {},
        ),
        _financialSummary = financialSummary ??
            const {
              'total_income': 12000,
              'total_expense': 3000,
              'net_balance': 9000,
              'revenue_growth_percent': 15.0,
            };

  final Stream<AgentStreamEvent> Function({
    required String message,
    String? sessionId,
    required AgentConfig config,
  }) eventsFactory;

  final List<SavedConversation> sessions;
  final Map<String, List<SavedMessage>> messagesBySession;
  final Map<String, dynamic> _financialSummary;
  final List<String> resetSessions = [];
  int financialSummaryCalls = 0;

  @override
  Stream<AgentStreamEvent> streamChat({
    required String message,
    String? sessionId,
    required AgentConfig config,
  }) {
    return eventsFactory(
      message: message,
      sessionId: sessionId,
      config: config,
    );
  }

  @override
  Future<List<SavedConversation>> listSessions({
    required AgentConfig config,
    int limit = 20,
  }) async {
    return sessions
        .where((s) => s.role.isEmpty || s.role == config.role.apiValue)
        .take(limit)
        .toList();
  }

  @override
  Future<List<SavedMessage>> getSessionMessages({
    required String sessionId,
    required AgentConfig config,
  }) async {
    return messagesBySession[sessionId] ?? const [];
  }

  @override
  Future<void> resetSession({
    required String sessionId,
    required AgentConfig config,
  }) async {
    resetSessions.add(sessionId);
    sessions.removeWhere((s) => s.sessionId == sessionId);
    messagesBySession.remove(sessionId);
  }

  @override
  Future<Map<String, dynamic>> fetchFinancialSummary({
    required AgentConfig config,
    required String dateFrom,
    required String dateTo,
  }) async {
    financialSummaryCalls++;
    return _financialSummary;
  }
}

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

  testWidgets('AI assistant screen opens with its summary and suggestions', (
    tester,
  ) async {
    await tester.pumpWidget(const ClinicFlutterApp());
    await tester.pumpAndSettle();

    final navigator = tester.state<NavigatorState>(find.byType(Navigator));
    navigator.pushNamed('/ai-assistant');
    await tester.pumpAndSettle();

    expect(navigator.canPop(), isTrue);
    expect(find.text('مساعد إدارة العيادة'), findsOneWidget);
    expect(find.textContaining('ملخص الأداء المالي'), findsOneWidget);
    expect(find.text('مقترحات يمكنك سؤالها'), findsOneWidget);
    expect(find.text('تأكيد الإرسال'), findsNothing);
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

  test('AgentConfig parses route query parameters and integer clinicId', () {
    final uri = Uri.parse(
      '/ai-assistant?role=doctor&userId=doc-uuid&clinicId=3&token=jwt-123&baseUrl=http://192.168.1.5:8000',
    );
    final cfg = AgentConfig.fromRouteUri(uri, defaultRole: AgentRole.clinic);
    expect(cfg.role, AgentRole.doctor);
    expect(cfg.userId, 'doc-uuid');
    expect(cfg.clinicId, 3);
    expect(cfg.baseUrl, 'http://192.168.1.5:8000');
    expect(cfg.buildHeaders()['Authorization'], 'Bearer jwt-123');
    expect(cfg.buildHeaders()['X-Agent-Role'], 'doctor');

    final patientJwtCfg = AgentConfig.forRole(
      AgentRole.patient,
      bearerToken: 'jwt-pat',
    );
    expect(patientJwtCfg.buildHeaders()['Authorization'], 'Bearer jwt-pat');
    expect(patientJwtCfg.buildHeaders().containsKey('X-Agent-Role'), isFalse);

    final devCfg = AgentConfig.forRole(AgentRole.doctor, clinicId: 1);
    final devHeaders = devCfg.buildHeaders(accept: 'application/json');
    expect(devHeaders['X-Dev-Role'], 'doctor');
    expect(devHeaders['X-Dev-Clinic-Id'], '1');
    expect(devHeaders['Accept'], 'application/json');
  });

  test('parseSseLines parses session, tool_call, delta, and done events', () async {
    final rawLines = Stream<String>.fromIterable([
      'event: session',
      'data: {"session_id":"sess-42","role":"patient"}',
      '',
      'event: tool_call',
      'data: {"name":"list_clinics","args":{"specialty":"أمراض القلب"}}',
      '',
      'event: delta',
      'data: {"text":"توجد عيادتان "}',
      '',
      'event: delta',
      'data: {"text":"متاحتان الآن."}',
      '',
      'event: done',
      'data: {"session_id":"sess-42","reply":"توجد عيادتان متاحتان الآن.","tool_calls":[{"name":"list_clinics"}]}',
      '',
    ]);

    final events = await parseSseLines(rawLines).toList();
    expect(events.length, 5);
    expect(events[0], isA<AgentSessionEvent>());
    expect((events[0] as AgentSessionEvent).sessionId, 'sess-42');
    expect((events[1] as AgentToolCallEvent).name, 'list_clinics');
    expect((events[2] as AgentDeltaEvent).text, 'توجد عيادتان ');
    expect((events[3] as AgentDeltaEvent).text, 'متاحتان الآن.');
    expect((events[4] as AgentDoneEvent).reply, 'توجد عيادتان متاحتان الآن.');
    expect(toolLabelAr('list_clinics'), 'البحث في العيادات والأطباء');
    expect(toolLabelAr('get_clinic_analytics'), 'تحليل إحصائيات وأداء العيادة');
  });

  testWidgets('AgentConversationScreen streams deltas and tool call pills live', (
    tester,
  ) async {
    final controller = StreamController<AgentStreamEvent>();
    final fakeClient = _FakeStreamingAgentClient(
      ({required message, sessionId, required config}) => controller.stream,
    );

    await tester.pumpWidget(
      MaterialApp(
        home: Directionality(
          textDirection: TextDirection.rtl,
          child: AgentConversationScreen(
            initialConfig: const AgentConfig(role: AgentRole.patient),
            client: fakeClient,
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.enterText(find.byType(TextField), 'اعرض العيادات');
    await tester.tap(find.byIcon(Icons.send));
    await tester.pump();

    expect(find.text('جاري الكتابة...'), findsOneWidget);

    controller.add(const AgentSessionEvent(sessionId: 's-1', role: 'patient'));
    controller.add(
      const AgentToolCallEvent(name: 'list_clinics', args: {'open_only': true}),
    );
    await tester.pump();
    expect(find.text('البحث في العيادات والأطباء'), findsOneWidget);

    controller.add(const AgentDeltaEvent('عيادة الاخلاص '));
    await tester.pump();
    expect(find.text('عيادة الاخلاص '), findsOneWidget);

    controller.add(const AgentDeltaEvent('متاحة اليوم.'));
    controller.add(
      const AgentDoneEvent(
        sessionId: 's-1',
        reply: 'عيادة الاخلاص متاحة اليوم.',
        toolNames: ['list_clinics'],
      ),
    );
    await controller.close();
    await tester.pumpAndSettle();

    expect(find.text('عيادة الاخلاص متاحة اليوم.'), findsOneWidget);
    expect(find.text('جاري الكتابة...'), findsNothing);
  });

  testWidgets(
    'PatientAiAssistantScreen restores saved DB conversation and streams new reply',
    (tester) async {
      final fakeClient = _FakeStreamingAgentClient(
        ({required message, sessionId, required config}) =>
            Stream<AgentStreamEvent>.fromIterable([
              AgentSessionEvent(
                sessionId: sessionId ?? 'ps-1',
                role: 'patient',
              ),
              const AgentDeltaEvent('رد مباشر من المساعد'),
              AgentDoneEvent(
                sessionId: sessionId ?? 'ps-1',
                reply: 'رد مباشر من المساعد',
              ),
            ]),
        initialSessions: const [
          SavedConversation(
            sessionId: 'saved-p-1',
            role: 'patient',
            title: 'اعرض مواعيدي',
            messageCount: 2,
            updatedAt: '2026-12-20T19:30:00+00:00',
          ),
        ],
        initialMessages: const {
          'saved-p-1': [
            SavedMessage(
              id: 'm1',
              sender: 'user',
              content: 'اعرض مواعيدي',
            ),
            SavedMessage(
              id: 'm2',
              sender: 'assistant',
              content: 'لديك حجز مؤكد في عيادة الاخلاص.',
              toolNames: ['get_my_appointments'],
            ),
          ],
        },
      );

      await tester.pumpWidget(
        MaterialApp(
          home: Directionality(
            textDirection: TextDirection.rtl,
            child: PatientAiAssistantScreen(client: fakeClient),
          ),
        ),
      );
      await tester.pumpAndSettle();

      // Restored saved messages from DB automatically
      expect(find.text('اعرض مواعيدي'), findsOneWidget);
      expect(find.text('لديك حجز مؤكد في عيادة الاخلاص.'), findsOneWidget);
      expect(find.text('استرجاع مواعيدك'), findsOneWidget);

      // Sending a follow-up streams in the same conversation
      await tester.enterText(find.byType(TextField), 'كم الانتظار؟');
      await tester.tap(find.byIcon(Icons.send));
      await tester.pumpAndSettle();

      expect(find.text('رد مباشر من المساعد'), findsOneWidget);
    },
  );

  testWidgets(
    'ClinicAiAssistantScreen loads doctor saved conversations and history sheet',
    (tester) async {
      final fakeClient = _FakeStreamingAgentClient(
        ({required message, sessionId, required config}) =>
            const Stream<AgentStreamEvent>.empty(),
        initialSessions: const [
          SavedConversation(
            sessionId: 'doc-sess-1',
            role: 'doctor',
            clinicId: 1,
            title: 'ملخص العيادة اليوم',
            messageCount: 2,
            updatedAt: '2026-12-20T20:00:00+00:00',
          ),
        ],
        initialMessages: const {
          'doc-sess-1': [
            SavedMessage(
              id: 'dm1',
              sender: 'user',
              content: 'ملخص العيادة اليوم',
            ),
            SavedMessage(
              id: 'dm2',
              sender: 'assistant',
              content: 'إجمالي المواعيد اليوم 6 وإيراد الكشوفات 1050 جنيه.',
              toolNames: ['get_clinic_analytics'],
            ),
          ],
        },
      );

      await tester.pumpWidget(
        MaterialApp(
          home: Directionality(
            textDirection: TextDirection.rtl,
            child: ClinicAiAssistantScreen(
              config: const AgentConfig(
                role: AgentRole.doctor,
                userId: AgentConfig.defaultDoctorUserId,
                clinicId: AgentConfig.defaultClinicId,
              ),
              client: fakeClient,
            ),
          ),
        ),
      );
      await tester.pumpAndSettle();

      expect(
        find.text('إجمالي المواعيد اليوم 6 وإيراد الكشوفات 1050 جنيه.'),
        findsOneWidget,
      );
      expect(find.text('تحليل إحصائيات وأداء العيادة'), findsOneWidget);

      // Open history bottom sheet
      await tester.tap(find.byIcon(Icons.history_rounded));
      await tester.pumpAndSettle();
      expect(find.text('سجل المحادثات المحفوظة'), findsOneWidget);
      expect(find.text('ملخص العيادة اليوم'), findsWidgets);
    },
  );

  testWidgets('MarkdownMessageText renders bold, lists, headings, code, and tables without raw markers', (
    tester,
  ) async {
    const md = '''
### العيادات المتاحة
* **عيادة الإخلاص** — التخصص: *الباطنة*
* السعر: `350 ج.م`

1. احجز موعدك الآن
2. تابع دورك المباشر

| العيادة | السعر |
| --- | --- |
| الإخلاص | 350 |
''';

    await tester.pumpWidget(
      const MaterialApp(
        home: Directionality(
          textDirection: TextDirection.rtl,
          child: Scaffold(
            body: SingleChildScrollView(
              child: MarkdownMessageText(
                data: md,
                baseStyle: TextStyle(fontSize: 13, color: Colors.black),
              ),
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    // Headings, bold text, list items, code, and table cells render cleanly
    expect(find.text('العيادات المتاحة'), findsOneWidget);
    expect(find.text('عيادة الإخلاص — التخصص: الباطنة'), findsOneWidget);
    expect(find.text('السعر: 350 ج.م'), findsOneWidget);
    expect(find.text('احجز موعدك الآن'), findsOneWidget);
    expect(find.text('1.'), findsOneWidget);
    expect(find.text('الإخلاص'), findsOneWidget);
    expect(find.text('350'), findsOneWidget);

    // Raw markdown syntax must not leak into rendered text
    expect(find.textContaining('**'), findsNothing);
    expect(find.textContaining('###'), findsNothing);
    expect(find.textContaining('`'), findsNothing);

    // Verify bold span actually has FontWeight.w700
    final spans = parseMarkdownInline(
      'مرحباً **دكتور أحمد** في `3yadty`',
      baseStyle: const TextStyle(fontSize: 13),
    );
    final boldSpan = spans
        .whereType<TextSpan>()
        .firstWhere((s) => s.style?.fontWeight == FontWeight.w700);
    expect(boldSpan.toPlainText(), 'دكتور أحمد');

    // Verify streaming unclosed bold does not leak raw **
    final streamingSpans = parseMarkdownInline(
      'موعدك في **عيادة الإخلاص',
      baseStyle: const TextStyle(fontSize: 13),
      isStreaming: true,
    );
    final plainStreaming = TextSpan(children: streamingSpans).toPlainText();
    expect(plainStreaming, 'موعدك في عيادة الإخلاص');
    expect(plainStreaming.contains('**'), isFalse);
  });

  testWidgets('ClinicAiAssistantScreen hides financial summary in nurse role and uses injected client', (
    tester,
  ) async {
    final fakeClient = _FakeStreamingAgentClient(
      ({required message, sessionId, required config}) => const Stream.empty(),
    );

    await tester.pumpWidget(
      MaterialApp(
        home: Directionality(
          textDirection: TextDirection.rtl,
          child: ClinicAiAssistantScreen(
            config: const AgentConfig(
              role: AgentRole.nurse,
              userId: AgentConfig.defaultDoctorUserId,
              clinicId: AgentConfig.defaultClinicId,
            ),
            client: fakeClient,
            autoLoadHistory: false,
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(fakeClient.financialSummaryCalls, 0);

    await tester.tap(find.text(AgentRole.clinic.labelAr));
    await tester.pumpAndSettle();
    expect(fakeClient.financialSummaryCalls, 1);
  });
}
