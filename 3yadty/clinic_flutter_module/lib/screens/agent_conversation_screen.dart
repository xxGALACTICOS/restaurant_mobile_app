import 'dart:async';

import 'package:flutter/material.dart';

import '../navigation/clinic_navigation.dart';
import '../services/agent_chat_service.dart';
import '../services/agent_config.dart';
import '../theme/clinic_theme.dart';
import '../widgets/markdown_message_text.dart';

class ConversationMessage {
  const ConversationMessage({
    required this.id,
    required this.text,
    required this.isUser,
    this.isStreaming = false,
    this.isError = false,
    this.toolCalls = const [],
  });

  final String id;
  final String text;
  final bool isUser;
  final bool isStreaming;
  final bool isError;
  final List<String> toolCalls;

  factory ConversationMessage.fromSaved(SavedMessage saved) {
    return ConversationMessage(
      id: saved.id.isNotEmpty
          ? saved.id
          : 'saved_${saved.createdAt}_${saved.sender}',
      text: saved.content,
      isUser: saved.isUser,
      toolCalls: saved.toolNames,
    );
  }

  ConversationMessage copyWith({
    String? text,
    bool? isStreaming,
    bool? isError,
    List<String>? toolCalls,
  }) {
    return ConversationMessage(
      id: id,
      text: text ?? this.text,
      isUser: isUser,
      isStreaming: isStreaming ?? this.isStreaming,
      isError: isError ?? this.isError,
      toolCalls: toolCalls ?? this.toolCalls,
    );
  }
}

/// Shared RTL bottom sheet for browsing, resuming, or deleting saved conversations.
Future<void> showConversationHistorySheet({
  required BuildContext context,
  required List<SavedConversation> conversations,
  required String? activeSessionId,
  required ValueChanged<SavedConversation> onSelect,
  required ValueChanged<SavedConversation> onDelete,
  required VoidCallback onStartNew,
}) {
  return showModalBottomSheet<void>(
    context: context,
    backgroundColor: ClinicTheme.surface,
    shape: const RoundedRectangleBorder(
      borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
    ),
    builder: (sheetContext) {
      return Directionality(
        textDirection: TextDirection.rtl,
        child: SafeArea(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(16, 14, 16, 16),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Row(
                  children: [
                    const Icon(
                      Icons.history_rounded,
                      color: ClinicTheme.primary,
                      size: 20,
                    ),
                    const SizedBox(width: 8),
                    const Expanded(
                      child: Text(
                        'سجل المحادثات المحفوظة',
                        style: TextStyle(
                          fontFamily: 'Cairo',
                          fontWeight: FontWeight.w700,
                          fontSize: 15,
                        ),
                      ),
                    ),
                    TextButton.icon(
                      onPressed: () {
                        Navigator.of(sheetContext).pop();
                        onStartNew();
                      },
                      icon: const Icon(Icons.add, size: 18),
                      label: const Text('محادثة جديدة'),
                    ),
                  ],
                ),
                const Divider(color: ClinicTheme.border),
                if (conversations.isEmpty)
                  const Padding(
                    padding: EdgeInsets.symmetric(vertical: 24),
                    child: Text(
                      'لا توجد محادثات محفوظة بعد.',
                      textAlign: TextAlign.center,
                      style: TextStyle(color: ClinicTheme.muted, fontSize: 13),
                    ),
                  )
                else
                  Flexible(
                    child: ListView.separated(
                      shrinkWrap: true,
                      itemCount: conversations.length,
                      separatorBuilder: (_, __) =>
                          const Divider(color: ClinicTheme.border, height: 1),
                      itemBuilder: (_, index) {
                        final conv = conversations[index];
                        final isActive = conv.sessionId == activeSessionId;
                        final displayTitle = conv.title.trim().isNotEmpty
                            ? conv.title.trim()
                            : 'محادثة بدون عنوان';
                        final dateLabel = conv.updatedAt.length >= 16
                            ? conv.updatedAt
                                .substring(0, 16)
                                .replaceFirst('T', ' ')
                            : conv.updatedAt;
                        return ListTile(
                          contentPadding: const EdgeInsets.symmetric(
                            horizontal: 4,
                            vertical: 2,
                          ),
                          selected: isActive,
                          selectedTileColor: ClinicTheme.primaryContainer
                              .withValues(alpha: 0.45),
                          shape: RoundedRectangleBorder(
                            borderRadius: BorderRadius.circular(10),
                          ),
                          leading: Icon(
                            isActive
                                ? Icons.chat_bubble_rounded
                                : Icons.chat_bubble_outline_rounded,
                            color: isActive
                                ? ClinicTheme.primary
                                : ClinicTheme.muted,
                            size: 20,
                          ),
                          title: Text(
                            displayTitle,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: TextStyle(
                              fontSize: 13,
                              fontWeight: isActive
                                  ? FontWeight.w700
                                  : FontWeight.w500,
                            ),
                          ),
                          subtitle: Text(
                            '${conv.messageCount} رسائل${dateLabel.isNotEmpty ? ' • $dateLabel' : ''}',
                            style: const TextStyle(
                              fontSize: 11,
                              color: ClinicTheme.muted,
                            ),
                          ),
                          trailing: IconButton(
                            tooltip: 'حذف المحادثة',
                            icon: const Icon(
                              Icons.delete_outline,
                              size: 19,
                              color: ClinicTheme.error,
                            ),
                            onPressed: () {
                              Navigator.of(sheetContext).pop();
                              onDelete(conv);
                            },
                          ),
                          onTap: () {
                            Navigator.of(sheetContext).pop();
                            onSelect(conv);
                          },
                        );
                      },
                    ),
                  ),
              ],
            ),
          ),
        ),
      );
    },
  );
}

