import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../theme/clinic_theme.dart';
import '../navigation/clinic_navigation.dart';

class AnalyticsScreen extends StatefulWidget {
  const AnalyticsScreen({super.key});

  @override
  State<AnalyticsScreen> createState() => _AnalyticsScreenState();
}

class _AnalyticsScreenState extends State<AnalyticsScreen> {
  static const MethodChannel _channel = MethodChannel(
    '3yadty/clinic_analytics',
  );
  Map<String, dynamic>? _analytics;
  bool _loading = true;
  String? _error;

  @override
  void initState() {
    super.initState();
    _loadAnalytics();
  }

  Future<void> _loadAnalytics() async {
    try {
      final result = await _channel.invokeMapMethod<String, dynamic>(
        'loadAnalytics',
      );
      if (!mounted) return;
      setState(() {
        _analytics = result;
        _loading = false;
        _error = null;
      });
    } on PlatformException catch (error) {
      if (!mounted) return;
      setState(() {
        _loading = false;
        _error = error.message ?? 'تعذر تحميل التحليلات من قاعدة البيانات.';
      });
    } on MissingPluginException {
      if (!mounted) return;
      setState(() {
        _loading = false;
        _error = 'خدمة التحليلات غير متاحة في هذا الإصدار.';
      });
    }
  }

  String _count(String key) {
    final value = _analytics?[key];
    return value is num ? value.toInt().toString() : '—';
  }

  String _money(dynamic value) {
    if (value is! num) return '—';
    final rounded = value.round().toString();
    final grouped = rounded.replaceAllMapped(
      RegExp(r'\B(?=(\d{3})+(?!\d))'),
      (match) => ',',
    );
    return grouped + ' ج.م';
  }

  String _percent(dynamic value) {
    if (value is! num) return 'لا توجد مقارنة سابقة';
    final sign = value > 0 ? '+' : '';
    return sign + value.toStringAsFixed(0) + '% عن الفترة السابقة';
  }

  String _minutes(dynamic value) {
    if (value is! num) return '—';
    return value.toStringAsFixed(0) + ' د';
  }

  @override
  Widget build(BuildContext context) {
    final data = _analytics ?? const <String, dynamic>{};
    final total = _count('totalAppointments');
    final completed = _count('completedAppointments');
    final cancelRate = data['cancellationRate'];
    final cancelNote = cancelRate is num
        ? 'نسبة الإلغاء: ' + cancelRate.toStringAsFixed(1) + '%'
        : 'لا توجد بيانات كافية';
    final averageWait = _minutes(data['averageWaitingMinutes']);
    final averageVisit = data['averageVisitMinutes'] is num
        ? 'مدة الكشف: ' + _minutes(data['averageVisitMinutes'])
        : 'مدة الكشف الفعلية غير مسجلة';
    final hourly =
        (data['hourlyBookings'] as List<dynamic>?)
            ?.map((value) => value is num ? value.toInt() : 0)
            .toList() ??
        const <int>[];
    final hourlyLabels =
        (data['hourlyLabels'] as List<dynamic>?)
            ?.map((value) => value.toString())
            .toList() ??
        const <String>[];

    Color growthColor(dynamic value) {
      if (value is! num) return ClinicTheme.muted;
      if (value < 0) return ClinicTheme.error;
      return ClinicTheme.success;
    }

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
            Row(
              children: [
                Expanded(
                  child: _MetricCard(
                    title: 'إجمالي المواعيد',
                    value: _loading ? '—' : total,
                    note: _loading
                        ? 'جارٍ تحميل البيانات'
                        : _percent(data['appointmentGrowthPercent']),
                    noteColor: growthColor(data['appointmentGrowthPercent']),
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: _MetricCard(
                    title: 'الكشوفات المكتملة',
                    value: _loading ? '—' : completed,
                    note: _loading ? 'جارٍ تحميل البيانات' : cancelNote,
                    valueColor: ClinicTheme.onPrimaryContainer,
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            Row(
              children: [
                Expanded(
                  child: _MetricCard(
                    title: 'متوسط الانتظار',
                    value: _loading ? '—' : averageWait,
                    note: _loading ? 'جارٍ تحميل البيانات' : averageVisit,
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: _MetricCard(
                    title: 'صافي الربح',
                    value: _loading ? '—' : _money(data['netProfit']),
                    note: _loading
                        ? 'جارٍ تحميل البيانات'
                        : _percent(data['netProfitGrowthPercent']),
                    valueColor: ClinicTheme.success,
                    noteColor: growthColor(data['netProfitGrowthPercent']),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 16),
            _PeakHoursCard(
              counts: hourly,
              labels: hourlyLabels,
              peakLabel: data['peakHoursLabel']?.toString() ?? 'لا توجد بيانات',
            ),
            const SizedBox(height: 16),
            _AiInsightCard(
              message: _loading
                  ? 'جارٍ تحليل بيانات المواعيد والمعاملات...'
                  : _error ??
                        data['operationalInsight']?.toString() ??
                        'لا توجد بيانات كافية لاستخلاص مؤشرات تشغيلية.',
            ),
            if (_error != null) ...[
              const SizedBox(height: 8),
              Text(
                _error!,
                textAlign: TextAlign.center,
                style: const TextStyle(color: ClinicTheme.muted, fontSize: 11),
              ),
            ],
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
  const _PeakHoursCard({
    required this.counts,
    required this.peakLabel,
    this.labels = const [],
  });

  final List<int> counts;
  final String peakLabel;
  final List<String> labels;

  static const List<String> _defaultHours = ['2م', '3م', '4م', '5م', '6م', '7م'];

  @override
  Widget build(BuildContext context) {
    final hourLabels = labels.length == 6 ? labels : _defaultHours;
    final values = List<int>.generate(
      hourLabels.length,
      (index) => index < counts.length ? counts[index] : 0,
    );
    final maximum = values.fold<int>(
      0,
      (previous, value) => value > previous ? value : previous,
    );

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
                child: Text(
                  peakLabel,
                  style: const TextStyle(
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
              children: List.generate(values.length, (index) {
                final isPeak = maximum > 0 && values[index] == maximum;
                final level = maximum == 0
                    ? 0.04
                    : (values[index] / maximum).clamp(0.04, 1.0);
                return Expanded(
                  child: Column(
                    mainAxisAlignment: MainAxisAlignment.end,
                    children: [
                      Expanded(
                        child: Align(
                          alignment: Alignment.bottomCenter,
                          child: FractionallySizedBox(
                            heightFactor: level,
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
                        hourLabels[index],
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
  const _AiInsightCard({required this.message});

  final String message;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: ClinicTheme.primaryContainer,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: ClinicTheme.primary),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const Row(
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
          const SizedBox(height: 8),
          Text(
            message,
            style: const TextStyle(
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
