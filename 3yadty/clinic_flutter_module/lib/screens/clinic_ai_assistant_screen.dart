import 'dart:async';

import 'package:flutter/material.dart';

import '../navigation/clinic_navigation.dart';
import '../services/agent_chat_service.dart';
import '../services/agent_config.dart';
import '../theme/clinic_theme.dart';
import 'agent_conversation_screen.dart';

class ClinicAiAssistantScreen extends StatefulWidget {
  const ClinicAiAssistantScreen({
    super.key,
    this.config = const AgentConfig(
      role: AgentRole.doctor,
      userId: AgentConfig.defaultDoctorUserId,
      clinicId: AgentConfig.defaultClinicId,
    ),
    this.client,
    this.autoLoadHistory = true,
  });

  final AgentConfig config;
  final AgentChatClient? client;
  final bool autoLoadHistory;

  @override
  State<ClinicAiAssistantScreen> createState() =>
      _ClinicAiAssistantScreenState();
}

class _ClinicAiAssistantScreenState extends State<ClinicAiAssistantScreen> {
  final TextEditingController _messageController = TextEditingController();
  final ScrollController _scrollController = ScrollController();

  late final AgentChatClient _client;
  late AgentConfig _config;
  final List<ConversationMessage> _messages = [];
  List<SavedConversation> _savedSessions = const [];

  StreamSubscription<AgentStreamEvent>? _activeStream;
  String? _sessionId;
  bool _isStreaming = false;
  bool _isLoadingHistory = false;
  int _messageSeq = 0;

  String _actionState = '';
  bool _showActionCard = true;

  @override
  void initState() {
    super.initState();
    _client = widget.client ?? HttpAgentChatClient();
    _config = widget.config;
    if (widget.autoLoadHistory) {
      unawaited(_loadSavedHistory(restoreLatest: true));
    }
  }

  @override
  void dispose() {
    _activeStream?.cancel();
    _messageController.dispose();
    _scrollController.dispose();
    super.dispose();
  }

  String _nextId() => 'c_msg_${++_messageSeq}';

