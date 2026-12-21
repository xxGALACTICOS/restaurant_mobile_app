import 'dart:async';

import 'package:flutter/material.dart';

import '../navigation/clinic_navigation.dart';
import '../services/agent_chat_service.dart';
import '../services/agent_config.dart';
import '../theme/clinic_theme.dart';
import 'agent_conversation_screen.dart';

class PatientAiAssistantScreen extends StatefulWidget {
  const PatientAiAssistantScreen({
    super.key,
    this.config = const AgentConfig(
      role: AgentRole.patient,
      userId: AgentConfig.defaultPatientUserId,
    ),
    this.client,
    this.autoLoadHistory = true,
  });

  final AgentConfig config;
  final AgentChatClient? client;
  final bool autoLoadHistory;

  @override
  State<PatientAiAssistantScreen> createState() =>
      _PatientAiAssistantScreenState();
}

class _PatientAiAssistantScreenState extends State<PatientAiAssistantScreen> {
  final TextEditingController _messageController = TextEditingController();
  final ScrollController _scrollController = ScrollController();

  late final AgentChatClient _client;
  final List<ConversationMessage> _messages = [
    const ConversationMessage(
      id: 'welcome',
      text:
          'أهلاً بيك! أنا مساعدك الذكي في عيادتي. اسألني عن العيادات، التقييمات، حجز موعد، متابعة دورك، أو مفضلاتك.',
      isUser: false,
    ),
  ];

  List<SavedConversation> _savedSessions = const [];
  StreamSubscription<AgentStreamEvent>? _activeStream;
  String? _sessionId;
  bool _isStreaming = false;
  bool _isLoadingHistory = false;
  int _messageSeq = 0;

  @override
  void initState() {
    super.initState();
    _client = widget.client ?? HttpAgentChatClient();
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

  String _nextId() => 'p_msg_${++_messageSeq}';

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
      final sessions = await _client.listSessions(config: widget.config);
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
        config: widget.config,
      );
      if (!mounted) return;
      setState(() {
        _isStreaming = false;
        _sessionId = conversation.sessionId;
        _messages.removeRange(1, _messages.length);
        _messages.addAll(saved.map(ConversationMessage.fromSaved));
      });
      _scrollToBottom();
    } finally {
      if (mounted) setState(() => _isLoadingHistory = false);
    }
  }

  Future<void> _deleteSavedConversation(SavedConversation conversation) async {
    await _client.resetSession(
      sessionId: conversation.sessionId,
      config: widget.config,
    );
    if (!mounted) return;
    final wasActive = _sessionId == conversation.sessionId;
    setState(() {
      _savedSessions = _savedSessions
          .where((s) => s.sessionId != conversation.sessionId)
          .toList();
      if (wasActive) {
        _sessionId = null;
        _messages.removeRange(1, _messages.length);
      }
    });
  }

  Future<void> _openHistorySheet() async {
    final sessions = await _client.listSessions(config: widget.config);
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

  Future<void> _startNewChat() async {
    await _activeStream?.cancel();
    _activeStream = null;
    if (!mounted) return;
    setState(() {
      _isStreaming = false;
      _sessionId = null;
      _messages.removeRange(1, _messages.length);
    });
  }

  void _sendMessage([String? suggestedMessage]) {
    final message = (suggestedMessage ?? _messageController.text).trim();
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
        .streamChat(
          message: message,
          sessionId: _sessionId,
          config: widget.config,
        )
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
              (msg) =>
                  msg.isStreaming ? msg.copyWith(isStreaming: false) : msg,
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

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        leading: IconButton(
          tooltip: 'رجوع',
          onPressed: () => closeClinicFlutterScreen(context),
          icon: const Icon(Icons.arrow_forward),
        ),
        title: const Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'مساعدك الذكي',
              style: TextStyle(
                fontFamily: 'Cairo',
                fontWeight: FontWeight.w700,
                fontSize: 16,
              ),
            ),
            Text(
              'مساعد خدمات المريض',
              style: TextStyle(fontSize: 11, color: ClinicTheme.muted),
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
            onPressed: _isStreaming ? null : _startNewChat,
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
                const _AgentWelcomeCard(),
                const SizedBox(height: 14),
                ..._messages.map(
                  (message) => StreamingMessageBubble(message: message),
                ),
                if (_messages.length <= 1) ...[
                  const SizedBox(height: 18),
                  const Text(
                    'جرّب تسألني عن',
                    style: TextStyle(
                      fontFamily: 'Cairo',
                      fontWeight: FontWeight.w700,
                      fontSize: 14,
                    ),
                  ),
                  const SizedBox(height: 8),
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [
                      _SuggestionButton(
                        text: 'اعرض العيادات المتاحة',
                        onTap: () => _sendMessage(
                          'اعرض العيادات والأطباء المتاحين وتقييماتهم وأسعار الكشف',
                        ),
                      ),
                      _SuggestionButton(
                        text: 'عايز أحجز موعد',
                        onTap: () =>
                            _sendMessage('عايز أحجز موعد في عيادة متاحة'),
                      ),
                      _SuggestionButton(
                        text: 'راجع مواعيدي ودوري',
                        onTap: () =>
                            _sendMessage('عايز أراجع مواعيدي وحالة دوري'),
                      ),
                      _SuggestionButton(
                        text: 'المفضلة والإشعارات',
                        onTap: () => _sendMessage(
                          'اعرض عياداتي المفضلة وآخر إشعاراتي',
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 16),
                  _QuickActionsCard(onPrompt: _sendMessage),
                ],
                const SizedBox(height: 12),
                const Text(
                  'المساعد يساعدك في خدمات التطبيق ومراجعة بياناتك، ولا يقدم تشخيصًا طبيًا أو بديلًا عن استشارة الطبيب.',
                  textAlign: TextAlign.center,
                  style: TextStyle(
                    color: ClinicTheme.muted,
                    fontSize: 11,
                    height: 1.5,
                  ),
                ),
              ],
            ),
          ),
          StreamingChatInput(
            controller: _messageController,
            isStreaming: _isStreaming,
            hintText: 'اكتب سؤالك هنا...',
            onSend: () => _sendMessage(),
            onStop: _stopStreaming,
          ),
        ],
      ),
    );
  }
}

