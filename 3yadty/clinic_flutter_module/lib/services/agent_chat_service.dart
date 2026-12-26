import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'agent_config.dart';

sealed class AgentStreamEvent {
  const AgentStreamEvent();
}

final class AgentSessionEvent extends AgentStreamEvent {
  const AgentSessionEvent({required this.sessionId, required this.role});

  final String sessionId;
  final String role;
}

final class AgentToolCallEvent extends AgentStreamEvent {
  const AgentToolCallEvent({required this.name, required this.args});

  final String name;
  final Map<String, dynamic> args;
}

final class AgentDeltaEvent extends AgentStreamEvent {
  const AgentDeltaEvent(this.text);

  final String text;
}

final class AgentDoneEvent extends AgentStreamEvent {
  const AgentDoneEvent({
    required this.sessionId,
    required this.reply,
    this.toolNames = const [],
    this.actions = const {},
  });

  final String sessionId;
  final String reply;
  final List<String> toolNames;
  final Map<String, String> actions;
}

final class AgentErrorEvent extends AgentStreamEvent {
  const AgentErrorEvent(this.message);

  final String message;
}

class SavedConversation {
  const SavedConversation({
    required this.sessionId,
    required this.role,
    this.clinicId,
    this.title = '',
    this.messageCount = 0,
    this.createdAt = '',
    this.updatedAt = '',
  });

  final String sessionId;
  final String role;
  final int? clinicId;
  final String title;
  final int messageCount;
  final String createdAt;
  final String updatedAt;

  factory SavedConversation.fromJson(Map<String, dynamic> json) {
    final rawClinic = json['clinic_id'];
    return SavedConversation(
      sessionId: '${json['session_id'] ?? json['id'] ?? ''}',
      role: '${json['role'] ?? ''}',
      clinicId: rawClinic is int
          ? rawClinic
          : int.tryParse('${rawClinic ?? ''}'),
      title: '${json['title'] ?? ''}',
      messageCount: (json['message_count'] as num?)?.toInt() ?? 0,
      createdAt: '${json['created_at'] ?? ''}',
      updatedAt: '${json['updated_at'] ?? ''}',
    );
  }
}

class SavedMessage {
  const SavedMessage({
    required this.id,
    required this.sender,
    required this.content,
    this.toolNames = const [],
    this.createdAt = '',
  });

  final String id;
  final String sender;
  final String content;
  final List<String> toolNames;
  final String createdAt;

  bool get isUser => sender == 'user';

  factory SavedMessage.fromJson(Map<String, dynamic> json) {
    final rawTools = json['tool_calls'];
    final names = <String>[];
    if (rawTools is List) {
      for (final item in rawTools) {
        if (item is Map && item['name'] != null) {
          final name = '${item['name']}';
          if (name.isNotEmpty && !names.contains(name)) {
            names.add(name);
          }
        }
      }
    }
    return SavedMessage(
      id: '${json['id'] ?? ''}',
      sender: '${json['sender'] ?? 'assistant'}',
      content: '${json['content'] ?? ''}',
      toolNames: names,
      createdAt: '${json['created_at'] ?? ''}',
    );
  }
}

