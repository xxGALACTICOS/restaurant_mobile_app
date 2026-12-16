import 'package:flutter/material.dart';

import 'screens/analytics_screen.dart';
import 'screens/clinic_ai_assistant_screen.dart';
import 'screens/patient_ai_assistant_screen.dart';
import 'theme/clinic_theme.dart';

void main() {
  runApp(const ClinicFlutterApp());
}

class ClinicFlutterApp extends StatelessWidget {
  const ClinicFlutterApp({super.key});

  Widget _screenForRoute(String routeName) {
    if (routeName == '/ai-assistant') {
      return const ClinicAiAssistantScreen();
    }
    if (routeName == '/patient-ai-assistant') {
      return const PatientAiAssistantScreen();
    }
    return const AnalyticsScreen();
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
        final routeName = initialRoute == '/ai-assistant'
            ? '/ai-assistant'
            : initialRoute == '/patient-ai-assistant'
                ? '/patient-ai-assistant'
                : '/analytics';

        return [
          MaterialPageRoute<void>(
            settings: RouteSettings(name: routeName),
            builder: (_) => _screenForRoute(routeName),
          ),
        ];
      },
      onGenerateRoute: (settings) {
        switch (settings.name) {
          case '/ai-assistant':
            return MaterialPageRoute<void>(
              builder: (_) => const ClinicAiAssistantScreen(),
            );
          case '/patient-ai-assistant':
            return MaterialPageRoute<void>(
              builder: (_) => const PatientAiAssistantScreen(),
            );
          case '/analytics':
          case '/':
          default:
            return MaterialPageRoute<void>(
              builder: (_) => const AnalyticsScreen(),
            );
        }
      },
    );
  }
}
