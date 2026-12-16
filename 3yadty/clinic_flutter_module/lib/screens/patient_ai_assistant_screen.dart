import 'package:flutter/material.dart';

import '../navigation/clinic_navigation.dart';
import '../theme/clinic_theme.dart';

class PatientAiAssistantScreen extends StatefulWidget {
  const PatientAiAssistantScreen({super.key});

  @override
  State<PatientAiAssistantScreen> createState() =>
      _PatientAiAssistantScreenState();
}

class _PatientAiAssistantScreenState extends State<PatientAiAssistantScreen> {
  final TextEditingController _messageController = TextEditingController();

  final List<_ChatMessage> _messages = [
    const _ChatMessage(
      text:
          'أهلاً بيك! أنا مساعدك الصحي في عيادتي. أقدر أساعدك تلاقي عيادة، تجهز حجز، أو تتابع دورك ومواعيدك.',
      isUser: false,
    ),
  ];

  String _actionMessage = '';

  @override
  void dispose() {
    _messageController.dispose();
    super.dispose();
  }

  void _sendMessage([String? suggestedMessage]) {
    final message = (suggestedMessage ?? _messageController.text).trim();
    if (message.isEmpty) return;

    final reply = _getMockReply(message);

    setState(() {
      _messages.add(_ChatMessage(text: message, isUser: true));
      _messages.add(_ChatMessage(text: reply, isUser: false));
      _messageController.clear();
      _actionMessage = '';
    });
  }

  String _getMockReply(String message) {
    if (message.contains('حجز') || message.contains('احجز')) {
      return 'أكيد. أقدر أساعدك تجهز حجز جديد. اختار التخصص والوقت المناسب من شاشة البحث عن العيادات، وبعدها راجع تفاصيل الحجز قبل التأكيد.';
    }
    if (message.contains('دور') || message.contains('انتظار')) {
      return 'تقدر تتابع دورك من قسم «حجوزاتي». هتلاقي رقم الدور ووقت الانتظار المتوقع لو عندك حجز قادم.';
    }
    if (message.contains('عيادة') || message.contains('دكتور') || message.contains('قريب')) {
      return 'ممكن نبدأ بالبحث عن العيادات حسب التخصص والمنطقة. راجع بيانات العيادة ومواعيدها قبل ما تختار.';
    }
    if (message.contains('موعد') || message.contains('مواعيدي')) {
      return 'مواعيدك موجودة في قسم «حجوزاتي». تقدر تراجع المواعيد القادمة والسابقة وتفاصيل كل حجز.';
    }
    return 'أنا هنا لمساعدتك في استخدام تطبيق عيادتي: البحث عن العيادات، تجهيز الحجوزات، ومتابعة الدور والمواعيد. جرّب أحد الاقتراحات الموجودة بالأسفل.';
  }

  void _runDemoAction(String action) {
    setState(() {
      _actionMessage = action;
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
          Expanded(
            child: ListView(
              padding: const EdgeInsets.all(16),
              children: [
                const _AgentWelcomeCard(),
                const SizedBox(height: 14),
                ..._messages.map((message) => _MessageBubble(message: message)),
                if (_actionMessage.isNotEmpty) ...[
                  const SizedBox(height: 12),
                  Container(
                    padding: const EdgeInsets.all(12),
                    decoration: BoxDecoration(
                      color: ClinicTheme.successContainer,
                      borderRadius: BorderRadius.circular(12),
                    ),
                    child: Text(
                      _actionMessage,
                      style: const TextStyle(
                        color: ClinicTheme.success,
                        fontSize: 13,
                      ),
                    ),
                  ),
                ],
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
                      text: 'ابحث عن عيادة قريبة',
                      onTap: () => _sendMessage('عايز ألاقي عيادة قريبة مني'),
                    ),
                    _SuggestionButton(
                      text: 'عايز أحجز موعد',
                      onTap: () => _sendMessage('عايز أحجز موعد'),
                    ),
                    _SuggestionButton(
                      text: 'أتابع دوري إزاي؟',
                      onTap: () => _sendMessage('أتابع دوري الحالي إزاي؟'),
                    ),
                    _SuggestionButton(
                      text: 'راجع مواعيدي',
                      onTap: () => _sendMessage('عايز أراجع مواعيدي'),
                    ),
                  ],
                ),
                const SizedBox(height: 16),
                _QuickActionsCard(onAction: _runDemoAction),
                const SizedBox(height: 12),
                const Text(
                  'المساعد تجريبي لمساعدتك في خدمات التطبيق، ولا يقدم تشخيصًا طبيًا أو بديلًا عن استشارة الطبيب.',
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
          _ChatInput(
            controller: _messageController,
            onSend: () => _sendMessage(),
          ),
        ],
      ),
    );
  }
}