  void _scrollToBottom() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!_scrollController.hasClients) return;
      _scrollController.animateTo(
        _scrollController.position.maxScrollExtent,
        duration: const Duration(milliseconds: 180),
        curve: Curves.easeOut,
      );
    });
  }

  Future<void> _loadSavedHistory({required bool restoreLatest}) async {
    if (!mounted) return;
    setState(() => _isLoadingHistory = true);
    try {
      final sessions = await _client.listSessions(config: _config);
      if (!mounted) return;
      setState(() => _savedSessions = sessions);

      if (restoreLatest && sessions.isNotEmpty && _sessionId == null) {
        final latest = sessions.first;
        if (latest.messageCount > 0) {
          await _selectSavedConversation(latest);
        }
      }
    } finally {
      if (mounted) setState(() => _isLoadingHistory = false);
    }
  }

  Future<void> _selectSavedConversation(SavedConversation conversation) async {
    await _activeStream?.cancel();
    _activeStream = null;
    if (!mounted) return;

    setState(() => _isLoadingHistory = true);
    try {
      final saved = await _client.getSessionMessages(
        sessionId: conversation.sessionId,
        config: _config,
      );
      if (!mounted) return;
      setState(() {
        _isStreaming = false;
        _sessionId = conversation.sessionId;
        _messages
          ..clear()
          ..addAll(saved.map(ConversationMessage.fromSaved));
      });
      _scrollToBottom();
    } finally {
      if (mounted) setState(() => _isLoadingHistory = false);
    }
  }

  Future<void> _deleteSavedConversation(SavedConversation conversation) async {
    await _client.resetSession(
      sessionId: conversation.sessionId,
      config: _config,
    );
    if (!mounted) return;
    final wasActive = _sessionId == conversation.sessionId;
    setState(() {
      _savedSessions = _savedSessions
          .where((s) => s.sessionId != conversation.sessionId)
          .toList();
      if (wasActive) {
        _sessionId = null;
        _messages.clear();
      }
    });
  }

  Future<void> _openHistorySheet() async {
    final sessions = await _client.listSessions(config: _config);
    if (!mounted) return;
    setState(() => _savedSessions = sessions);
    await showConversationHistorySheet(
      context: context,
      conversations: _savedSessions,
      activeSessionId: _sessionId,
      onSelect: (conv) => unawaited(_selectSavedConversation(conv)),
      onDelete: (conv) => unawaited(_deleteSavedConversation(conv)),
      onStartNew: () => unawaited(_startNewChat()),
    );
  }

  Future<void> _switchStaffRole(AgentRole role) async {
    if (role == _config.role || _isStreaming) return;
    await _startNewChat(newRole: role);
    if (widget.autoLoadHistory) {
      await _loadSavedHistory(restoreLatest: true);
    }
  }

  Future<void> _startNewChat({AgentRole? newRole}) async {
    await _activeStream?.cancel();
    _activeStream = null;

    setState(() {
      _isStreaming = false;
      _sessionId = null;
      _messages.clear();
      if (newRole != null) {
        _config = _config.copyWith(
          role: newRole,
          clinicId: _config.clinicId ?? AgentConfig.defaultClinicId,
        );
      }
    });
  }

  void _stopStreaming() {
    _activeStream?.cancel();
    _activeStream = null;
    if (!mounted) return;
    setState(() {
      _isStreaming = false;
      if (_messages.isNotEmpty && _messages.last.isStreaming) {
        final last = _messages.last;
        _messages[_messages.length - 1] = last.copyWith(
          isStreaming: false,
          text: last.text.isEmpty ? 'تم إيقاف الرد.' : last.text,
        );
      }
    });
  }

  void _sendMessage([String? suggested]) {
    final message = (suggested ?? _messageController.text).trim();
    if (message.isEmpty || _isStreaming) return;

    final assistantId = _nextId();
    setState(() {
      _messageController.clear();
      _isStreaming = true;
      _messages.add(
        ConversationMessage(id: _nextId(), text: message, isUser: true),
      );
      _messages.add(
        ConversationMessage(
          id: assistantId,
          text: '',
          isUser: false,
          isStreaming: true,
        ),
      );
    });
    _scrollToBottom();

    _activeStream = _client
        .streamChat(message: message, sessionId: _sessionId, config: _config)
        .listen(
          (event) {
            if (!mounted) return;
            _handleEvent(assistantId, event);
          },
          onError: (Object error) {
            if (!mounted) return;
            _updateAssistant(
              assistantId,
              (msg) => msg.copyWith(
                text: msg.text.isEmpty
                    ? 'حدث خطأ في الاتصال: $error'
                    : msg.text,
                isStreaming: false,
                isError: msg.text.isEmpty,
              ),
            );
            setState(() => _isStreaming = false);
          },
          onDone: () {
            if (!mounted) return;
            _updateAssistant(
              assistantId,
              (msg) => msg.isStreaming ? msg.copyWith(isStreaming: false) : msg,
            );
            setState(() {
              _isStreaming = false;
              _activeStream = null;
            });
          },
          cancelOnError: true,
        );
  }

  void _handleEvent(String assistantId, AgentStreamEvent event) {
    switch (event) {
      case AgentSessionEvent(:final sessionId):
        if (sessionId.isNotEmpty) _sessionId = sessionId;
      case AgentToolCallEvent(:final name):
        _updateAssistant(
          assistantId,
          (msg) => msg.copyWith(
            toolCalls: msg.toolCalls.contains(name)
                ? msg.toolCalls
                : [...msg.toolCalls, name],
          ),
        );
        _scrollToBottom();
      case AgentDeltaEvent(:final text):
        if (text.isEmpty) return;
        _updateAssistant(
          assistantId,
          (msg) => msg.copyWith(text: msg.text + text),
        );
        _scrollToBottom();
      case AgentDoneEvent(:final sessionId, :final reply, :final toolNames):
        if (sessionId.isNotEmpty) _sessionId = sessionId;
        _updateAssistant(
          assistantId,
          (msg) => msg.copyWith(
            text: msg.text.isEmpty ? reply : msg.text,
            isStreaming: false,
            toolCalls: toolNames.isNotEmpty ? toolNames : msg.toolCalls,
          ),
        );
        setState(() => _isStreaming = false);
        _scrollToBottom();
      case AgentErrorEvent(:final message):
        _updateAssistant(
          assistantId,
          (msg) => msg.copyWith(
            text: msg.text.isEmpty ? message : '${msg.text}\n\n⚠️ $message',
            isStreaming: false,
            isError: true,
          ),
        );
        setState(() => _isStreaming = false);
        _scrollToBottom();
    }
  }

  void _updateAssistant(
    String id,
    ConversationMessage Function(ConversationMessage current) transform,
  ) {
    final index = _messages.lastIndexWhere((m) => m.id == id);
    if (index == -1) return;
    setState(() {
      _messages[index] = transform(_messages[index]);
    });
  }

  void _confirmAction() {
    setState(() {
      _showActionCard = false;
      _actionState = 'تم تأكيد الإجراء.';
    });
  }

  void _cancelAction() {
    setState(() {
      _showActionCard = false;
      _actionState = 'تم إلغاء الإجراء.';
    });
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        leading: IconButton(
          tooltip: 'رجوع',
          onPressed: () => closeClinicFlutterScreen(context),
          icon: const Icon(Icons.arrow_forward),
        ),
        title: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text(
              'مساعد إدارة العيادة',
              style: TextStyle(
                fontFamily: 'Cairo',
                fontWeight: FontWeight.w700,
                fontSize: 16,
              ),
            ),
            Text(
              'تحليل وإدارة العيادة • ${_config.role.labelAr}',
              style: const TextStyle(fontSize: 11, color: ClinicTheme.muted),
            ),
          ],
        ),
        actions: [
          IconButton(
            tooltip: 'سجل المحادثات',
            onPressed: _isStreaming ? null : _openHistorySheet,
            icon: const Icon(Icons.history_rounded),
          ),
          IconButton(
            tooltip: 'محادثة جديدة',
            onPressed: _isStreaming ? null : () => _startNewChat(),
            icon: const Icon(Icons.add_comment_outlined),
          ),
          Container(
            margin: const EdgeInsetsDirectional.only(end: 16),
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
            decoration: BoxDecoration(
              color: ClinicTheme.primaryContainer,
              borderRadius: BorderRadius.circular(30),
            ),
            child: const Text(
              'AI',
              style: TextStyle(
                color: ClinicTheme.onPrimaryContainer,
                fontSize: 12,
              ),
            ),
          ),
        ],
      ),
      body: Column(
        children: [
          Container(
            width: double.infinity,
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 6),
            decoration: const BoxDecoration(
              color: ClinicTheme.surface,
              border: Border(bottom: BorderSide(color: ClinicTheme.border)),
            ),
            child: Row(
              children: [
                const Text(
                  'وضع العمل:',
                  style: TextStyle(fontSize: 12, color: ClinicTheme.muted),
                ),
                const SizedBox(width: 8),
                for (final role in const [
                  AgentRole.doctor,
                  AgentRole.clinic,
                  AgentRole.nurse,
                ])
                  Padding(
                    padding: const EdgeInsetsDirectional.only(end: 6),
                    child: ChoiceChip(
                      label: Text(role.labelAr),
                      selected: _config.role == role,
                      onSelected: _isStreaming
                          ? null
                          : (_) => _switchStaffRole(role),
                      selectedColor: ClinicTheme.primaryContainer,
                      labelStyle: TextStyle(
                        fontSize: 12,
                        color: _config.role == role
                            ? ClinicTheme.onPrimaryContainer
                            : ClinicTheme.text,
                      ),
                      side: BorderSide(
                        color: _config.role == role
                            ? ClinicTheme.primary
                            : ClinicTheme.border,
                      ),
                      visualDensity: VisualDensity.compact,
                    ),
                  ),
              ],
            ),
          ),
          if (_isLoadingHistory)
            const LinearProgressIndicator(
              minHeight: 2,
              color: ClinicTheme.primary,
            ),
          Expanded(
            child: ListView(
              controller: _scrollController,
              padding: const EdgeInsets.all(16),
              children: [
                if (_messages.isEmpty) ...[
                  _FinancialSummaryCard(config: _config),
                  const SizedBox(height: 12),
                  if (_showActionCard)
                    _ActionConfirmationCard(
                      onConfirm: _confirmAction,
                      onCancel: _cancelAction,
                    ),
                  if (_actionState.isNotEmpty) ...[
                    const SizedBox(height: 8),
                    Container(
                      padding: const EdgeInsets.all(12),
                      decoration: BoxDecoration(
                        color: ClinicTheme.successContainer,
                        borderRadius: BorderRadius.circular(12),
                      ),
                      child: Text(
                        _actionState,
                        style: const TextStyle(color: ClinicTheme.success),
                      ),
                    ),
                  ],
                  const SizedBox(height: 16),
                ] else ...[
                  ..._messages.map(
                    (message) => StreamingMessageBubble(message: message),
                  ),
                  const SizedBox(height: 12),
                ],
                const Text(
                  'مقترحات يمكنك سؤالها',
                  style: TextStyle(
                    fontFamily: 'Cairo',
                    fontWeight: FontWeight.w700,
                    fontSize: 13,
                  ),
                ),
                const SizedBox(height: 8),
                SizedBox(
                  height: 38,
                  child: ListView(
                    scrollDirection: Axis.horizontal,
                    children: _config.role == AgentRole.nurse
                        ? [
                            _SuggestionChip(
                              text: 'دور العيادة اليوم',
                              onTap: () =>
                                  _sendMessage('اعرض دور العيادة اليوم'),
                            ),
                            const SizedBox(width: 8),
                            _SuggestionChip(
                              text: 'مواعيد العيادة النهارده',
                              onTap: () =>
                                  _sendMessage('اعرض مواعيد العيادة النهارده'),
                            ),
                            const SizedBox(width: 8),
                            _SuggestionChip(
                              text: 'حجز يدوي لمريض',
                              onTap: () =>
                                  _sendMessage('عايز أسجل حجز يدوي جديد لمريض'),
                            ),
                            const SizedBox(width: 8),
                            _SuggestionChip(
                              text: 'قائمة المرضى',
                              onTap: () =>
                                  _sendMessage('اعرض قائمة مرضى العيادة'),
                            ),
                          ]
                        : [
                            _SuggestionChip(
                              text: 'ملخص العيادة اليوم',
                              onTap: () =>
                                  _sendMessage('اعرض ملخص العيادة اليوم'),
                            ),
                            const SizedBox(width: 8),
                            _SuggestionChip(
                              text: 'تحليلات الأداء والإيرادات',
                              onTap: () => _sendMessage(
                                'اعرض تحليلات العيادة والإيرادات والمصروفات',
                              ),
                            ),
                            const SizedBox(width: 8),
                            _SuggestionChip(
                              text: 'دور المرضى الآن',
                              onTap: () => _sendMessage(
                                'مين المرضى اللي في الدور النهارده؟',
                              ),
                            ),
                            const SizedBox(width: 8),
                            _SuggestionChip(
                              text: 'تقييمات المرضى',
                              onTap: () =>
                                  _sendMessage('اعرض تقييمات المرضى للعيادة'),
                            ),
                          ],
                  ),
                ),
              ],
            ),
          ),
          StreamingChatInput(
            controller: _messageController,
            isStreaming: _isStreaming,
            hintText: 'اسأل المساعد عن العيادة...',
            onSend: () => _sendMessage(),
            onStop: _stopStreaming,
          ),
        ],
      ),
    );
  }
}

