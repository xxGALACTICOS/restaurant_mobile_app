enum AgentRole {
  patient('patient', 'مريض'),
  doctor('doctor', 'طبيب'),
  clinic('clinic', 'العيادة'),
  nurse('nurse', 'تمريض');

  const AgentRole(this.apiValue, this.labelAr);

  final String apiValue;
  final String labelAr;

  static AgentRole? tryParse(String? raw) {
    final cleaned = raw?.trim().toLowerCase();
    if (cleaned == null || cleaned.isEmpty) return null;
    for (final role in AgentRole.values) {
      if (role.apiValue == cleaned) return role;
    }
    return null;
  }
}

class AgentConfig {
  const AgentConfig({
    this.baseUrl = defaultBaseUrl,
    this.role = AgentRole.patient,
    this.userId = defaultPatientUserId,
    this.clinicId,
    this.bearerToken,
  });

  /// Default points Android emulator (`10.0.2.2`) to the local FastAPI server.
  /// Override at build/run time with:
  /// `--dart-define=AGENT_API_URL=http://<your-lan-ip>:8000`
  static const String defaultBaseUrl = String.fromEnvironment(
    'AGENT_API_URL',
    defaultValue: 'http://10.0.2.2:8000',
  );

  /// Default Supabase dev user IDs (overridable via `--dart-define`, route
  /// query params, or a Supabase Bearer JWT).
  static const String defaultPatientUserId = String.fromEnvironment(
    'AGENT_PATIENT_USER_ID',
    defaultValue: '7091ab35-5424-4691-ba24-990469d91c30',
  );

  static const String defaultDoctorUserId = String.fromEnvironment(
    'AGENT_DOCTOR_USER_ID',
    defaultValue: '8a445774-4ec3-4ce2-9819-5ba5a1f0dbb2',
  );

  static const int defaultClinicId = int.fromEnvironment(
    'AGENT_CLINIC_ID',
    defaultValue: 1,
  );

  static const String defaultBearerToken = String.fromEnvironment(
    'AGENT_BEARER_TOKEN',
    defaultValue: '',
  );

  final String baseUrl;
  final AgentRole role;
  final String userId;
  final int? clinicId;
  final String? bearerToken;

  factory AgentConfig.forRole(
    AgentRole role, {
    String? baseUrl,
    String? userId,
    int? clinicId,
    String? bearerToken,
  }) {
    final resolvedToken = (bearerToken ?? defaultBearerToken).trim();
    final isPatient = role == AgentRole.patient;
    return AgentConfig(
      baseUrl: baseUrl ?? defaultBaseUrl,
      role: role,
      userId:
          userId ?? (isPatient ? defaultPatientUserId : defaultDoctorUserId),
      clinicId: isPatient ? null : (clinicId ?? defaultClinicId),
      bearerToken: resolvedToken.isEmpty ? null : resolvedToken,
    );
  }

  /// Build config from an incoming Flutter route URI such as:
  /// `/patient-ai-assistant?userId=<uuid>&token=<jwt>&baseUrl=http://...`
  /// or `/ai-assistant?role=doctor&userId=<uuid>&clinicId=1&token=<jwt>`.
  factory AgentConfig.fromRouteUri(
    Uri uri, {
    required AgentRole defaultRole,
  }) {
    final params = uri.queryParameters;
    final parsedRole = AgentRole.tryParse(params['role']) ?? defaultRole;
    final parsedClinicId = int.tryParse((params['clinicId'] ?? '').trim());
    final rawUserId = (params['userId'] ?? '').trim();
    final rawToken = (params['token'] ?? '').trim();
    final rawBaseUrl = (params['baseUrl'] ?? '').trim();

    return AgentConfig.forRole(
      parsedRole,
      baseUrl: rawBaseUrl.isNotEmpty ? rawBaseUrl : null,
      userId: rawUserId.isNotEmpty ? rawUserId : null,
      clinicId: parsedClinicId,
      bearerToken: rawToken.isNotEmpty ? rawToken : null,
    );
  }

  Map<String, String> buildHeaders({String accept = 'text/event-stream'}) {
    final headers = <String, String>{
      'Content-Type': 'application/json; charset=utf-8',
      'Accept': accept,
    };

    final token = bearerToken?.trim();
    if (token != null && token.isNotEmpty) {
      headers['Authorization'] = 'Bearer $token';
      if (role != AgentRole.patient) {
        headers['X-Agent-Role'] = role.apiValue;
      }
    } else {
      headers['X-Dev-User-Id'] = userId;
      headers['X-Dev-Role'] = role.apiValue;
      if (clinicId != null && clinicId! > 0) {
        headers['X-Dev-Clinic-Id'] = '${clinicId!}';
      }
    }

    return headers;
  }

  AgentConfig copyWith({
    String? baseUrl,
    AgentRole? role,
    String? userId,
    int? clinicId,
    bool clearClinicId = false,
    String? bearerToken,
  }) {
    return AgentConfig(
      baseUrl: baseUrl ?? this.baseUrl,
      role: role ?? this.role,
      userId: userId ?? this.userId,
      clinicId: clearClinicId ? null : (clinicId ?? this.clinicId),
      bearerToken: bearerToken ?? this.bearerToken,
    );
  }
}
