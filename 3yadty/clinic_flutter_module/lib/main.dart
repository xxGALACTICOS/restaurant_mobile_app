import 'package:flutter/material.dart';

import 'screens/agent_conversation_screen.dart';
import 'screens/analytics_screen.dart';
import 'screens/clinic_ai_assistant_screen.dart';
import 'screens/patient_ai_assistant_screen.dart';
import 'services/agent_config.dart';
import 'theme/clinic_theme.dart';

void main() {
  runApp(const ClinicFlutterApp());
}

class ClinicFlutterApp extends StatelessWidget {
  const ClinicFlutterApp({super.key});

  Uri _parseRouteUri(String? rawRoute) {
    final value = (rawRoute ?? '/analytics').trim();
    if (value.isEmpty) return Uri(path: '/analytics');
    return Uri.tryParse(value) ?? Uri(path: '/analytics');
  }

  Widget _screenForUri(Uri uri, [Object? arguments]) {
    switch (uri.path) {
      case '/conversation':
        final config = arguments is AgentConfig
            ? arguments
            : AgentConfig.fromRouteUri(uri, defaultRole: AgentRole.patient);
        return AgentConversationScreen(initialConfig: config);
      case '/ai-assistant':
        final config = arguments is AgentConfig
            ? arguments
            : AgentConfig.fromRouteUri(uri, defaultRole: AgentRole.clinic);
        return ClinicAiAssistantScreen(config: config);
      case '/patient-ai-assistant':
        final config = arguments is AgentConfig
            ? arguments
            : AgentConfig.fromRouteUri(uri, defaultRole: AgentRole.patient);
        return PatientAiAssistantScreen(config: config);
      case '/analytics':
      case '/':
      default:
        return const AnalyticsScreen();
    }
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: '3yadty',
      debugShowCheckedModeBanner: false,
      theme: ClinicTheme.data,
      builder: (context, child) {
        return Directionality(
          textDirection: TextDirection.rtl,
          child: child ?? const SizedBox(),
        );
      },
      onGenerateInitialRoutes: (initialRoute) {
        final uri = _parseRouteUri(initialRoute);
        final normalizedPath = const {
              '/conversation',
              '/ai-assistant',
              '/patient-ai-assistant',
              '/analytics',
            }.contains(uri.path)
            ? uri.path
            : '/analytics';
        final normalizedUri = uri.replace(path: normalizedPath);

        return [
          MaterialPageRoute<void>(
            settings: RouteSettings(name: normalizedUri.toString()),
            builder: (_) => _screenForUri(normalizedUri),
          ),
        ];
      },
      onGenerateRoute: (settings) {
        final uri = _parseRouteUri(settings.name);
        return MaterialPageRoute<void>(
          settings: settings,
          builder: (_) => _screenForUri(uri, settings.arguments),
        );
      },
    );
  }
}