class _FinancialSummaryCard extends StatefulWidget {
  const _FinancialSummaryCard({required this.config});

  final AgentConfig config;

  @override
  State<_FinancialSummaryCard> createState() => _FinancialSummaryCardState();
}

class _FinancialSummaryCardState extends State<_FinancialSummaryCard> {
  late Future<Map<String, dynamic>> _summaryFuture;
  late final DateTime _monthStart;
  late final DateTime _nextMonthStart;

  @override
  void initState() {
    super.initState();
    final now = DateTime.now();
    _monthStart = DateTime(now.year, now.month);
    _nextMonthStart = DateTime(now.year, now.month + 1);
    _summaryFuture = _loadSummary();
  }

  String _date(DateTime value) =>
      '${value.year.toString().padLeft(4, '0')}-'
      '${value.month.toString().padLeft(2, '0')}-'
      '${value.day.toString().padLeft(2, '0')}';

  Future<Map<String, dynamic>> _loadSummary() {
    return HttpAgentChatClient().fetchFinancialSummary(
      config: widget.config,
      dateFrom: _date(_monthStart),
      dateTo: _date(DateTime.now()),
    );
  }

  String _money(dynamic raw) {
    final value = raw is num ? raw : num.tryParse('${raw ?? ''}') ?? 0;
    final rounded = value.round().toString();
    return rounded.replaceAllMapped(
      RegExp(r'\B(?=(\d{3})+(?!\d))'),
      (match) => ',',
    );
  }