/// Human-friendly Arabic label for backend Supabase agent tool names.
String toolLabelAr(String toolName) {
  switch (toolName) {
    // Shared directory & availability
    case 'list_clinics':
      return 'البحث في العيادات والأطباء';
    case 'get_clinic_details':
      return 'تفاصيل العيادة وساعات العمل';
    case 'get_clinic_reviews':
      return 'قراءة تقييمات العيادة';
    case 'get_clinic_availability':
      return 'فحص المواعيد والدور المتاح';
    case 'get_my_notifications':
      return 'مراجعة الإشعارات';
    case 'mark_notifications_read':
      return 'تحديد الإشعارات كمقروءة';
    case 'get_current_time':
      return 'التحقق من الوقت الحالي';

    // Patient tools
    case 'get_my_profile':
      return 'استرجاع ملفك الشخصي';
    case 'update_my_profile':
      return 'تحديث بياناتك الشخصية';
    case 'get_my_favorites':
      return 'استعراض عياداتك المفضلة';
    case 'add_favorite_clinic':
      return 'إضافة العيادة للمفضلة';
    case 'remove_favorite_clinic':
      return 'إزالة العيادة من المفضلة';
    case 'get_my_appointments':
      return 'استرجاع مواعيدك';
    case 'get_my_queue_status':
      return 'متابعة دورك المباشر';
    case 'create_my_appointment':
      return 'حجز موعد جديد';
    case 'cancel_my_appointment':
      return 'إلغاء الحجز';
    case 'submit_clinic_review':
      return 'إرسال تقييم العيادة';
    case 'get_my_reviews':
      return 'استعراض تقييماتك السابقة';

    // Doctor / Clinic / Nurse tools
    case 'get_my_clinic_overview':
      return 'ملخص العيادة اليوم';
    case 'update_clinic_profile':
      return 'تحديث بيانات العيادة';
    case 'update_clinic_closure':
      return 'تحديث حالة فتح/إغلاق العيادة';
    case 'update_clinic_settings':
      return 'تحديث إعدادات العيادة';
    case 'update_working_hours':
      return 'تحديث ساعات العمل';
    case 'get_clinic_appointments':
      return 'استرجاع مواعيد العيادة';
    case 'get_clinic_queue':
      return 'فحص دور العيادة المباشر';
    case 'create_manual_appointment':
      return 'إنشاء حجز يدوي للمريض';
    case 'update_appointment_status':
      return 'تحديث حالة الموعد';
    case 'update_appointment_notes':
      return 'حفظ ملاحظات الكشف';
    case 'reschedule_appointment':
      return 'إعادة جدولة الموعد';
    case 'reorder_queue_appointment':
      return 'إعادة ترتيب الدور';
    case 'cancel_clinic_appointment':
      return 'إلغاء موعد بالعيادة';
    case 'list_clinic_patients':
      return 'استعراض قائمة مرضى العيادة';
    case 'get_patient_history':
      return 'مراجعة سجل وزيارات المريض';
    case 'add_or_update_clinic_patient':
      return 'حفظ بيانات المريض بالعيادة';
    case 'get_clinic_analytics':
      return 'تحليل إحصائيات وأداء العيادة';
    case 'get_financial_transactions':
      return 'مراجعة المعاملات المالية';
    case 'record_financial_transaction':
      return 'تسجيل معاملة مالية';
    case 'get_my_clinic_reviews':
      return 'مراجعة تقييمات المرضى للعيادة';

    default:
      return toolName;
  }
}

/// Parses a stream of UTF-8 SSE lines (`event: ...`, `data: ...`, blank line)
/// into typed [AgentStreamEvent] instances.
Stream<AgentStreamEvent> parseSseLines(Stream<String> lines) async* {
  String? currentEvent;
  final dataLines = <String>[];

  AgentStreamEvent? flush() {
    if (dataLines.isEmpty) {
      currentEvent = null;
      return null;
    }
    final eventName = (currentEvent ?? 'message').trim();
    final rawData = dataLines.join('\n').trim();
    currentEvent = null;
    dataLines.clear();

    if (rawData.isEmpty) return null;

    try {
      final decoded = jsonDecode(rawData);
      if (decoded is! Map<String, dynamic>) {
        return null;
      }

      switch (eventName) {
        case 'session':
          return AgentSessionEvent(
            sessionId: '${decoded['session_id'] ?? ''}',
            role: '${decoded['role'] ?? ''}',
          );
        case 'tool_call':
          final rawArgs = decoded['args'];
          return AgentToolCallEvent(
            name: '${decoded['name'] ?? ''}',
            args: rawArgs is Map<String, dynamic>
                ? rawArgs
                : const <String, dynamic>{},
          );
        case 'delta':
          return AgentDeltaEvent('${decoded['text'] ?? ''}');
        case 'done':
          final rawTools = decoded['tool_calls'];
          final names = <String>[];
          if (rawTools is List) {
            for (final item in rawTools) {
              if (item is Map && item['name'] != null) {
                final toolName = '${item['name']}';
                if (toolName.isNotEmpty && !names.contains(toolName)) {
                  names.add(toolName);
                }
              }
            }
          }
          return AgentDoneEvent(
            sessionId: '${decoded['session_id'] ?? ''}',
            reply: '${decoded['reply'] ?? ''}',
            toolNames: names,
            actions: decoded['actions'] is Map
                ? Map<String, String>.from(decoded['actions'] as Map)
                : const {},
          );
        case 'error':
          return AgentErrorEvent(
            '${decoded['detail'] ?? 'حدث خطأ أثناء معالجة الطلب.'}',
          );
        default:
          return null;
      }
    } catch (_) {
      return null;
    }
  }

  await for (final line in lines) {
    if (line.isEmpty) {
      final event = flush();
      if (event != null) yield event;
      continue;
    }
    if (line.startsWith(':')) {
      continue;
    }
    if (line.startsWith('event:')) {
      currentEvent = line.substring(6).trim();
    } else if (line.startsWith('data:')) {
      dataLines.add(line.substring(5).trimLeft());
    }
  }

  final trailing = flush();
  if (trailing != null) yield trailing;
}

