# Backend external integrations and release checklist

This project keeps all external credentials in ASP.NET Core User Secrets. Never put Supabase service-role keys, AI provider keys, Firebase service-account JSON, payment API keys, or webhook secrets in the mobile client or source control.

## Local secrets

Run from the server folder. Replace placeholders locally; do not send the values in chat.

```powershell
dotnet user-secrets set "Ai:BaseUrl" "https://api.openai.com/v1" --project .\ClinicPlatform.API\ClinicPlatform.API.csproj
dotnet user-secrets set "Ai:ApiKey" "<AI_PROVIDER_API_KEY>" --project .\ClinicPlatform.API\ClinicPlatform.API.csproj
dotnet user-secrets set "Ai:Model" "<SUPPORTED_MODEL_NAME>" --project .\ClinicPlatform.API\ClinicPlatform.API.csproj

# Store the Firebase service-account JSON as one User Secret.
dotnet user-secrets set "Push:FirebaseServiceAccountJson" (Get-Content "<PATH_TO_FIREBASE_SERVICE_ACCOUNT.json>" -Raw) --project .\ClinicPlatform.API\ClinicPlatform.API.csproj

# Use the Android app's actual registered deep links, and allowlist them in Supabase Auth URL Configuration.
dotnet user-secrets set "Supabase:EmailConfirmationRedirectUrl" "<APP_EMAIL_CONFIRMATION_DEEP_LINK>" --project .\ClinicPlatform.API\ClinicPlatform.API.csproj
dotnet user-secrets set "Supabase:PasswordResetRedirectUrl" "<APP_PASSWORD_RESET_DEEP_LINK>" --project .\ClinicPlatform.API\ClinicPlatform.API.csproj
```

The AI provider must expose an OpenAI-compatible Chat Completions API with tool/function calling. The API's patient and clinic assistants are separate; write actions only create a short-lived pending proposal. A user must call the matching `/actions/confirm` endpoint to execute it. `/actions/reject` discards it.

## Supabase Auth dashboard settings

In Supabase Dashboard for this project:

1. Authentication -> Providers: enable Email/password and keep email confirmation enabled for production.
2. Authentication -> URL Configuration: set the Site URL and add the exact Android app deep links used above to Redirect URLs.
3. Authentication -> Providers: enable Phone if phone/password login is required. The backend sends an E.164 phone number with the password to Supabase's password-token endpoint. If the product instead wants phone OTP, it needs an SMS provider (Twilio, Vonage, etc.) and an OTP verify flow; that is a different login flow.
4. Authentication -> Security and Protection: enable Leaked Password Protection. The Supabase security advisor currently reports this as the remaining warning; it is a hosted Auth setting, not a SQL/RLS policy, and cannot be changed through the database migration tool.
5. Configure production SMTP and verify confirmation/recovery emails arrive and their links open the app.

Official guides:
- https://supabase.com/docs/guides/auth/passwords
- https://supabase.com/docs/guides/auth/phone-login
- https://supabase.com/docs/guides/auth/password-security#password-strength-and-leaked-password-protection
- https://supabase.com/docs/guides/auth/redirect-urls

## Firebase Cloud Messaging

Create a Firebase service account with only the permissions needed to send FCM messages. Store the full JSON in the backend User Secret above. Install the app on a real Android device, register its FCM token through the API, and verify a reminder arrives. The automated tests use a generated test RSA key and a fake OAuth/FCM HTTP endpoint; they verify JWT/OAuth request flow and FCM v1 data payload shape, but do not deliver a real push.

## Payment provider

The existing `PaymentService` is a provider-neutral checkout adapter. It expects:
- `Payments:Provider`
- `Payments:CheckoutEndpoint` (HTTPS)
- `Payments:ApiKey`
- `Payments:WebhookSecret`

Checkout request contract: the provider accepts the payment reference, amount, currency, success/cancel URLs, and metadata, then returns `checkout_url` and `session_id`.

Webhook contract: send JSON fields `payment_id`, `provider_transaction_id`, `status`, `amount`, and `currency`, with an HMAC-SHA256 signature in the configured webhook signature header. The backend verifies signature, amount, currency, provider, and transaction reuse before activating a subscription.

A merchant account and provider-specific adapter/configuration are still required. Do not configure a random endpoint as a payment gateway. Select the actual provider (for Egypt, commonly Paymob or Fawry) and implement its documented authentication, checkout, and webhook format before accepting real money. The current automated tests verify signed webhook handling with a test provider, not a live merchant transaction.

## Tests

- `dotnet test .\ClinicPlatform.slnx --no-restore` runs local unit and fake-provider contract tests.
- The PostgreSQL end-to-end booking test additionally runs when `CLINIC_TEST_CONNECTION_STRING` and `CLINIC_TEST_SCHEMA` point to a dedicated isolated schema. It exercises booking-period capacity, PostgreSQL advisory locking, patient AI confirmation, clinic manual booking confirmation, rejection, and queue ticket creation. Never point this test at the production `public` schema.
- The test run performed for this update used a temporary schema and dropped it afterward.

## Current external activation blockers

The local User Secrets currently contain Supabase URL/publishable key/database connection settings, but no AI provider key/model, Firebase service account, payment provider credentials, or app deep-link redirects. Those values must be supplied by the account owners before live external delivery can be verified.