/// Reusable streaming conversation page wired to the FastAPI `/chat/stream` SSE
/// endpoint and persistent `/sessions` conversation history.
class AgentConversationScreen extends StatefulWidget {
  const AgentConversationScreen({
    super.key,
    this.initialConfig = const AgentConfig(),
    this.client,
    this.title,
    this.subtitle,
    this.welcomeMessage,
    this.suggestions,
    this.allowRoleSwitch = true,
    this.autoLoadHistory = true,
  });

  final AgentConfig initialConfig;
  final AgentChatClient? client;
  final String? title;
  final String? subtitle;
  final String? welcomeMessage;
  final List<String>? suggestions;
  final bool allowRoleSwitch;
  final bool autoLoadHistory;

  @override
  State<AgentConversationScreen> createState() =>
      _AgentConversationScreenState();
}

class _AgentConversationScreenState extends State<AgentConversationScreen> {
  final TextEditingController _messageController = TextEditingController();
  final ScrollController _scrollController = ScrollController();

  late final AgentChatClient _client;
  late AgentConfig _config;
  final List<ConversationMessage> _messages = [];
  List<SavedConversation> _savedSessions = const [];

  StreamSubscription<AgentStreamEvent>? _activeStream;
  String? _sessionId;
  Map<String, String> _actions = const {};
  bool _isStreaming = false;
  bool _isLoadingHistory = false;
  int _messageSeq = 0;

