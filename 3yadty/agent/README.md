# 3yadty AI Agent (FastAPI + Gemini + Supabase)

A `uv`-managed, role-scoped Gemini agent exposed as a **FastAPI** backend for **patients, doctors, clinics, and nurses**, backed by **Supabase** (Postgres + Auth).

## Setup

1. Fill in `.env` (see `.env.example`):

   ```dotenv
   GEMINI_NEON_API_KEY=your-gemini-api-key-here
   GEMINI_MODEL=gemini-2.5-flash

   SUPABASE_URL=https://your-project.supabase.co
   SUPABASE_KEY=your-supabase-key

   # Local testing without Supabase JWTs (set to false in production!)
   ALLOW_DEV_AUTH_HEADERS=true
   ```

2. Sync dependencies:

   ```bash
   uv sync
   ```

## Supabase Tables Covered

- **`profiles`**: User accounts (`id`, `role`, `full_name`, `phone`, `avatar_path`, `created_at`).
- **`clinics`**: Clinic & doctor directory (`id`, `owner_id`, `name`, `doctor_name`, `specialty`, `phone`, `address`, `area`, `price`, `latitude`, `longitude`, `image_path`).
- **`clinic_settings`**: Clinic open status, temporary closure, daily booking limit, average visit minutes, and break times.
- **`working_hours`**: Per-weekday schedule (`clinic_id`, `weekday`, `enabled`, `start_time`, `end_time`).
- **`appointments`**: Online and manual appointments (`id`, `reference`, `clinic_id`, `patient_profile_id`, `clinic_patient_id`, `patient_name`, `phone`, `appointment_date`, `period_id`, `scheduled_time`, `queue_number`, `source`, `status`, `category`, `notes`, `started_at`, `completed_at`, `visit_price`).
- **`clinic_patients`**: Per-clinic patient roster (both app-registered and walk-in manual patients).
- **`favorites`**: Patient saved clinics (`patient_id`, `clinic_id`).
- **`reviews`**: Patient star ratings & comments on completed visits (`appointment_id`, `clinic_id`, `patient_id`, `rating`, `comment`).
- **`account_notifications`**: Queue, confirmation, and cancellation notifications per recipient (`recipient_id`, `kind`, `title`, `message`, `is_read`).
- **`financial_transactions`**: Clinic income & expense ledger (`clinic_id`, `appointment_id`, `type`, `amount`, `category`, `transaction_date`, `payment_method`, `description`, `notes`).
- **`agent_conversations` & `agent_messages`**: Persistent patient/doctor AI conversation threads and message history (create via `supabase/agent_conversations.sql`; falls back automatically to local SQLite `.data/conversations.db` until applied).

## Conversation History Endpoints

- `POST /chat` & `POST /chat/stream` — send messages (streams SSE events and persists both user & assistant turns with `tool_calls`).
- `GET /sessions` — list saved conversations for the authenticated user.
- `GET /sessions/{session_id}/messages` — load full message history for a saved conversation.
- `DELETE /sessions/{session_id}` — delete a saved conversation and its messages.

## Running the FastAPI Server

```bash
uv run agent-server --reload
```

Interactive Swagger docs will be available at `http://localhost:8000/docs`.

### Example Requests (Local Dev Mode)

When `ALLOW_DEV_AUTH_HEADERS=true`, pass `X-Dev-User-Id`, `X-Dev-Role` (`patient` | `doctor` | `clinic` | `nurse`), and optionally `X-Dev-Clinic-Id` (integer clinic ID; auto-resolved from `clinics.owner_id` if omitted):

```bash
# Patient: stream live SSE response
curl -N -X POST http://localhost:8000/chat/stream \
  -H "Content-Type: application/json" \
  -H "Accept: text/event-stream" \
  -H "X-Dev-User-Id: 7091ab35-5424-4691-ba24-990469d91c30" \
  -H "X-Dev-Role: patient" \
  -d '{"message": "Find cardiology clinics and show their ratings"}'

# Doctor / Clinic owner: view clinic overview, queue, and analytics
curl -X POST http://localhost:8000/chat \
  -H "Content-Type: application/json" \
  -H "X-Dev-User-Id: 8a445774-4ec3-4ce2-9819-5ba5a1f0dbb2" \
  -H "X-Dev-Role: doctor" \
  -d '{"message": "Show my clinic overview, today queue, and analytics"}'
```

### Production Auth (Supabase Auth JWT)

Set `ALLOW_DEV_AUTH_HEADERS=false` and send the user's Supabase Auth access token from the mobile app:

```bash
curl -X POST http://localhost:8000/chat \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <supabase-access-token>" \
  -d '{"message": "Show my upcoming appointments"}'
```

## Role-Scoped Tools

### Shared (All Roles)
- `list_clinics` — search/filter clinics & doctors by specialty, name/address, doctor name, area, open status, max price, and minimum rating.
- `get_clinic_details` — full clinic profile, settings, weekly working hours, rating summary, and recent reviews.
- `get_clinic_reviews` — star rating breakdown and detailed patient reviews.
- `get_clinic_availability` — active booking count, daily limit, remaining slots, next queue number, estimated wait time, and bookings per period.
- `get_my_notifications`, `mark_notifications_read` — read and mark account notifications as read.
- `get_current_time` — current UTC timestamp and date.

### Patient Only (Locked to `user.user_id`)
- `get_my_profile`, `update_my_profile`
- `get_my_favorites`, `add_favorite_clinic`, `remove_favorite_clinic`
- `get_my_appointments`, `get_my_queue_status`
- `create_my_appointment`, `cancel_my_appointment`
- `submit_clinic_review`, `get_my_reviews`

### Doctor & Clinic Owner (Scoped to `clinic_id`)
- **Clinic & Schedule**: `get_my_clinic_overview`, `update_clinic_profile`, `update_clinic_closure`, `update_clinic_settings`, `update_working_hours`
- **Appointments & Queue**: `get_clinic_appointments`, `get_clinic_queue`, `create_manual_appointment`, `update_appointment_status`, `update_appointment_notes`, `reschedule_appointment`, `reorder_queue_appointment`, `cancel_clinic_appointment`
- **Patient Roster & History**: `list_clinic_patients`, `get_patient_history`, `add_or_update_clinic_patient`
- **Analytics, Finances & Reviews**: `get_clinic_analytics`, `get_financial_transactions`, `record_financial_transaction`, `get_my_clinic_reviews`

### Nurse (Scoped to `clinic_id`)
- `get_my_clinic_overview`, `get_clinic_appointments`, `get_clinic_queue`
- `create_manual_appointment`, `update_appointment_status`, `reschedule_appointment`, `reorder_queue_appointment`, `cancel_clinic_appointment`
- `list_clinic_patients`, `get_patient_history`, `add_or_update_clinic_patient`

## CLI Testing & Tests

```bash
# Terminal testing as a doctor/clinic owner
uv run agent --role doctor --user-id 8a445774-4ec3-4ce2-9819-5ba5a1f0dbb2

# Terminal testing as a patient
uv run agent --role patient --user-id 7091ab35-5424-4691-ba24-990469d91c30

# Unit tests
uv run python -m unittest discover -s tests -v
```