  String get _monthTitle {
    const months = [
      'يناير',
      'فبراير',
      'مارس',
      'أبريل',
      'مايو',
      'يونيو',
      'يوليو',
      'أغسطس',
      'سبتمبر',
      'أكتوبر',
      'نوفمبر',
      'ديسمبر',
    ];
    return 'ملخص الأداء المالي - ${months[_monthStart.month - 1]} ${_monthStart.year}';
  }

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: ClinicTheme.surface,
        border: Border.all(color: ClinicTheme.border),
        borderRadius: BorderRadius.circular(16),
        boxShadow: const [
          BoxShadow(
            color: Color(0x080F172A),
            blurRadius: 4,
            offset: Offset(0, 2),
          ),
        ],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(
            _monthTitle,
            style: const TextStyle(
              fontFamily: 'Cairo',
              fontWeight: FontWeight.w700,
              fontSize: 16,
            ),
          ),
          const SizedBox(height: 12),
          FutureBuilder<Map<String, dynamic>>(
            future: _summaryFuture,
            builder: (context, snapshot) {
              if (snapshot.connectionState == ConnectionState.waiting) {
                return const Padding(
                  padding: EdgeInsets.symmetric(vertical: 20),
                  child: Center(child: CircularProgressIndicator()),
                );
              }
              if (snapshot.hasError) {
                return Column(
                  children: [
                    const Text(
                      'تعذر تحميل البيانات المالية من قاعدة البيانات.',
                      textAlign: TextAlign.center,
                      style: TextStyle(color: ClinicTheme.error, fontSize: 12),
                    ),
                    TextButton.icon(
                      onPressed: () => setState(() {
                        _summaryFuture = _loadSummary();
                      }),
                      icon: const Icon(Icons.refresh),
                      label: const Text('إعادة المحاولة'),
                    ),
                  ],
                );
              }

              final totals = snapshot.data ?? const <String, dynamic>{};
              final growth = totals['revenue_growth_percent'] as num?;
              final growthLabel = growth == null
                  ? 'لا توجد بيانات للشهر السابق'
                  : '${growth >= 0 ? '+' : ''}${growth.toStringAsFixed(1)}% مقارنة بالشهر السابق';
              final growthColor = growth == null
                  ? ClinicTheme.muted
                  : growth >= 0
                  ? ClinicTheme.success
                  : ClinicTheme.error;
              return Container(
                width: double.infinity,
                padding: const EdgeInsets.all(14),
                decoration: BoxDecoration(
                  color: ClinicTheme.surface,
                  borderRadius: BorderRadius.circular(12),
                  border: Border.all(color: ClinicTheme.border),
                ),
                child: Column(
                  children: [
                    Row(
                      children: [
                        Expanded(
                          child: _FinancialMetric(
                            label: 'الإيرادات',
                            value: _money(totals['total_income']),
                            color: ClinicTheme.success,
                          ),
                        ),
                        const SizedBox(width: 8),
                        Expanded(
                          child: _FinancialMetric(
                            label: 'المصروفات',
                            value: _money(totals['total_expense']),
                            color: ClinicTheme.error,
                          ),
                        ),
                        const SizedBox(width: 8),
                        Expanded(
                          child: _FinancialMetric(
                            label: 'صافي الرصيد',
                            value: _money(totals['net_balance']),
                            color: ClinicTheme.primary,
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 14),
                    Container(
                      width: double.infinity,
                      padding: const EdgeInsets.symmetric(
                        vertical: 10,
                        horizontal: 12,
                      ),
                      decoration: BoxDecoration(
                        color: ClinicTheme.primaryContainer.withValues(
                          alpha: 0.45,
                        ),
                        borderRadius: BorderRadius.circular(10),
                      ),
                      child: Row(
                        children: [
                          const Icon(Icons.trending_up_rounded, size: 19),
                          const SizedBox(width: 8),
                          const Text(
                            'نمو الإيرادات',
                            style: TextStyle(
                              fontSize: 12,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                          const Spacer(),
                          Flexible(
                            child: Text(
                              growthLabel,
                              textAlign: TextAlign.end,
                              style: TextStyle(
                                color: growthColor,
                                fontSize: 12,
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(height: 6),
                    const Text(
                      'جميع القيم بالجنيه المصري',
                      style: TextStyle(color: ClinicTheme.muted, fontSize: 11),
                    ),
                  ],
                ),
              );
            },
          ),
          const SizedBox(height: 12),
          const Text(
            'الإيرادات والمصروفات وصافي الرصيد من معاملات العيادة، ونمو الإيرادات مقارنة بالشهر السابق.',
            style: TextStyle(
              color: ClinicTheme.text,
              fontSize: 13,
              height: 1.6,
            ),
          ),
        ],
      ),
    );
  }
}

class _FinancialMetric extends StatelessWidget {
  const _FinancialMetric({
    required this.label,
    required this.value,
    required this.color,
  });

  final String label;
  final String value;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        Text(
          label,
          textAlign: TextAlign.center,
          style: const TextStyle(color: ClinicTheme.muted, fontSize: 11),
        ),
        const SizedBox(height: 6),
        FittedBox(
          fit: BoxFit.scaleDown,
          child: Text(
            value,
            style: TextStyle(
              fontFamily: 'Cairo',
              color: color,
              fontWeight: FontWeight.w700,
              fontSize: 19,
            ),
          ),
        ),
        const SizedBox(height: 2),
        const Text(
          'ج.م',
          style: TextStyle(color: ClinicTheme.muted, fontSize: 10),
        ),
      ],
    );
  }
}

class _ActionConfirmationCard extends StatelessWidget {
  const _ActionConfirmationCard({
    required this.onConfirm,
    required this.onCancel,
  });

  final VoidCallback onConfirm;
  final VoidCallback onCancel;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: ClinicTheme.warningContainer,
        border: Border.all(color: ClinicTheme.warning),
        borderRadius: BorderRadius.circular(16),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const Row(
            children: [
              Icon(
                Icons.notifications_active_outlined,
                color: Color(0xFF92400E),
                size: 20,
              ),
              SizedBox(width: 8),
              Expanded(
                child: Text(
                  'تأكيد إرسال تنبيه للمرضى',
                  style: TextStyle(
                    fontFamily: 'Cairo',
                    fontWeight: FontWeight.w700,
                    fontSize: 14,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          const Text(
            'هل تريد إرسال إشعار بتحديث وقت الانتظار المتوقع إلى 4 مرضى في قائمة الانتظار؟',
            style: TextStyle(
              color: Color(0xFF92400E),
              fontSize: 12,
              height: 1.5,
            ),
          ),
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: ElevatedButton(
                  onPressed: onConfirm,
                  style: ElevatedButton.styleFrom(
                    backgroundColor: ClinicTheme.primary,
                    foregroundColor: Colors.white,
                    elevation: 0,
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(10),
                    ),
                  ),
                  child: const Text('تأكيد الإرسال'),
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: OutlinedButton(
                  onPressed: onCancel,
                  style: OutlinedButton.styleFrom(
                    foregroundColor: ClinicTheme.text,
                    side: const BorderSide(color: ClinicTheme.border),
                    backgroundColor: Colors.white,
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(10),
                    ),
                  ),
                  child: const Text('إلغاء'),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _SuggestionChip extends StatelessWidget {
  const _SuggestionChip({required this.text, required this.onTap});

  final String text;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return OutlinedButton(
      onPressed: onTap,
      style: OutlinedButton.styleFrom(
        backgroundColor: Colors.white,
        foregroundColor: ClinicTheme.text,
        side: const BorderSide(color: ClinicTheme.border),
        padding: const EdgeInsets.symmetric(horizontal: 12),
        shape: const StadiumBorder(),
      ),
      child: Text(text, style: const TextStyle(fontSize: 11)),
    );
  }
}
