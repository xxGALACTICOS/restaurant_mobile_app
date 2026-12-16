import 'package:flutter/material.dart';

import '../theme/clinic_theme.dart';
import '../navigation/clinic_navigation.dart';

class AnalyticsScreen extends StatelessWidget {
  const AnalyticsScreen({super.key});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        leading: IconButton(
          tooltip: 'رجوع',
          onPressed: () => closeClinicFlutterScreen(context),
          icon: const Icon(Icons.arrow_forward),
        ),
        title: const Text(
          'التحليلات والتقارير',
          style: TextStyle(
            fontFamily: 'Cairo',
            fontWeight: FontWeight.w700,
            fontSize: 16,
          ),
        ),
        actions: [
          Container(
            margin: const EdgeInsetsDirectional.only(end: 16),
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
            decoration: BoxDecoration(
              color: ClinicTheme.primaryContainer,
              borderRadius: BorderRadius.circular(8),
            ),
            child: const Text(
              'آخر 30 يوم',
              style: TextStyle(
                color: ClinicTheme.onPrimaryContainer,
                fontSize: 12,
              ),
            ),
          ),
        ],
      ),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const Row(
              children: [
                Expanded(
                  child: _MetricCard(
                    title: 'إجمالي المواعيد',
                    value: '342',
                    note: '+12% عن الشهر السابق',
                    noteColor: ClinicTheme.success,
                  ),
                ),
                SizedBox(width: 8),
                Expanded(
                  child: _MetricCard(
                    title: 'الكشوفات المكتملة',
                    value: '310',
                    note: 'نسبة الإلغاء: 6%',
                    valueColor: ClinicTheme.onPrimaryContainer,
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            const Row(
              children: [
                Expanded(
                  child: _MetricCard(
                    title: 'متوسط الانتظار',
                    value: '21 د',
                    note: 'مدة الكشف: 14 د',
                  ),
                ),
                SizedBox(width: 8),
                Expanded(
                  child: _MetricCard(
                    title: 'صافي الربح',
                    value: '31,300 ج.م',
                    note: 'نمو الإيرادات: +18%',
                    valueColor: ClinicTheme.success,
                    noteColor: ClinicTheme.success,
                  ),
                ),
              ],
            ),
            const SizedBox(height: 16),
            const _PeakHoursCard(),
            const SizedBox(height: 16),
            const _AiInsightCard(),
            const SizedBox(height: 16),
          ],
        ),
      ),
    );
  }
}

class _MetricCard extends StatelessWidget {
  const _MetricCard({
    required this.title,
    required this.value,
    required this.note,
    this.valueColor = ClinicTheme.text,
    this.noteColor = ClinicTheme.muted,
  });

  final String title;
  final String value;
  final String note;
  final Color valueColor;
  final Color noteColor;

  @override
  Widget build(BuildContext context) {
    return Container(
      constraints: const BoxConstraints(minHeight: 112),
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: ClinicTheme.surface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: ClinicTheme.border),
        boxShadow: const [
          BoxShadow(
            color: Color(0x080F172A),
            blurRadius: 4,
            offset: Offset(0, 2),
          ),
        ],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          Text(
            title,
            style: const TextStyle(color: ClinicTheme.muted, fontSize: 12),
          ),
          const SizedBox(height: 6),
          FittedBox(
            fit: BoxFit.scaleDown,
            alignment: AlignmentDirectional.centerStart,
            child: Text(
              value,
              style: TextStyle(
                color: valueColor,
                fontFamily: 'Cairo',
                fontSize: 20,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
          const SizedBox(height: 4),
          Text(note, style: TextStyle(color: noteColor, fontSize: 11)),
        ],
      ),
    );
  }
}

class _PeakHoursCard extends StatelessWidget {
  const _PeakHoursCard();

  static const List<double> _levels = [0.35, 0.60, 0.95, 1.0, 0.75, 0.45];
  static const List<String> _hours = ['2م', '3م', '4م', '5م', '6م', '7م'];

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: ClinicTheme.surface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: ClinicTheme.border),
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
          Row(
            children: [
              const Expanded(
                child: Text(
                  'ذروة ساعات العمل',
                  style: TextStyle(
                    fontFamily: 'Cairo',
                    fontWeight: FontWeight.w700,
                    fontSize: 16,
                  ),
                ),
              ),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 5),
                decoration: BoxDecoration(
                  color: ClinicTheme.primaryContainer,
                  borderRadius: BorderRadius.circular(8),
                ),
                child: const Text(
                  '04:00 م – 07:00 م',
                  style: TextStyle(
                    color: ClinicTheme.onPrimaryContainer,
                    fontSize: 11,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 18),
          SizedBox(
            height: 112,
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.end,
              children: List.generate(_levels.length, (index) {
                final isPeak = index == 2 || index == 3;
                return Expanded(
                  child: Column(
                    mainAxisAlignment: MainAxisAlignment.end,
                    children: [
                      Expanded(
                        child: Align(
                          alignment: Alignment.bottomCenter,
                          child: FractionallySizedBox(
                            heightFactor: _levels[index],
                            child: Container(
                              width: 25,
                              decoration: BoxDecoration(
                                color: isPeak
                                    ? ClinicTheme.primary
                                    : ClinicTheme.primaryContainer,
                                borderRadius: const BorderRadius.vertical(
                                  top: Radius.circular(5),
                                ),
                              ),
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(height: 6),
                      Text(
                        _hours[index],
                        style: TextStyle(
                          color: isPeak
                              ? ClinicTheme.onPrimaryContainer
                              : ClinicTheme.muted,
                          fontSize: 11,
                        ),
                      ),
                    ],
                  ),
                );
              }),
            ),
          ),
        ],
      ),
    );
  }
}

class _AiInsightCard extends StatelessWidget {
  const _AiInsightCard();

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: ClinicTheme.primaryContainer,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: ClinicTheme.primary),
      ),
      child: const Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Icon(
                Icons.auto_awesome,
                color: ClinicTheme.onPrimaryContainer,
                size: 21,
              ),
              SizedBox(width: 8),
              Expanded(
                child: Text(
                  'رؤى الذكاء الاصطناعي التشغيلية',
                  style: TextStyle(
                    fontFamily: 'Cairo',
                    fontWeight: FontWeight.w700,
                    fontSize: 15,
                  ),
                ),
              ),
            ],
          ),
          SizedBox(height: 8),
          Text(
            'يزداد وقت الانتظار بنسبة 35% يوم الثلاثاء بين 4 و6 مساءً. تقليل الفاصل بين المواعيد إلى 12 دقيقة قد يقلص الانتظار بـ 10 دقائق.',
            style: TextStyle(
              color: ClinicTheme.onPrimaryContainer,
              fontSize: 13,
              height: 1.6,
            ),
          ),
        ],
      ),
    );
  }
}
