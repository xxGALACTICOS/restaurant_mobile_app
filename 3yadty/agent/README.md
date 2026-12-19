# 3yadty AI Agent (FastAPI + Gemini + Supabase)

A `uv`-managed, role-scoped Gemini agent exposed as a **FastAPI** backend for **patients, nurses, and doctors**, backed by **Supabase** (with per-request JWT Row Level Security).

## Setup

1. Fill in `.env` (see `.env.example`):

   ```dotenv
   GEMINI_NEON_API_KEY=your-gemini-api-key-here
   GEMINI_MODEL=gemini-2.5-flash

   # Use your Supabase anon/publishable key so user-JWT RLS applies
   SUPABASE_URL=https://your-project-ref.supabase.co
   SUPABASE_KEY=your-supabase-anon-key

   # Local testing without Supabase Auth (set to false in production!)
   ALLOW_DEV_AUTH_HEADERS=true
   ```

2. Sync dependencies:

   ```bash
   uv sync
   ```

3. *(When you create your Supabase project)* Run `supabase/schema.sql` in the Supabase SQL Editor to create all tables (`clinics`, `profiles`, `doctors`, `appointments`, `prescriptions`, `lab_results`, `clinic_queue`, `patient_vitals`, `doctor_feedbacks`) and RLS policies.

## Running the FastAPI Server

```bash
uv run agent-server --reload
```

Interactive Swagger docs will be available at `http://localhost:8000/docs`.

### Example Requests (Local Dev Mode)

When `ALLOW_DEV_AUTH_HEADERS=true`, pass `X-Dev-User-Id`, `X-Dev-Role` (`patient` | `nurse` | `doctor`), and optionally `X-Dev-Clinic-Id`:

```bash
# Patient: list doctors & reviews
curl -X POST http://localhost:8000/chat \
  -H "Content-Type: application/json" \
  -H "X-Dev-User-Id: patient-1" \
  -H "X-Dev-Role: patient" \
  -d '{"message": "List available cardiologists and show their feedback"}'

# Nurse: schedule or reorder queue
curl -X POST http://localhost:8000/chat \
  -H "Content-Type: application/json" \
  -H "X-Dev-User-Id: nurse-1" \
  -H "X-Dev-Role: nurse" \
  -H "X-Dev-Clinic-Id: clinic-1" \
  -d '{"message": "Show today queue and move urgent patient q-3 to position 1"}'

# Doctor: review schedule & clinical summary
curl -X POST http://localhost:8000/chat \
  -H "Content-Type: application/json" \
  -H "X-Dev-User-Id: doctor-1" \
  -H "X-Dev-Role: doctor" \
  -H "X-Dev-Clinic-Id: clinic-1" \
  -d '{"message": "Show my waiting patients and pending lab results"}'
```

### Production Auth (Supabase JWT)

Set `ALLOW_DEV_AUTH_HEADERS=false` and send the user's Supabase access token from the mobile app:

```bash
curl -X POST http://localhost:8000/chat \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <supabase-user-jwt>" \
  -d '{"message": "Show my recent lab results"}'
```

## Role-Scoped Tools

### Shared (All Roles)
- `list_doctors` — list/filter doctors by specialty, clinic, name, and availability.
- `get_doctor_feedbacks` — get a doctor's average rating, review count, and patient reviews.
- `list_clinics` — browse clinics, addresses, phone numbers, and working hours.
- `get_doctor_available_slots` — check open time slots for a doctor on a date.
- `get_current_time` — current UTC timestamp and date.

### Patient Only (Locked to `patient_id = user.user_id`)
- `get_my_appointments`, `book_my_appointment`, `cancel_my_appointment`
- `get_my_prescriptions`, `get_my_lab_results`
- `submit_doctor_feedback`

### Nurse Only (Scoped to `clinic_id`)
- `schedule_appointment`, `reorder_appointment`, `reschedule_appointment`, `cancel_appointment`
- `check_in_patient`, `update_queue_status`, `record_patient_vitals`
- `get_clinic_queue_today`, `get_clinic_appointments`, `get_patient_checkin_summary`

### Doctor Only (Locked to `doctor_id = user.user_id`)
- `get_my_doctor_schedule`, `get_my_waiting_patients`, `get_patient_clinical_summary`
- `get_pending_lab_results`, `get_my_feedbacks`
- `update_appointment_notes`, `create_prescription`, `order_lab_test`

## CLI Testing & Tests

```bash
# Terminal testing
uv run agent --role nurse --user-id nurse-1 --clinic-id clinic-1

# Unit tests
uv run python -m unittest discover -s tests -v
```
