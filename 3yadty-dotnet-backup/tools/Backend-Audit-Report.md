# 3yadty Backend Audit

Date: 2026-12-16

## Scope
All work in this audit is limited to the Server directory. No Client files were modified.

## Changes made
- Added IP-based fixed-window rate limiting to registration, login, refresh-token, and password-change endpoints: 10 requests per minute per source IP.
- Added email validation and password length bounds (8-128 for registration and new passwords).
- Updated Admin login and refresh role resolution to recognize only Supabase server-managed `app_metadata.app_role = admin`; Admin does not need a Doctors or Patients profile row.
- Added Admin profile response support to `GET /api/auth/me`.
- Mapped failed credential verification to HTTP 401 and removed raw upstream exception details from client-facing error responses.
- Added future-time validation to appointment rescheduling.
- Added weekday-range validation to working-hours input.
- Added a 500-character limit to doctor rejection reasons.

## Verified
- `dotnet build ClinicPlatform.slnx --no-restore`: succeeded, 0 warnings, 0 errors.
- API root: HTTP 200.
- Swagger JSON: HTTP 200.
- Database health endpoint: HTTP 200.
- Admin pending-doctors endpoint without a token: HTTP 401.
- Invalid login input: HTTP 400.
- Invalid credentials against a non-existent test address: HTTP 401.
- Invalid registration input: HTTP 400.
- Auth rate-limit test: first 10 malformed requests returned HTTP 400; request 11 returned HTTP 429.
- 63 protected API operations returned HTTP 401 without a bearer token. The three intentionally public operations checked in that pass were the root/confirmation landing routes and database health.
- Supabase migration history contains `approved_doctor_rls` (`20261216183639`).
- No table grants were found for `anon` or `authenticated` on public tables.
- Current data counts: 1 doctor (Pending, inactive), 0 patients, 0 clinics, 0 appointments, 0 medical records.
- Supabase security warning remains: leaked-password protection is disabled.

## Requires credentialed / seeded test data
- Run `Test-AdminAccess.ps1` to verify the actual Admin JWT and the Admin-only pending-doctors endpoint. The script prompts for the Admin password as hidden input and never prints or saves the password or access token.
- Full doctor approval flow needs the Admin test to pass, then approval/rejection actions must be exercised with the chosen test doctor.
- Patient booking end-to-end needs a patient account, an approved doctor, a clinic, and working hours. Those records do not currently exist.
- The solution currently contains four production projects and no automated test project; `dotnet test` therefore has no test suite to execute.

## Additional backend completion pass (2026-12-16)
- Added provider-neutral hosted checkout creation with server-side bearer credentials, idempotency key, HTTPS validation, and pending payment/subscription records.
- Added anonymous payment webhook endpoint that validates HMAC-SHA256 against the exact raw request body using constant-time comparison; validates payment reference, amount/currency when supplied, prevents transaction ID reuse, and activates a subscription only on a verified success event.
- Disabled the legacy subscription-create endpoint with HTTP 409 so it cannot create an unpaid subscription without checkout. Duplicate pending checkout attempts are blocked.
- Added immutable clinic revenue ledger entries for collections and refunds. Refunds require an appointment and cannot exceed net collected value; clinic dashboard and finance summaries now use ledger cash flow instead of assuming completed appointments were paid.
- Added push-device registration/removal endpoints for Android/iOS, token ownership, unique token storage, and RLS. Added Firebase Cloud Messaging HTTP v1 sender using a server-side service-account JSON secret; stale unregistered tokens are deactivated. Push is skipped safely until Firebase credentials are configured; in-app notifications remain persisted.
- Fixed AI conversation fallback title and changed history selection to include the most recent 20 messages in chronological order.
- Added indexes for 15 previously unindexed foreign-key columns reported by Supabase advisors.
- Added `tools/Provider-Setup-Guide.md` documenting exact server-side configuration and provider request/webhook contracts.

## Latest verification
- Supabase migrations `010_clinic_revenue_ledger`, `011_push_devices`, and `012_foreign_key_indexes` applied successfully.
- Supabase confirms `ClinicRevenueTransactions` and `PushDevices` exist with RLS enabled; policy counts are 2 and 3 respectively.
- .NET solution build succeeded with 0 warnings and 0 errors after the backend changes.
- API database health: HTTP 200; Swagger: HTTP 200; Swagger lists 81 routes.
- Revenue ledger, push-device registration, payment checkout, and webhook routes are present.
- Revenue, push-device, and payment listing routes return HTTP 401 without a bearer token.
- Invalid payment webhook signature was rejected (HTTP 403); no payment was changed.
- No authenticated end-to-end flow was run because there are no patient/clinic seed records or test sessions in the project. No real account or payment was created.

## Remaining owner configuration
- AI provider URL, API key, and model.
- A merchant/payment provider and credentials whose hosted checkout API conforms to the documented adapter contract; register its webhook URL and HMAC secret.
- Firebase service-account JSON and APNs setup for iOS push.
- Optional map tile/geocoding provider choice; coordinate-based discovery and radius calculations are already implemented server-side.
- Supabase Auth leaked-password protection remains disabled and must be enabled in Auth password-security settings.
- Existing multiple-permissive-policy advisor warnings on ClinicServices, PrescriptionItems, Prescriptions, and WorkingHours remain for a deliberate policy-semantic review; they were not merged blindly.

- Follow-up Supabase performance advisor check: the 15 unindexed foreign-key findings are cleared after migration 012. Remaining advisor items are INFO-level unused-index notices (expected on an almost empty database) and four multiple-permissive-SELECT-policy warnings on ClinicServices, PrescriptionItems, Prescriptions, and WorkingHours; those policies need a semantic review before any consolidation.
- Final build after the checkout configuration response adjustment: 0 warnings, 0 errors. API restarted and remains listening on http://127.0.0.1:5180; database health 200, Swagger 200, 81 routes, required new routes present, protected routes return 401 without a token.
