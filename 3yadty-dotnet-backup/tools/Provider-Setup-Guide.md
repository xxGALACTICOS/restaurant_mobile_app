# ClinicCare Backend Provider Setup

All settings below are server-side secrets. Do not put them in Client code, appsettings.json, source control, or mobile builds.

## AI Assistant

Set these server configuration keys:

- `Ai:BaseUrl`: OpenAI-compatible API base URL (the service appends `/chat/completions`).
- `Ai:ApiKey`: provider API key.
- `Ai:Model`: model identifier supported by the provider.

Environment variable names:
- `Ai__BaseUrl`
- `Ai__ApiKey`
- `Ai__Model`

The API returns HTTP 503 with `ai_not_configured` until all three are set. The assistant is constrained to general health education and emergency escalation; it must not diagnose or prescribe.

## Payments and subscriptions

The backend now uses a provider-neutral checkout contract. Configure:

- `Payments:Provider`: provider slug used in the webhook URL.
- `Payments:CheckoutEndpoint`: HTTPS endpoint that creates a hosted checkout session.
- `Payments:ApiKey`: server-side bearer credential.
- `Payments:WebhookSecret`: secret used for HMAC-SHA256 verification.

Environment variable names:
- `Payments__Provider`
- `Payments__CheckoutEndpoint`
- `Payments__ApiKey`
- `Payments__WebhookSecret`

The checkout endpoint receives JSON with `reference`, `amount`, `currency`, `description`, `success_url`, `cancel_url`, and `metadata` (including `payment_id`, `subscription_id`, and `clinic_id`). It must return JSON containing `checkout_url` (HTTPS) and `session_id`.

Configure the provider webhook to call:

`POST /api/payments/webhook/{provider}`

Send the exact raw JSON body and header `X-Webhook-Signature: sha256={lowercase-hex-hmac}`. The HMAC is SHA-256 over the raw UTF-8 body using `Payments:WebhookSecret`. The JSON must contain `payment_id`, `provider_transaction_id`, `status`, `amount`, and `currency`. Successful statuses are `paid`, `succeeded`, `success`, or `completed`; failure statuses are `failed`, `cancelled`, `canceled`, or `declined`.

Only a valid signed success webhook activates a clinic subscription. The legacy `POST /api/subscriptions/clinic/subscribe` route now returns HTTP 409 to prevent creating unpaid subscriptions; use `POST /api/payments/checkout`.

This is a documented adapter contract, not a claim that a merchant account or provider-specific checkout is already configured. A provider that cannot meet this contract needs a provider-specific adapter.

## Push notifications (Firebase Cloud Messaging)

The backend supports FCM HTTP v1. Set the full Firebase service-account JSON as a server secret:

- `Push:FirebaseServiceAccountJson`
- Environment variable: `Push__FirebaseServiceAccountJson`

Enable Firebase Cloud Messaging API for the project and grant the service account permission to send FCM messages. For iOS, configure APNs credentials in the Firebase project. The server obtains and caches OAuth access tokens, sends to registered active device tokens, and deactivates tokens that FCM reports as unregistered.

Authenticated device endpoints:
- `POST /api/notifications/devices` with `{ "token": "...", "platform": "Android" }` or `iOS`.
- `DELETE /api/notifications/devices/{deviceId}`.

The API never returns stored device tokens in responses. In-app notifications continue to work when Firebase credentials are absent; push delivery is skipped.

## Maps and discovery

The backend already accepts clinic coordinates and supports distance/radius filtering through:
- `PUT /api/clinics/me/location`
- `GET /api/discovery/clinics?latitude=...&longitude=...&radiusKm=...`

The server does not need a map-tile key to calculate distance or filter clinics. A map tile/geocoding provider is a separate provider choice; no map vendor or secret has been assumed.

## Clinic images

The `clinic-images` Supabase Storage bucket and ownership policies are deployed. The API validates the public image URL and ensures it belongs to the authenticated doctor's own folder:
- `PUT /api/clinics/me/image`

The mobile client must upload bytes directly to Supabase Storage using the signed-in user's session before calling the API. No service-role key is required in the client.

## Finance ledger

Actual collections and refunds are recorded as immutable ledger entries:
- `POST /api/clinic-finance/revenue`
- `GET /api/clinic-finance/revenue`
- `GET /api/clinic-finance/summary`

Use `Type = Collection` for money received and `Type = Refund` for money returned. Supported methods: `Cash`, `Card`, `BankTransfer`, `Wallet`, `Other`. Refunds must reference an appointment and cannot exceed the net amount collected for it. The dashboard and finance summaries now use this ledger rather than assuming every completed appointment was paid.

## Secret storage

For local development, use .NET User Secrets or process environment variables. For deployment, use the hosting platform's secret manager. Never commit API keys, service-account JSON, webhook secrets, database passwords, or Supabase service-role keys.
