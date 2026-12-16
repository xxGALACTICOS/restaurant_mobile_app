import 'package:flutter/material.dart';

import '../theme/clinic_theme.dart';
import '../navigation/clinic_navigation.dart';

class ClinicAiAssistantScreen extends StatefulWidget {
  const ClinicAiAssistantScreen({super.key});

  @override
  State<ClinicAiAssistantScreen> createState() =>
      _ClinicAiAssistantScreenState();
}

class _ClinicAiAssistantScreenState extends State<ClinicAiAssistantScreen> {
  final TextEditingController _messageController = TextEditingController();
  final List<String> _messages = [
    'حلل إيرادات الشهر الحالي وليه وقت الانتظار زاد النهارده؟',
  ];
  String _actionState = '';
  bool _showActionCard = true;

  @override
  void dispose() {
    _messageController.dispose();
    super.dispose();
  }

  void _sendMessage() {
    final message = _messageController.text.trim();
    if (message.isEmpty) return;

    setState(() {
      _messages.add(message);
      _messageController.clear();
    });

    ScaffoldMessenger.of(context).showSnackBar(
      const SnackBar(
        content: Text(
          'تم عرض السؤال محليًا. الردود هنا تجريبية وليست متصلة بخدمة ذكاء اصطناعي.',
        ),
      ),
    );
  }

  void _confirmAction() {
    setState(() {
      _showActionCard = false;
      _actionState =
          'تم تأكيد الإجراء محليًا (تجريبي) — لم يتم إرسال أي إشعارات فعلية.';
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
        title: const Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'مساعد إدارة العيادة',
              style: TextStyle(
                fontFamily: 'Cairo',
                fontWeight: FontWeight.w700,
                fontSize: 16,
              ),
            ),
            Text(
              'تحليل مالي وإدارة الدور',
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
                ..._messages.map((message) => _UserMessage(text: message)),
                const SizedBox(height: 12),
                const _ProcessingStatus(),
                const SizedBox(height: 12),
                const _FinancialSummaryCard(),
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
                    children: [
                      _SuggestionChip(
                        text: 'أكثر أوقات العيادة ازدحاماً',
                        onTap: () {
                          _messageController.text =
                              'ما أكثر أوقات العيادة ازدحاماً؟';
                          _sendMessage();
                        },
                      ),
                      const SizedBox(width: 8),
                      _SuggestionChip(
                        text: 'قارن أرباح الشهر',
                        onTap: () {
                          _messageController.text =
                              'قارن أرباح الشهر الحالي بالشهر السابق';
                          _sendMessage();
                        },
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
          _ChatInput(controller: _messageController, onSend: _sendMessage),
        ],
      ),
    );
  }
}

class _UserMessage extends StatelessWidget {
  const _UserMessage({required this.text});

  final String text;

  @override
  Widget build(BuildContext context) {
    return Align(
      alignment: AlignmentDirectional.centerStart,
      child: Container(
        constraints: const BoxConstraints(maxWidth: 310),
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
        decoration: BoxDecoration(
          color: ClinicTheme.primaryContainer,
          border: Border.all(color: ClinicTheme.primary),
          borderRadius: const BorderRadiusDirectional.only(
            topStart: Radius.circular(16),
            topEnd: Radius.circular(4),
            bottomStart: Radius.circular(16),
            bottomEnd: Radius.circular(16),
          ),
        ),
        child: Text(
          text,
          style: const TextStyle(
            color: ClinicTheme.text,
            fontSize: 14,
            height: 1.5,
          ),
        ),
      ),
    );
  }
}

class _ProcessingStatus extends StatelessWidget {
  const _ProcessingStatus();

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      decoration: BoxDecoration(
        color: const Color(0xFFF1F5F9),
        border: Border.all(color: ClinicTheme.border),
        borderRadius: BorderRadius.circular(10),
      ),
      child: const Row(
        children: [
          Icon(
            Icons.analytics_outlined,
            color: ClinicTheme.onPrimaryContainer,
            size: 19,
          ),
          SizedBox(width: 8),
          Expanded(
            child: Text(
              'استرجاع المواعيد • تحليل السجلات المالية • فحص الدور الحالي',
              style: TextStyle(color: ClinicTheme.text, fontSize: 11),
            ),
          ),
        ],
      ),
    );
  }
}

class _FinancialSummaryCard extends StatelessWidget {
  const _FinancialSummaryCard();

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
          const Text(
            'ملخص أداء ديسمبر',
            style: TextStyle(
              fontFamily: 'Cairo',
              fontWeight: FontWeight.w700,
              fontSize: 16,
            ),
          ),
          const SizedBox(height: 12),
          Container(
            padding: const EdgeInsets.symmetric(vertical: 12, horizontal: 6),
            decoration: BoxDecoration(
              color: const Color(0xFFF8FAFC),
              borderRadius: BorderRadius.circular(10),
            ),
            child: const Row(
              children: [
                Expanded(
                  child: _FinancialValue(
                    title: 'الإيرادات',
                    value: '42,500',
                    color: ClinicTheme.success,
                  ),
                ),
                SizedBox(
                  height: 42,
                  child: VerticalDivider(
                    color: ClinicTheme.border,
                    thickness: 1,
                  ),
                ),
                Expanded(
                  child: _FinancialValue(
                    title: 'المصروفات',
                    value: '11,200',
                    color: ClinicTheme.error,
                  ),
                ),
                SizedBox(
                  height: 42,
                  child: VerticalDivider(
                    color: ClinicTheme.border,
                    thickness: 1,
                  ),
                ),
                Expanded(
                  child: _FinancialValue(
                    title: 'النمو',
                    value: '+18%',
                    color: ClinicTheme.onPrimaryContainer,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 12),
          const Text(
            'زاد وقت الانتظار اليوم إلى 25 دقيقة بسبب تأخر كشفين عن 20 دقيقة ووصول 3 حالات حجز مباشر في نفس الساعة.',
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

class _FinancialValue extends StatelessWidget {
  const _FinancialValue({
    required this.title,
    required this.value,
    required this.color,
  });

  final String title;
  final String value;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        Text(
          title,
          style: const TextStyle(color: ClinicTheme.muted, fontSize: 11),
        ),
        const SizedBox(height: 4),
        FittedBox(
          fit: BoxFit.scaleDown,
          child: Text(
            value,
            style: TextStyle(
              fontFamily: 'Cairo',
              color: color,
              fontWeight: FontWeight.w700,
              fontSize: 15,
            ),
          ),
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
                  hintText: 'اسأل المساعد عن العيادة...',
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
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(10),
                ),
                fixedSize: const Size(42, 42),
              ),
              icon: const Icon(Icons.send, size: 19),
            ),
          ],
        ),
      ),
    );
  }
}