class _AgentWelcomeCard extends StatelessWidget {
  const _AgentWelcomeCard();

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: ClinicTheme.primaryContainer,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: ClinicTheme.primary),
      ),
      child: const Row(
        children: [
          Icon(
            Icons.auto_awesome,
            color: ClinicTheme.onPrimaryContainer,
            size: 26,
          ),
          SizedBox(width: 10),
          Expanded(
            child: Text(
              'خلّي رحلتك الصحية أسهل. اسألني أو اختار إجراء من الاقتراحات.',
              style: TextStyle(
                color: ClinicTheme.onPrimaryContainer,
                fontSize: 13,
                height: 1.5,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _SuggestionButton extends StatelessWidget {
  const _SuggestionButton({required this.text, required this.onTap});

  final String text;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return OutlinedButton(
      onPressed: onTap,
      style: OutlinedButton.styleFrom(
        foregroundColor: ClinicTheme.text,
        backgroundColor: ClinicTheme.surface,
        side: const BorderSide(color: ClinicTheme.border),
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
        shape: const StadiumBorder(),
      ),
      child: Text(text, style: const TextStyle(fontSize: 12)),
    );
  }
}

class _QuickActionsCard extends StatelessWidget {
  const _QuickActionsCard({required this.onPrompt});

  final ValueChanged<String> onPrompt;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: ClinicTheme.surface,
        border: Border.all(color: ClinicTheme.border),
        borderRadius: BorderRadius.circular(16),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const Text(
            'إجراءات سريعة',
            style: TextStyle(
              fontFamily: 'Cairo',
              fontWeight: FontWeight.w700,
              fontSize: 14,
            ),
          ),
          const SizedBox(height: 10),
          _ActionRow(
            icon: Icons.search,
            title: 'البحث عن عيادة',
            subtitle: 'استعرض العيادات والأطباء المتاحين وتقييماتهم',
            onTap: () => onPrompt('اعرض العيادات والأطباء المتاحين الآن'),
          ),
          const Divider(color: ClinicTheme.border),
          _ActionRow(
            icon: Icons.calendar_month_outlined,
            title: 'تجهيز حجز جديد',
            subtitle: 'اعرف المواعيد المتاحة واحجز موعدك بسهولة',
            onTap: () => onPrompt('ساعدني أختار عيادة وأحجز موعد جديد'),
          ),
          const Divider(color: ClinicTheme.border),
          _ActionRow(
            icon: Icons.confirmation_number_outlined,
            title: 'متابعة المواعيد والدور المباشر',
            subtitle: 'استعرض حجوزاتك وحالة الانتظار وتقييماتك',
            onTap: () => onPrompt('اعرض مواعيدي وحالة الدور المباشر'),
          ),
        ],
      ),
    );
  }
}

class _ActionRow extends StatelessWidget {
  const _ActionRow({
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.onTap,
  });

  final IconData icon;
  final String title;
  final String subtitle;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return TextButton(
      onPressed: onTap,
      style: TextButton.styleFrom(
        foregroundColor: ClinicTheme.text,
        padding: const EdgeInsets.symmetric(vertical: 8),
        alignment: AlignmentDirectional.centerStart,
      ),
      child: Row(
        children: [
          Icon(icon, color: ClinicTheme.primary, size: 22),
          const SizedBox(width: 10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: const TextStyle(fontWeight: FontWeight.w700),
                ),
                const SizedBox(height: 2),
                Text(
                  subtitle,
                  style: const TextStyle(
                    color: ClinicTheme.muted,
                    fontSize: 11,
                  ),
                ),
              ],
            ),
          ),
          const Icon(Icons.chevron_left, color: ClinicTheme.muted),
        ],
      ),
    );
  }
}