  @override
  void initState() {
    super.initState();
    _client = widget.client ?? HttpAgentChatClient();
    _config = widget.initialConfig;
    _messages.add(_welcomeMessageItem());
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

  String _nextId() => 'msg_${++_messageSeq}';

  ConversationMessage _welcomeMessageItem() {
    return ConversationMessage(
      id: _nextId(),
      text: widget.welcomeMessage ?? _defaultWelcomeForRole(_config.role),
      isUser: false,
    );
  }

  String _defaultWelcomeForRole(AgentRole role) {
    switch (role) {
      case AgentRole.patient:
        return 'أهلاً بيك! أنا مساعدك الذكي في عيادتي. اسألني عن العيادات والأطباء، التقييمات، المواعيد المتاحة، حجز أو إلغاء موعد، متابعة دورك المباشر، مفضلاتك، أو إشعاراتك.';
      case AgentRole.nurse:
        return 'أهلاً بك! أنا مساعد التمريض. أقدر أساعدك في متابعة دور العيادة المباشر، إنشاء حجز يدوي، تحديث حالة المواعيد، إعادة ترتيب الدور، والبحث في سجل المرضى.';
      case AgentRole.clinic:
      case AgentRole.doctor:
        return 'أهلاً دكتور! أقدر أساعدك في ملخص عيادتك اليوم، الدور المباشر، المواعيد، سجل وزيارات المرضى، تحليلات الأداء والإيرادات، المعاملات المالية، ساعات العمل، وتقييمات المرضى.';
    }
  }

  List<String> _suggestionsForRole(AgentRole role) {
    if (widget.suggestions != null) return widget.suggestions!;
    switch (role) {
      case AgentRole.patient:
        return const [
          'اعرض العيادات المتاحة وتقييماتها',
          'عايز أشوف مواعيدي',
          'اعرض عياداتي المفضلة',
          'راجع إشعاراتي غير المقروءة',
        ];
      case AgentRole.nurse:
        return const [
          'اعرض دور العيادة النهارده',
          'اعرض مواعيد العيادة اليوم',
          'سجّل حجز يدوي جديد لمريض',
          'اعرض قائمة مرضى العيادة',
        ];
      case AgentRole.clinic:
      case AgentRole.doctor:
        return const [
          'اعرض ملخص العيادة اليوم',
          'اعرض تحليلات وأداء العيادة',
          'مين المرضى اللي في الدور النهارده؟',
          'اعرض تقييمات المرضى للعيادة',
        ];
    }
  }

  String _screenTitle() {
    if (widget.title != null) return widget.title!;
    switch (_config.role) {
      case AgentRole.patient:
        return 'محادثة المساعد الذكي';
      case AgentRole.nurse:
        return 'مساعد التمريض والعيادة';
      case AgentRole.clinic:
        return 'مساعد إدارة العيادة';
      case AgentRole.doctor:
        return 'المساعد الطبي للطبيب';
    }
  }

  String _screenSubtitle() {
    if (widget.subtitle != null) return widget.subtitle!;
    return 'بث مباشر • ${_config.role.labelAr}';
  }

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
      if (mounted) {
        setState(() => _isLoadingHistory = false);
      }
    }
  }

  Future<void> _selectSavedConversation(SavedConversation conversation) async {
    await _activeStream?.cancel();
    _activeStream = null;
    if (!mounted) return;

    setState(() => _isLoadingHistory = true);
    try {
      final savedMessages = await _client.getSessionMessages(
        sessionId: conversation.sessionId,
        config: _config,
      );
      if (!mounted) return;
      setState(() {
        _isStreaming = false;
        _sessionId = conversation.sessionId;
        _actions = const {};
        _messages
          ..clear()
          ..add(_welcomeMessageItem())
          ..addAll(savedMessages.map(ConversationMessage.fromSaved));
      });
      _scrollToBottom();
    } finally {
      if (mounted) {
        setState(() => _isLoadingHistory = false);
      }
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
      _actions = const {};
        _messages
          ..clear()
          ..add(_welcomeMessageItem());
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
      onStartNew: () => unawaited(_startNewConversation()),
    );
  }

  Future<void> _switchRole(AgentRole role) async {
    if (role == _config.role) return;
    await _startNewConversation(newRole: role);
    if (widget.autoLoadHistory) {
      await _loadSavedHistory(restoreLatest: true);
    }
  }

  Future<void> _startNewConversation({AgentRole? newRole}) async {
    await _activeStream?.cancel();
    _activeStream = null;

    setState(() {
      _isStreaming = false;
      _sessionId = null;
      _actions = const {};
      if (newRole != null) {
        _config = AgentConfig.forRole(
          newRole,
          baseUrl: _config.baseUrl,
          bearerToken: _config.bearerToken,
        );
      }
      _messages
        ..clear()
        ..add(_welcomeMessageItem());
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
    final text = (suggested ?? _messageController.text).trim();
    if (text.isEmpty || _isStreaming || _isLoadingHistory) return;

    final assistantId = _nextId();

    setState(() {
      _messageController.clear();
      _isStreaming = true;
      _actions = const {};
      _messages.add(
        ConversationMessage(id: _nextId(), text: text, isUser: true),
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

    final stream = _client.streamChat(
      message: text,
      sessionId: _sessionId,
      config: _config,
    );

    _activeStream = stream.listen(
      (event) {
        if (!mounted) return;
        _handleStreamEvent(assistantId, event);
      },
      onError: (Object error) {
        if (!mounted) return;
        _updateAssistant(
          assistantId,
          (msg) => msg.copyWith(
            text: msg.text.isEmpty ? 'حدث خطأ في الاتصال: $error' : msg.text,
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

  void _handleStreamEvent(String assistantId, AgentStreamEvent event) {
    switch (event) {
      case AgentSessionEvent(:final sessionId):
        if (sessionId.isNotEmpty) {
          _sessionId = sessionId;
        }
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
      case AgentDoneEvent(:final sessionId, :final reply, :final toolNames, :final actions):
        _actions = actions;
        if (sessionId.isNotEmpty) {
          _sessionId = sessionId;
        }
        _updateAssistant(
          assistantId,
          (msg) => msg.copyWith(
            text: reply.isNotEmpty ? reply : msg.text,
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
    final suggestions = _suggestionsForRole(_config.role);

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
            Text(
              _screenTitle(),
              style: const TextStyle(
                fontFamily: 'Cairo',
                fontWeight: FontWeight.w700,
                fontSize: 16,
              ),
            ),
            Text(
              _screenSubtitle(),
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
            onPressed: _isStreaming ? null : () => _startNewConversation(),
            icon: const Icon(Icons.add_comment_outlined),
          ),
          Container(
            margin: const EdgeInsetsDirectional.only(end: 12),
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
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
        ],
      ),
      body: Column(
        children: [
          if (widget.allowRoleSwitch)
            _RoleSwitcherBar(
              activeRole: _config.role,
              enabled: !_isStreaming,
              onSelect: _switchRole,
            ),
          if (_isLoadingHistory)
            const LinearProgressIndicator(
              minHeight: 2,
              color: ClinicTheme.primary,
            ),
          Expanded(
            child: ListView.builder(
              controller: _scrollController,
              padding: const EdgeInsets.all(16),
              itemCount: _messages.length + 1,
              itemBuilder: (context, index) {
                if (index < _messages.length) {
                  return StreamingMessageBubble(message: _messages[index]);
                }
                if (_messages.length > 2 || _isStreaming) {
                  return const SizedBox(height: 8);
                }
                return _SuggestionsSection(
                  suggestions: suggestions,
                  onTap: _sendMessage,
                );
              },
            ),
          ),
          if (!_isStreaming && !_isLoadingHistory &&
              (_config.role == AgentRole.patient || _actions.isNotEmpty))
            SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              padding: const EdgeInsets.symmetric(horizontal: 12),
              child: Row(
                children: [
                  for (final action in <String, String>{
                    ..._actions,
                    if (_config.role == AgentRole.patient) ...{
                      'حجوزاتي': 'حجوزاتي',
                      'حجز جديد': 'حجز جديد',
                      'متابعة الدور': 'متابعة الدور',
                      'إلغاء حجز': 'إلغاء حجز',
                    },
                  }.entries)
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 4),
                      child: ActionChip(
                        label: Text(action.key),
                        onPressed: () => _sendMessage(action.value),
                      ),
                    ),
                ],
              ),
            ),
          StreamingChatInput(
            controller: _messageController,
            isStreaming: _isStreaming,
            hintText: _config.role == AgentRole.patient
                ? 'اكتب سؤالك هنا...'
                : 'اسأل المساعد أو اطلب تنفيذ إجراء...',
            onSend: () => _sendMessage(),
            onStop: _stopStreaming,
          ),
        ],
      ),
    );
  }
}

class _RoleSwitcherBar extends StatelessWidget {
  const _RoleSwitcherBar({
    required this.activeRole,
    required this.enabled,
    required this.onSelect,
  });

  final AgentRole activeRole;
  final bool enabled;
  final ValueChanged<AgentRole> onSelect;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
      decoration: const BoxDecoration(
        color: ClinicTheme.surface,
        border: Border(bottom: BorderSide(color: ClinicTheme.border)),
      ),
      child: SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        child: Row(
          children: [
            const Text(
              'الدور:',
              style: TextStyle(
                fontSize: 12,
                color: ClinicTheme.muted,
                fontWeight: FontWeight.w600,
              ),
            ),
            const SizedBox(width: 8),
            ...AgentRole.values.map((role) {
              final selected = role == activeRole;
              return Padding(
                padding: const EdgeInsetsDirectional.only(end: 6),
                child: ChoiceChip(
                  label: Text(role.labelAr),
                  selected: selected,
                  onSelected: enabled ? (_) => onSelect(role) : null,
                  selectedColor: ClinicTheme.primaryContainer,
                  labelStyle: TextStyle(
                    fontSize: 12,
                    color: selected
                        ? ClinicTheme.onPrimaryContainer
                        : ClinicTheme.text,
                    fontWeight: selected ? FontWeight.w700 : FontWeight.w400,
                  ),
                  side: BorderSide(
                    color: selected ? ClinicTheme.primary : ClinicTheme.border,
                  ),
                  visualDensity: VisualDensity.compact,
                ),
              );
            }),
          ],
        ),
      ),
    );
  }
}

class StreamingMessageBubble extends StatelessWidget {
  const StreamingMessageBubble({super.key, required this.message});

  final ConversationMessage message;

  @override
  Widget build(BuildContext context) {
    final backgroundColor = message.isError
        ? ClinicTheme.errorContainer
        : message.isUser
            ? ClinicTheme.primaryContainer
            : ClinicTheme.surface;

    final borderColor = message.isError
        ? ClinicTheme.error
        : message.isUser
            ? ClinicTheme.primary
            : ClinicTheme.border;

    return Align(
      alignment: message.isUser
          ? AlignmentDirectional.centerStart
          : AlignmentDirectional.centerEnd,
      child: Container(
        constraints: const BoxConstraints(maxWidth: 320),
        margin: const EdgeInsets.only(bottom: 10),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
        decoration: BoxDecoration(
          color: backgroundColor,
          border: Border.all(color: borderColor),
          borderRadius: BorderRadius.circular(15),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            if (message.toolCalls.isNotEmpty) ...[
              Wrap(
                spacing: 6,
                runSpacing: 6,
                children: message.toolCalls
                    .map(
                      (tool) => Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 8,
                          vertical: 4,
                        ),
                        decoration: BoxDecoration(
                          color: const Color(0xFFF1F5F9),
                          borderRadius: BorderRadius.circular(20),
                          border: Border.all(color: ClinicTheme.border),
                        ),
                        child: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Icon(
                              message.isStreaming
                                  ? Icons.sync_rounded
                                  : Icons.check_circle_outline,
                              size: 13,
                              color: ClinicTheme.onPrimaryContainer,
                            ),
                            const SizedBox(width: 4),
                            Flexible(
                              child: Text(
                                toolLabelAr(tool),
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                  fontSize: 11,
                                  color: ClinicTheme.onPrimaryContainer,
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                    )
                    .toList(),
              ),
              const SizedBox(height: 8),
            ],
            if (message.text.isNotEmpty)
              message.isUser
                  ? SelectableText(
                      message.text,
                      style: TextStyle(
                        color: message.isError
                            ? ClinicTheme.error
                            : ClinicTheme.text,
                        fontSize: 13,
                        height: 1.55,
                      ),
                    )
                  : MarkdownMessageText(
                      data: message.text,
                      isStreaming: message.isStreaming,
                      baseStyle: TextStyle(
                        color: message.isError
                            ? ClinicTheme.error
                            : ClinicTheme.text,
                        fontSize: 13,
                        height: 1.55,
                      ),
                    ),
            if (message.isStreaming) ...[
              if (message.text.isNotEmpty) const SizedBox(height: 6),
              const Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  SizedBox(
                    width: 12,
                    height: 12,
                    child: CircularProgressIndicator(
                      strokeWidth: 2,
                      color: ClinicTheme.primary,
                    ),
                  ),
                  SizedBox(width: 6),
                  Text(
                    'جاري الكتابة...',
                    style: TextStyle(
                      fontSize: 11,
                      color: ClinicTheme.muted,
                    ),
                  ),
                ],
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class _SuggestionsSection extends StatelessWidget {
  const _SuggestionsSection({
    required this.suggestions,
    required this.onTap,
  });

  final List<String> suggestions;
  final ValueChanged<String> onTap;

  @override
  Widget build(BuildContext context) {
    if (suggestions.isEmpty) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(top: 10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text(
            'جرّب تسألني عن',
            style: TextStyle(
              fontFamily: 'Cairo',
              fontWeight: FontWeight.w700,
              fontSize: 13,
            ),
          ),
          const SizedBox(height: 8),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: suggestions
                .map(
                  (item) => OutlinedButton(
                    onPressed: () => onTap(item),
                    style: OutlinedButton.styleFrom(
                      foregroundColor: ClinicTheme.text,
                      backgroundColor: ClinicTheme.surface,
                      side: const BorderSide(color: ClinicTheme.border),
                      padding: const EdgeInsets.symmetric(
                        horizontal: 12,
                        vertical: 8,
                      ),
                      shape: const StadiumBorder(),
                    ),
                    child: Text(item, style: const TextStyle(fontSize: 12)),
                  ),
                )
                .toList(),
          ),
        ],
      ),
    );
  }
}

class StreamingChatInput extends StatelessWidget {
  const StreamingChatInput({
    super.key,
    required this.controller,
    required this.isStreaming,
    required this.hintText,
    required this.onSend,
    required this.onStop,
  });

  final TextEditingController controller;
  final bool isStreaming;
  final String hintText;
  final VoidCallback onSend;
  final VoidCallback onStop;

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      top: false,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
        decoration: const BoxDecoration(
          color: ClinicTheme.surface,
          border: Border(top: BorderSide(color: ClinicTheme.border)),
        ),
        child: Row(
          children: [
            Expanded(
              child: TextField(
                controller: controller,
                enabled: !isStreaming,
                textInputAction: TextInputAction.send,
                onSubmitted: (_) => onSend(),
                decoration: InputDecoration(
                  hintText: hintText,
                  hintStyle: const TextStyle(
                    color: ClinicTheme.muted,
                    fontSize: 13,
                  ),
                  filled: true,
                  fillColor: const Color(0xFFF8FAFC),
                  contentPadding: const EdgeInsets.symmetric(
                    horizontal: 12,
                    vertical: 10,
                  ),
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(10),
                    borderSide: const BorderSide(color: ClinicTheme.border),
                  ),
                  enabledBorder: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(10),
                    borderSide: const BorderSide(color: ClinicTheme.border),
                  ),
                ),
              ),
            ),
            const SizedBox(width: 8),
            IconButton.filled(
              onPressed: isStreaming ? onStop : onSend,
              tooltip: isStreaming ? 'إيقاف' : 'إرسال',
              style: IconButton.styleFrom(
                backgroundColor:
                    isStreaming ? ClinicTheme.error : ClinicTheme.primary,
                foregroundColor: Colors.white,
                fixedSize: const Size(42, 42),
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(10),
                ),
              ),
              icon: Icon(
                isStreaming ? Icons.stop_rounded : Icons.send,
                size: 19,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