class _ChatMessage {
  const _ChatMessage({required this.text, required this.isUser});

  final String text;
  final bool isUser;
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
              'خلّي خطوات رحلتك الصحية أسهل. اسألني أو اختار إجراء من الاقتراحات.',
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

class _MessageBubble extends StatelessWidget {
  const _MessageBubble({required this.message});

  final _ChatMessage message;

  @override
  Widget build(BuildContext context) {
    return Align(
      alignment: message.isUser
          ? AlignmentDirectional.centerStart
          : AlignmentDirectional.centerEnd,
      child: Container(
        constraints: const BoxConstraints(maxWidth: 310),
        margin: const EdgeInsets.only(bottom: 10),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
        decoration: BoxDecoration(
          color: message.isUser
              ? ClinicTheme.primaryContainer
              : ClinicTheme.surface,
          border: Border.all(
            color: message.isUser ? ClinicTheme.primary : ClinicTheme.border,
          ),
          borderRadius: BorderRadius.circular(15),
        ),
        child: Text(
          message.text,
          style: const TextStyle(
            color: ClinicTheme.text,
            fontSize: 13,
            height: 1.55,
          ),
        ),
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
  const _QuickActionsCard({required this.onAction});

  final ValueChanged<String> onAction;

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
            subtitle: 'جهّز بحثًا تجريبيًا حسب التخصص والمنطقة',
            onTap: () => onAction(
              'تم تجهيز بحث تجريبي عن العيادات. يمكنك مراجعة التخصص والمنطقة في شاشة البحث.',
            ),
          ),
          const Divider(color: ClinicTheme.border),
          _ActionRow(
            icon: Icons.calendar_month_outlined,
            title: 'تجهيز حجز جديد',
            subtitle: 'راجع خطوات الحجز قبل التأكيد',
            onTap: () => onAction(
              'تم تجهيز خطوات حجز تجريبية. لم يتم إنشاء حجز فعلي.',
            ),
          ),
          const Divider(color: ClinicTheme.border),
          _ActionRow(
            icon: Icons.confirmation_number_outlined,
            title: 'متابعة الدور',
            subtitle: 'اعرف أين تجد رقم دورك ووقت الانتظار',
            onTap: () => onAction(
              'افتح قسم «حجوزاتي» ثم اختار «تتبع الدور» لمتابعة حجزك.',
            ),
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

class _ChatInput extends StatelessWidget {
  const _ChatInput({required this.controller, required this.onSend});

  final TextEditingController controller;
  final VoidCallback onSend;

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
                textInputAction: TextInputAction.send,
                onSubmitted: (_) => onSend(),
                decoration: InputDecoration(
                  hintText: 'اكتب سؤالك هنا...',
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
              onPressed: onSend,
              tooltip: 'إرسال',
              style: IconButton.styleFrom(
                backgroundColor: ClinicTheme.primary,
                foregroundColor: Colors.white,
                fixedSize: const Size(42, 42),
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(10),
                ),
              ),
              icon: const Icon(Icons.send, size: 19),
            ),
          ],
        ),
      ),
    );
  }
}
