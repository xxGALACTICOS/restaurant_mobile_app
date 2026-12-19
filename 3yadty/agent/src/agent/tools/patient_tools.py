from __future__ import annotations

from typing import Any, Callable

from agent.tools.common import (
    APPOINTMENT_STATUSES,
    ToolContext,
    clamp_limit,
    validate_choice,
    validate_iso_datetime,
)


def create_patient_tools(ctx: ToolContext) -> list[Callable[..., dict[str, Any]]]:
    """Tools available ONLY to authenticated patients.

    All personal queries and mutations lock `patient_id` to `ctx.user.user_id`
    so a patient can never view or modify another patient's records.
    """

    def get_my_appointments(
        status: str = "",
        limit: int = 20,
    ) -> dict[str, Any]:
        """Get the current patient's appointments.

        Args:
            status: Optional status filter ("scheduled", "checked_in", "completed", "cancelled").
            limit: Maximum number of appointments to return (1-100).

        Returns:
            Dictionary with `ok`, `count`, and `appointments` (or `error`).
        """
        ctx.notify("get_my_appointments", {"status": status, "limit": limit})
        try:
            query = (
                ctx.get_client()
                .table("appointments")
                .select("id, clinic_id, doctor_id, scheduled_at, status, reason, notes")
                .eq("patient_id", ctx.user.user_id)
            )
            if status.strip():
                valid_status = validate_choice(status, APPOINTMENT_STATUSES, "status")
                query = query.eq("status", valid_status)
            resp = query.order("scheduled_at", desc=True).limit(clamp_limit(limit)).execute()
            rows = resp.data or []
            return {"ok": True, "count": len(rows), "appointments": rows}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def book_my_appointment(
        doctor_id: str,
        clinic_id: str,
        scheduled_at: str,
        reason: str = "",
    ) -> dict[str, Any]:
        """Book a new appointment for the currently logged-in patient.

        Args:
            doctor_id: ID of the doctor to book with.
            clinic_id: ID of the clinic where the appointment will take place.
            scheduled_at: Appointment date/time in ISO-8601 format (e.g. "2026-12-20T14:30:00Z").
            reason: Optional short reason for the visit.

        Returns:
            Dictionary with `ok` and the newly created `appointment` (or `error`).
        """
        did = doctor_id.strip()
        cid = clinic_id.strip()
        ctx.notify(
            "book_my_appointment",
            {
                "doctor_id": did,
                "clinic_id": cid,
                "scheduled_at": scheduled_at,
                "reason": reason,
            },
        )
        if not did or not cid:
            return {"ok": False, "error": "Both doctor_id and clinic_id are required."}
        try:
            iso_ts = validate_iso_datetime(scheduled_at, "scheduled_at")
            payload: dict[str, Any] = {
                "patient_id": ctx.user.user_id,
                "doctor_id": did,
                "clinic_id": cid,
                "scheduled_at": iso_ts,
                "status": "scheduled",
            }
            if reason.strip():
                payload["reason"] = reason.strip()

            resp = ctx.get_client().table("appointments").insert(payload).execute()
            rows = resp.data or []
            return {
                "ok": True,
                "appointment": rows[0] if rows else payload,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def cancel_my_appointment(
        appointment_id: str,
        reason: str = "",
    ) -> dict[str, Any]:
        """Cancel one of the currently logged-in patient's appointments.

        Args:
            appointment_id: ID of the appointment to cancel.
            reason: Optional cancellation note.

        Returns:
            Dictionary with `ok` and the updated `appointment` (or `error`).
        """
        aid = appointment_id.strip()
        ctx.notify("cancel_my_appointment", {"appointment_id": aid, "reason": reason})
        if not aid:
            return {"ok": False, "error": "appointment_id is required."}
        try:
            update_data: dict[str, Any] = {"status": "cancelled"}
            if reason.strip():
                update_data["notes"] = f"Cancelled by patient: {reason.strip()}"
            resp = (
                ctx.get_client()
                .table("appointments")
                .update(update_data)
                .eq("id", aid)
                .eq("patient_id", ctx.user.user_id)
                .execute()
            )
            rows = resp.data or []
            if not rows:
                return {
                    "ok": False,
                    "error": "Appointment not found or does not belong to the current patient.",
                }
            return {"ok": True, "appointment": rows[0]}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_my_prescriptions(limit: int = 20) -> dict[str, Any]:
        """Get the current patient's prescriptions.

        Args:
            limit: Maximum number of prescriptions to return (1-100).

        Returns:
            Dictionary with `ok`, `count`, and `prescriptions` (or `error`).
        """
        ctx.notify("get_my_prescriptions", {"limit": limit})
        try:
            resp = (
                ctx.get_client()
                .table("prescriptions")
                .select(
                    "id, doctor_id, medication_name, dosage, frequency, duration, instructions, prescribed_at"
                )
                .eq("patient_id", ctx.user.user_id)
                .order("prescribed_at", desc=True)
                .limit(clamp_limit(limit))
                .execute()
            )
            rows = resp.data or []
            return {"ok": True, "count": len(rows), "prescriptions": rows}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_my_lab_results(limit: int = 20) -> dict[str, Any]:
        """Get the current patient's lab results.

        Args:
            limit: Maximum number of lab results to return (1-100).

        Returns:
            Dictionary with `ok`, `count`, and `lab_results` (or `error`).
        """
        ctx.notify("get_my_lab_results", {"limit": limit})
        try:
            resp = (
                ctx.get_client()
                .table("lab_results")
                .select(
                    "id, test_name, result_value, unit, reference_range, is_abnormal, status, reported_at"
                )
                .eq("patient_id", ctx.user.user_id)
                .order("reported_at", desc=True)
                .limit(clamp_limit(limit))
                .execute()
            )
            rows = resp.data or []
            return {"ok": True, "count": len(rows), "lab_results": rows}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def submit_doctor_feedback(
        doctor_id: str,
        rating: int,
        comment: str = "",
        appointment_id: str = "",
    ) -> dict[str, Any]:
        """Submit a rating (1 to 5 stars) and optional feedback comment for a doctor.

        Args:
            doctor_id: The doctor's ID.
            rating: Integer rating from 1 (lowest) to 5 (highest).
            comment: Optional text review about the doctor or visit.
            appointment_id: Optional related appointment ID.

        Returns:
            Dictionary with `ok` and the saved `feedback` (or `error`).
        """
        did = doctor_id.strip()
        ctx.notify(
            "submit_doctor_feedback",
            {
                "doctor_id": did,
                "rating": rating,
                "appointment_id": appointment_id,
            },
        )
        if not did:
            return {"ok": False, "error": "doctor_id is required."}
        if not (1 <= int(rating) <= 5):
            return {"ok": False, "error": "rating must be an integer between 1 and 5."}
        try:
            payload: dict[str, Any] = {
                "doctor_id": did,
                "patient_id": ctx.user.user_id,
                "rating": int(rating),
            }
            if comment.strip():
                payload["comment"] = comment.strip()
            if appointment_id.strip():
                payload["appointment_id"] = appointment_id.strip()

            resp = ctx.get_client().table("doctor_feedbacks").insert(payload).execute()
            rows = resp.data or []
            return {"ok": True, "feedback": rows[0] if rows else payload}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    return [
        get_my_appointments,
        book_my_appointment,
        cancel_my_appointment,
        get_my_prescriptions,
        get_my_lab_results,
        submit_doctor_feedback,
    ]