abstract class AgentChatClient {
  Stream<AgentStreamEvent> streamChat({
    required String message,
    String? sessionId,
    required AgentConfig config,
  });

  Future<List<SavedConversation>> listSessions({
    required AgentConfig config,
    int limit = 20,
  });

  Future<List<SavedMessage>> getSessionMessages({
    required String sessionId,
    required AgentConfig config,
  });

  Future<void> resetSession({
    required String sessionId,
    required AgentConfig config,
  });

  Future<Map<String, dynamic>> fetchFinancialSummary({
    required AgentConfig config,
    required String dateFrom,
    required String dateTo,
  });
}

class HttpAgentChatClient implements AgentChatClient {
  HttpAgentChatClient({HttpClient? httpClient}) : _httpClient = httpClient;

  final HttpClient? _httpClient;

  HttpClient _createClient(AgentConfig config) {
    if (_httpClient != null) return _httpClient;
    if (!const bool.fromEnvironment('dart.vm.product') &&
        config.baseUrl == 'https://127.0.0.1:18443') {
      const ca = String.fromEnvironment('USB_STAGING_CA');
      if (ca.isEmpty) throw StateError('Missing USB staging certificate');
      final tls = SecurityContext(withTrustedRoots: false)
        ..setTrustedCertificatesBytes(base64Decode(ca));
      return HttpClient(context: tls)
        ..findProxy = ((_) => 'DIRECT')
        ..connectionTimeout = const Duration(seconds: 15);
    }
    return HttpClient()..connectionTimeout = const Duration(seconds: 15);
  }

  String _normalizedBase(String raw) {
    final trimmed = raw.trim();
    if (trimmed.endsWith('/')) {
      return trimmed.substring(0, trimmed.length - 1);
    }
    return trimmed;
  }

  @override
  Future<Map<String, dynamic>> fetchFinancialSummary({
    required AgentConfig config,
    required String dateFrom,
    required String dateTo,
  }) async {
    final ownsClient = _httpClient == null;
    final client = _createClient(config);
    try {
      final uri = Uri.parse(
        '${_normalizedBase(config.baseUrl)}/financial-summary',
      ).replace(queryParameters: {
        'date_from': dateFrom,
        'date_to': dateTo,
      });
      final request = await client.getUrl(uri);
      config
          .buildHeaders(accept: 'application/json')
          .forEach(request.headers.set);
      final response = await request.close();
      final body = await response.transform(utf8.decoder).join();
      dynamic decoded;
      try {
        decoded = body.isEmpty ? null : jsonDecode(body);
      } catch (_) {
        decoded = null;
      }
      if (response.statusCode != HttpStatus.ok ||
          decoded is! Map<String, dynamic> ||
          decoded['ok'] != true) {
        final detail = decoded is Map ? decoded['detail'] : null;
        throw HttpException(
          detail?.toString() ??
              'تعذر تحميل الملخص المالي (HTTP ${response.statusCode}).',
        );
      }
      final totals = decoded['totals'];
      if (totals is! Map<String, dynamic>) {
        throw const FormatException('استجابة الملخص المالي غير صحيحة.');
      }
      return totals;
    } finally {
      if (ownsClient) client.close(force: false);
    }
  }

