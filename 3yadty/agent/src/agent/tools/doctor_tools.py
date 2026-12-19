from __future__ import annotations

from datetime import datetime, timezone
from typing import Any, Callable

from agent.tools.common import (
    APPOINTMENT_STATUSES,
    ToolContext,
    clamp_limit,
    validate_choice,
    validate_iso_date,
)


def create_doctor_tools(ctx: ToolContext) -> list[Callable[..., dict[str, Any]]]:
    """Tools available ONLY to authenticated doctors, scoped to their schedule & patients."""

    def get_my_doctor_schedule(
        date: str = "",
        status: str = "",
        limit: int = 50,
    ) -> dict[str, Any]:
        """Get the logged-in doctor's appointment schedule.

        Args:
            date: Optional UTC date in YYYY-MM-DD format.
            status: Optional status filter ("scheduled", "checked_in", "completed", "cancelled").
            limit: Maximum number of appointments to return (1-100).

        Returns:
            Dictionary with `ok`, `count`, and `appointments` (or `error`).
        """
        ctx.notify(
            "get_my_doctor_schedule",
            {"date": date, "status": status, "limit": limit},
        )
        try:
            query = (
                ctx.get_client()
                .table("appointments")
                .select("id, clinic_id, patient_id, scheduled_at, status, reason, notes")
                .eq("doctor_id", ctx.user.user_id)
            )
            if status.strip():
                valid_status = validate_choice(status, APPOINTMENT_STATUSES, "status")
                query = query.eq("status", valid_status)
            if date.strip():
                day = validate_iso_date(date, "date")
                query = query.gte("scheduled_at", f"{day}T00:00:00Z").lte(
                    "scheduled_at", f"{day}T23:59:59Z"
                )
            resp = query.order("scheduled_at", desc=False).limit(clamp_limit(limit)).execute()
            rows = resp.data or []
            return {"ok": True, "count": len(rows), "appointments": rows}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_my_waiting_patients(limit: int = 30) -> dict[str, Any]:
        """Get today's active queue of patients waiting to see the logged-in doctor.

        Args:
            limit: Maximum number of waiting patients to return (1-100).

        Returns:
            Dictionary with `ok`, `count`, and `queue` (or `error`).
        """
        ctx.notify("get_my_waiting_patients", {"limit": limit})
        try:
            today = datetime.now(timezone.utc).date().isoformat()
            resp = (
                ctx.get_client()
                .table("clinic_queue")
                .select(
                    "id, appointment_id, patient_id, queue_number, status, priority, checked_in_at"
                )
                .eq("doctor_id", ctx.user.user_id)
                .gte("checked_in_at", f"{today}T00:00:00Z")
                .neq("status", "done")
                .order("queue_number", desc=False)
                .limit(clamp_limit(limit))
                .execute()
            )
            rows = resp.data or []
            return {"ok": True, "count": len(rows), "queue": rows}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_patient_clinical_summary(patient_id: str) -> dict[str, Any]:
        """Get a clinical summary (profile, vitals, appointments, prescriptions, labs) for a patient.

        Args:
            patient_id: The patient's user/profile ID.

        Returns:
            Dictionary with `ok`, `patient`, `latest_vitals`, `appointments`, `prescriptions`, `lab_results`.
        """
        pid = patient_id.strip()
        ctx.notify("get_patient_clinical_summary", {"patient_id": pid})
        if not pid:
            return {"ok": False, "error": "patient_id is required."}
        try:
            client = ctx.get_client()
            profile = (
                client.table("profiles")
                .select("id, full_name, date_of_birth, allergies")
                .eq("id", pid)
                .limit(1)
                .execute()
                .data
                or []
            )
            latest_vitals = (
                client.table("patient_vitals")
                .select(
                    "blood_pressure, heart_rate, temperature_c, oxygen_saturation, weight_kg, notes, recorded_at"
                )
                .eq("patient_id", pid)
                .order("recorded_at", desc=True)
                .limit(3)
                .execute()
                .data
                or []
            )
            appointments = (
                client.table("appointments")
                .select("id, scheduled_at, status, reason, notes")
                .eq("patient_id", pid)
                .eq("doctor_id", ctx.user.user_id)
                .order("scheduled_at", desc=True)
                .limit(10)
                .execute()
                .data
                or []
            )
            prescriptions = (
                client.table("prescriptions")
                .select("id, medication_name, dosage, frequency, duration, prescribed_at")
                .eq("patient_id", pid)
                .order("prescribed_at", desc=True)
                .limit(10)
                .execute()
                .data
                or []
            )
            lab_results = (
                client.table("lab_results")
                .select(
                    "id, test_name, result_value, unit, reference_range, is_abnormal, status, reported_at"
                )
                .eq("patient_id", pid)
                .order("reported_at", desc=True)
                .limit(10)
                .execute()
                .data
                or []
            )
            return {
                "ok": True,
                "patient": profile[0] if profile else None,
                "latest_vitals": latest_vitals,
                "appointments": appointments,
                "prescriptions": prescriptions,
                "lab_results": lab_results,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_pending_lab_results(limit: int = 30) -> dict[str, Any]:
        """Get pending lab results assigned to the logged-in doctor.

        Args:
            limit: Maximum number of lab results to return (1-100).

        Returns:
            Dictionary with `ok`, `count`, and `lab_results` (or `error`).
        """
        ctx.notify("get_pending_lab_results", {"limit": limit})
        try:
            resp = (
                ctx.get_client()
                .table("lab_results")
                .select(
                    "id, patient_id, test_name, result_value, unit, reference_range, is_abnormal, status, reported_at"
                )
                .eq("doctor_id", ctx.user.user_id)
                .eq("status", "pending")
                .order("reported_at", desc=True)
                .limit(clamp_limit(limit))
                .execute()
            )
            rows = resp.data or []
            return {"ok": True, "count": len(rows), "lab_results": rows}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def update_appointment_notes(
        appointment_id: str,
        notes: str,
        status: str = "",
    ) -> dict[str, Any]:
        """Update clinical visit notes (and optionally status) on one of the doctor's appointments.

        Args:
            appointment_id: ID of the appointment to update.
            notes: Clinical consultation notes to save.
            status: Optional new status ("scheduled", "checked_in", "completed", "cancelled").

        Returns:
            Dictionary with `ok` and updated `appointment` (or `error`).
        """
        aid = appointment_id.strip()
        ctx.notify(
            "update_appointment_notes",
            {"appointment_id": aid, "status": status},
        )
        if not aid or not notes.strip():
            return {"ok": False, "error": "Both appointment_id and notes are required."}
        try:
            patch: dict[str, Any] = {"notes": notes.strip()}
            if status.strip():
                patch["status"] = validate_choice(status, APPOINTMENT_STATUSES, "status")
            resp = (
                ctx.get_client()
                .table("appointments")
                .update(patch)
                .eq("id", aid)
                .eq("doctor_id", ctx.user.user_id)
                .execute()
            )
            rows = resp.data or []
            if not rows:
                return {
                    "ok": False,
                    "error": "Appointment not found or not assigned to the current doctor.",
                }
            return {"ok": True, "appointment": rows[0]}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def create_prescription(
        patient_id: str,
        medication_name: str,
        dosage: str,
        frequency: str,
        duration: str = "",
        instructions: str = "",
        clinic_id: str = "",
    ) -> dict[str, Any]:
        """Create a new prescription for a patient authored by the logged-in doctor.

        Args:
            patient_id: The patient's user/profile ID.
            medication_name: Name of the medication.
            dosage: Dosage strength (e.g. "500mg").
            frequency: Dosing schedule (e.g. "Twice daily after meals").
            duration: Optional treatment duration (e.g. "7 days").
            instructions: Optional extra instructions.
            clinic_id: Optional clinic ID (uses doctor's clinic_id when set).

        Returns:
            Dictionary with `ok` and the created `prescription` (or `error`).
        """
        pid = patient_id.strip()
        ctx.notify(
            "create_prescription",
            {"patient_id": pid, "medication_name": medication_name},
        )
        if not pid or not medication_name.strip() or not dosage.strip() or not frequency.strip():
            return {
                "ok": False,
                "error": "patient_id, medication_name, dosage, and frequency are required.",
            }
        try:
            cid = ctx.user.clinic_id or clinic_id.strip()
            if not cid:
                return {"ok": False, "error": "clinic_id is required."}
            payload: dict[str, Any] = {
                "clinic_id": cid,
                "patient_id": pid,
                "doctor_id": ctx.user.user_id,
                "medication_name": medication_name.strip(),
                "dosage": dosage.strip(),
                "frequency": frequency.strip(),
            }
            if duration.strip():
                payload["duration"] = duration.strip()
            if instructions.strip():
                payload["instructions"] = instructions.strip()

            resp = ctx.get_client().table("prescriptions").insert(payload).execute()
            rows = resp.data or []
            return {"ok": True, "prescription": rows[0] if rows else payload}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def order_lab_test(
        patient_id: str,
        test_name: str,
        clinic_id: str = "",
    ) -> dict[str, Any]:
        """Order a new lab test (status='pending') for a patient.

        Args:
            patient_id: The patient's user/profile ID.
            test_name: Name of the lab test (e.g. "CBC", "HbA1c", "Lipid Panel").
            clinic_id: Optional clinic ID (uses doctor's clinic_id when set).

        Returns:
            Dictionary with `ok` and the created `lab_order` (or `error`).
        """
        pid = patient_id.strip()
        ctx.notify("order_lab_test", {"patient_id": pid, "test_name": test_name})
        if not pid or not test_name.strip():
            return {"ok": False, "error": "Both patient_id and test_name are required."}
        try:
            cid = ctx.user.clinic_id or clinic_id.strip()
            if not cid:
                return {"ok": False, "error": "clinic_id is required."}
            payload = {
                "clinic_id": cid,
                "patient_id": pid,
                "doctor_id": ctx.user.user_id,
                "test_name": test_name.strip(),
                "status": "pending",
            }
            resp = ctx.get_client().table("lab_results").insert(payload).execute()
            rows = resp.data or []
            return {"ok": True, "lab_order": rows[0] if rows else payload}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_my_feedbacks(limit: int = 20) -> dict[str, Any]:
        """Get patient ratings and feedback reviews received by the logged-in doctor.

        Args:
            limit: Maximum number of feedback entries to return (1-100).

        Returns:
            Dictionary with `ok`, `review_count`, `average_rating`, and `feedbacks`.
        """
        ctx.notify("get_my_feedbacks", {"limit": limit})
        try:
            resp = (
                ctx.get_client()
                .table("doctor_feedbacks")
                .select("id, rating, comment, created_at")
                .eq("doctor_id", ctx.user.user_id)
                .order("created_at", desc=True)
                .limit(clamp_limit(limit))
                .execute()
            )
            rows = resp.data or []
            ratings = [
                float(r["rating"])
                for r in rows
                if isinstance(r, dict) and r.get("rating") is not None
            ]
            avg_rating = round(sum(ratings) / len(ratings), 2) if ratings else None
            return {
                "ok": True,
                "review_count": len(rows),
                "average_rating": avg_rating,
                "feedbacks": rows,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    return [
        get_my_doctor_schedule,
        get_my_waiting_patients,
        get_patient_clinical_summary,
        get_pending_lab_results,
        update_appointment_notes,
        create_prescription,
        order_lab_test,
        get_my_feedbacks,
    ]