  @override
  Stream<AgentStreamEvent> streamChat({
    required String message,
    String? sessionId,
    required AgentConfig config,
  }) async* {
    final ownsClient = _httpClient == null;
    final client = _createClient(config);

    try {
      final uri = Uri.parse('${_normalizedBase(config.baseUrl)}/chat/stream');
      final request = await client.postUrl(uri);

      config
          .buildHeaders(accept: 'text/event-stream')
          .forEach(request.headers.set);

      final payload = <String, dynamic>{
        'message': message,
        if (sessionId != null && sessionId.isNotEmpty) 'session_id': sessionId,
      };
      final bodyBytes = utf8.encode(jsonEncode(payload));
      request.contentLength = bodyBytes.length;
      request.add(bodyBytes);

      final response = await request.close();
      if (response.statusCode != HttpStatus.ok) {
        final errorBody = await response.transform(utf8.decoder).join();
        String detail = 'تعذر الاتصال بالمساعد (${response.statusCode}).';
        try {
          final parsed = jsonDecode(errorBody);
          if (parsed is Map && parsed['detail'] != null) {
            detail = '${parsed['detail']}';
          }
        } catch (_) {}
        yield AgentErrorEvent(detail);
        return;
      }

      final lineStream = response
          .transform(utf8.decoder)
          .transform(const LineSplitter());

      await for (final event in parseSseLines(lineStream)) {
        yield event;
      }
    } on SocketException {
      yield const AgentErrorEvent(
        'تعذر الوصول لخادم المساعد. تأكد من تشغيل خادم FastAPI واتصال الشبكة.',
      );
    } on TimeoutException {
      yield const AgentErrorEvent('انتهت مهلة الاتصال بخادم المساعد.');
    } catch (exc) {
      yield AgentErrorEvent('حدث خطأ غير متوقع: $exc');
    } finally {
      if (ownsClient) {
        client.close(force: false);
      }
    }
  }

  @override
  Future<List<SavedConversation>> listSessions({
    required AgentConfig config,
    int limit = 20,
  }) async {
    final ownsClient = _httpClient == null;
    final client = _createClient(config);
    try {
      final uri = Uri.parse(
        '${_normalizedBase(config.baseUrl)}/sessions?role=${Uri.encodeQueryComponent(config.role.apiValue)}&limit=$limit',
      );
      final request = await client.getUrl(uri);
      config
          .buildHeaders(accept: 'application/json')
          .forEach(request.headers.set);
      final response = await request.close();
      if (response.statusCode != HttpStatus.ok) {
        await response.drain<void>();
        return const [];
      }
      final body = await response.transform(utf8.decoder).join();
      final decoded = jsonDecode(body);
      if (decoded is Map && decoded['sessions'] is List) {
        return (decoded['sessions'] as List)
            .whereType<Map<String, dynamic>>()
            .map(SavedConversation.fromJson)
            .toList();
      }
      return const [];
    } catch (_) {
      return const [];
    } finally {
      if (ownsClient) {
        client.close(force: false);
      }
    }
  }

  @override
  Future<List<SavedMessage>> getSessionMessages({
    required String sessionId,
    required AgentConfig config,
  }) async {
    if (sessionId.isEmpty) return const [];
    final ownsClient = _httpClient == null;
    final client = _createClient(config);
    try {
      final uri = Uri.parse(
        '${_normalizedBase(config.baseUrl)}/sessions/${Uri.encodeComponent(sessionId)}/messages',
      );
      final request = await client.getUrl(uri);
      config
          .buildHeaders(accept: 'application/json')
          .forEach(request.headers.set);
      final response = await request.close();
      if (response.statusCode != HttpStatus.ok) {
        await response.drain<void>();
        return const [];
      }
      final body = await response.transform(utf8.decoder).join();
      final decoded = jsonDecode(body);
      if (decoded is Map && decoded['messages'] is List) {
        return (decoded['messages'] as List)
            .whereType<Map<String, dynamic>>()
            .map(SavedMessage.fromJson)
            .toList();
      }
      return const [];
    } catch (_) {
      return const [];
    } finally {
      if (ownsClient) {
        client.close(force: false);
      }
    }
  }

  @override
  Future<void> resetSession({
    required String sessionId,
    required AgentConfig config,
  }) async {
    if (sessionId.isEmpty) return;
    final ownsClient = _httpClient == null;
    final client = _createClient(config);
    try {
      final uri = Uri.parse(
        '${_normalizedBase(config.baseUrl)}/sessions/${Uri.encodeComponent(sessionId)}',
      );
      final request = await client.deleteUrl(uri);
      config
          .buildHeaders(accept: 'application/json')
          .forEach(request.headers.set);
      final response = await request.close();
      await response.drain<void>();
    } catch (_) {
      // Best-effort session cleanup on server.
    } finally {
      if (ownsClient) {
        client.close(force: false);
      }
    }
  }
}
