from __future__ import annotations

from datetime import datetime, timezone
from typing import Any, Callable

from agent.tools.common import (
    APPOINTMENT_STATUSES,
    QUEUE_PRIORITIES,
    QUEUE_STATUSES,
    ToolContext,
    clamp_limit,
    validate_choice,
    validate_iso_date,
    validate_iso_datetime,
)


def create_nurse_tools(ctx: ToolContext) -> list[Callable[..., dict[str, Any]]]:
    """Tools available ONLY to authenticated nurses, scoped to their clinic."""

    def _resolve_clinic_id(requested_clinic_id: str = "") -> str:
        # Always prefer the verified nurse's clinic_id when assigned.
        if ctx.user.clinic_id:
            return ctx.user.clinic_id
        cleaned = requested_clinic_id.strip()
        if not cleaned:
            raise ValueError("clinic_id is required when nurse is not bound to a clinic.")
        return cleaned

    def schedule_appointment(
        patient_id: str,
        doctor_id: str,
        scheduled_at: str,
        reason: str = "",
        notes: str = "",
        clinic_id: str = "",
    ) -> dict[str, Any]:
        """Schedule a new appointment for a patient with a doctor.

        Args:
            patient_id: The patient's user/profile ID.
            doctor_id: The doctor's ID.
            scheduled_at: Appointment timestamp in ISO-8601 format (e.g. "2026-12-20T15:00:00Z").
            reason: Optional reason for the visit.
            notes: Optional scheduling or triage notes.
            clinic_id: Optional clinic ID (ignored when nurse is already scoped to a clinic).

        Returns:
            Dictionary with `ok` and the newly created `appointment` (or `error`).
        """
        pid = patient_id.strip()
        did = doctor_id.strip()
        ctx.notify(
            "schedule_appointment",
            {
                "patient_id": pid,
                "doctor_id": did,
                "scheduled_at": scheduled_at,
                "reason": reason,
            },
        )
        if not pid or not did:
            return {"ok": False, "error": "Both patient_id and doctor_id are required."}
        try:
            cid = _resolve_clinic_id(clinic_id)
            iso_ts = validate_iso_datetime(scheduled_at, "scheduled_at")
            client = ctx.get_client()

            # Check for exact-time slot conflict for the same doctor
            conflict = (
                client.table("appointments")
                .select("id")
                .eq("doctor_id", did)
                .eq("scheduled_at", iso_ts)
                .neq("status", "cancelled")
                .limit(1)
                .execute()
                .data
                or []
            )
            if conflict:
                return {
                    "ok": False,
                    "error": f"Doctor {did} already has a non-cancelled appointment at {iso_ts}.",
                }

            payload: dict[str, Any] = {
                "clinic_id": cid,
                "patient_id": pid,
                "doctor_id": did,
                "scheduled_at": iso_ts,
                "status": "scheduled",
            }
            if reason.strip():
                payload["reason"] = reason.strip()
            if notes.strip():
                payload["notes"] = notes.strip()

            resp = client.table("appointments").insert(payload).execute()
            rows = resp.data or []
            return {"ok": True, "appointment": rows[0] if rows else payload}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def reorder_appointment(
        queue_entry_id: str,
        new_queue_number: int,
        priority: str = "",
    ) -> dict[str, Any]:
        """Reorder an appointment's position in today's clinic queue (and optionally update priority).

        Shifts other active queue entries in the nurse's clinic so queue numbers remain ordered.

        Args:
            queue_entry_id: ID of the entry in `clinic_queue` to move.
            new_queue_number: Desired 1-based position in the queue (e.g. 1 for next up).
            priority: Optional new priority ("normal" or "urgent").

        Returns:
            Dictionary with `ok`, `moved_entry_id`, `new_queue_number`, and updated `queue`.
        """
        qid = queue_entry_id.strip()
        ctx.notify(
            "reorder_appointment",
            {
                "queue_entry_id": qid,
                "new_queue_number": new_queue_number,
                "priority": priority,
            },
        )
        if not qid:
            return {"ok": False, "error": "queue_entry_id is required."}
        if int(new_queue_number) < 1:
            return {"ok": False, "error": "new_queue_number must be at least 1."}
        try:
            validated_priority = (
                validate_choice(priority, QUEUE_PRIORITIES, "priority")
                if priority.strip()
                else ""
            )
            today = datetime.now(timezone.utc).date().isoformat()
            client = ctx.get_client()

            query = (
                client.table("clinic_queue")
                .select("id, clinic_id, patient_id, doctor_id, queue_number, status, priority")
                .gte("checked_in_at", f"{today}T00:00:00Z")
                .neq("status", "done")
            )
            if ctx.user.clinic_id:
                query = query.eq("clinic_id", ctx.user.clinic_id)

            entries = list(query.order("queue_number", desc=False).execute().data or [])
            target = next((e for e in entries if str(e.get("id")) == qid), None)
            if target is None:
                return {
                    "ok": False,
                    "error": f"Active queue entry '{qid}' not found for today in this clinic.",
                }

            others = [e for e in entries if str(e.get("id")) != qid]
            target_idx = min(int(new_queue_number) - 1, len(others))
            reordered = others[:target_idx] + [target] + others[target_idx:]

            updated_queue: list[dict[str, Any]] = []
            for pos, entry in enumerate(reordered, start=1):
                entry_id = str(entry["id"])
                patch: dict[str, Any] = {"queue_number": pos}
                if entry_id == qid and validated_priority:
                    patch["priority"] = validated_priority

                upd = client.table("clinic_queue").update(patch).eq("id", entry_id)
                if ctx.user.clinic_id:
                    upd = upd.eq("clinic_id", ctx.user.clinic_id)
                upd.execute()

                merged = dict(entry)
                merged.update(patch)
                updated_queue.append(merged)

            return {
                "ok": True,
                "moved_entry_id": qid,
                "new_queue_number": target_idx + 1,
                "queue": updated_queue,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def reschedule_appointment(
        appointment_id: str,
        new_scheduled_at: str,
        new_doctor_id: str = "",
        reason: str = "",
    ) -> dict[str, Any]:
        """Reschedule an existing appointment to a new date/time (and optionally a new doctor).

        Args:
            appointment_id: ID of the appointment to reschedule.
            new_scheduled_at: New appointment timestamp in ISO-8601 format.
            new_doctor_id: Optional new doctor ID if reassigning.
            reason: Optional note explaining why it was rescheduled.

        Returns:
            Dictionary with `ok` and the updated `appointment` (or `error`).
        """
        aid = appointment_id.strip()
        ctx.notify(
            "reschedule_appointment",
            {
                "appointment_id": aid,
                "new_scheduled_at": new_scheduled_at,
                "new_doctor_id": new_doctor_id,
                "reason": reason,
            },
        )
        if not aid:
            return {"ok": False, "error": "appointment_id is required."}
        try:
            iso_ts = validate_iso_datetime(new_scheduled_at, "new_scheduled_at")
            patch: dict[str, Any] = {"scheduled_at": iso_ts, "status": "scheduled"}
            if new_doctor_id.strip():
                patch["doctor_id"] = new_doctor_id.strip()
            if reason.strip():
                patch["notes"] = f"Rescheduled: {reason.strip()}"

            query = ctx.get_client().table("appointments").update(patch).eq("id", aid)
            if ctx.user.clinic_id:
                query = query.eq("clinic_id", ctx.user.clinic_id)
            resp = query.execute()
            rows = resp.data or []
            if not rows:
                return {"ok": False, "error": f"Appointment '{aid}' not found in this clinic."}
            return {"ok": True, "appointment": rows[0]}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def cancel_appointment(
        appointment_id: str,
        reason: str = "",
    ) -> dict[str, Any]:
        """Cancel an appointment in the nurse's clinic.

        Args:
            appointment_id: ID of the appointment to cancel.
            reason: Optional cancellation reason.

        Returns:
            Dictionary with `ok` and the updated `appointment` (or `error`).
        """
        aid = appointment_id.strip()
        ctx.notify("cancel_appointment", {"appointment_id": aid, "reason": reason})
        if not aid:
            return {"ok": False, "error": "appointment_id is required."}
        try:
            patch: dict[str, Any] = {"status": "cancelled"}
            if reason.strip():
                patch["notes"] = f"Cancelled by nurse: {reason.strip()}"
            query = ctx.get_client().table("appointments").update(patch).eq("id", aid)
            if ctx.user.clinic_id:
                query = query.eq("clinic_id", ctx.user.clinic_id)
            resp = query.execute()
            rows = resp.data or []
            if not rows:
                return {"ok": False, "error": f"Appointment '{aid}' not found in this clinic."}
            return {"ok": True, "appointment": rows[0]}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def check_in_patient(
        appointment_id: str,
        priority: str = "normal",
    ) -> dict[str, Any]:
        """Check in a patient for an appointment and add them to today's clinic queue.

        Args:
            appointment_id: ID of the appointment to check in.
            priority: Queue priority ("normal" or "urgent").

        Returns:
            Dictionary with `ok`, `appointment`, and the created `queue_entry` (or `error`).
        """
        aid = appointment_id.strip()
        ctx.notify("check_in_patient", {"appointment_id": aid, "priority": priority})
        if not aid:
            return {"ok": False, "error": "appointment_id is required."}
        try:
            valid_priority = validate_choice(priority, QUEUE_PRIORITIES, "priority")
            client = ctx.get_client()

            appt_q = (
                client.table("appointments")
                .select("id, clinic_id, patient_id, doctor_id, status")
                .eq("id", aid)
            )
            if ctx.user.clinic_id:
                appt_q = appt_q.eq("clinic_id", ctx.user.clinic_id)
            appt_rows = appt_q.limit(1).execute().data or []
            if not appt_rows:
                return {"ok": False, "error": f"Appointment '{aid}' not found in this clinic."}

            appt = appt_rows[0]
            cid = str(appt["clinic_id"])

            # Mark appointment as checked_in
            client.table("appointments").update({"status": "checked_in"}).eq("id", aid).execute()

            # Compute next queue number for today in this clinic
            today = datetime.now(timezone.utc).date().isoformat()
            latest = (
                client.table("clinic_queue")
                .select("queue_number")
                .eq("clinic_id", cid)
                .gte("checked_in_at", f"{today}T00:00:00Z")
                .order("queue_number", desc=True)
                .limit(1)
                .execute()
                .data
                or []
            )
            next_num = (int(latest[0]["queue_number"]) + 1) if latest else 1

            queue_payload = {
                "clinic_id": cid,
                "patient_id": appt["patient_id"],
                "doctor_id": appt["doctor_id"],
                "appointment_id": aid,
                "queue_number": next_num,
                "status": "waiting",
                "priority": valid_priority,
            }
            q_resp = client.table("clinic_queue").insert(queue_payload).execute()
            q_rows = q_resp.data or []
            return {
                "ok": True,
                "appointment_id": aid,
                "queue_entry": q_rows[0] if q_rows else queue_payload,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def update_queue_status(
        queue_entry_id: str,
        status: str,
    ) -> dict[str, Any]:
        """Update a patient's status in the clinic queue.

        Args:
            queue_entry_id: ID of the `clinic_queue` entry.
            status: New queue status ("waiting", "in_triage", "with_doctor", or "done").

        Returns:
            Dictionary with `ok` and updated `queue_entry` (or `error`).
        """
        qid = queue_entry_id.strip()
        ctx.notify("update_queue_status", {"queue_entry_id": qid, "status": status})
        if not qid:
            return {"ok": False, "error": "queue_entry_id is required."}
        try:
            valid_status = validate_choice(status, QUEUE_STATUSES, "status")
            query = (
                ctx.get_client()
                .table("clinic_queue")
                .update({"status": valid_status})
                .eq("id", qid)
            )
            if ctx.user.clinic_id:
                query = query.eq("clinic_id", ctx.user.clinic_id)
            resp = query.execute()
            rows = resp.data or []
            if not rows:
                return {"ok": False, "error": f"Queue entry '{qid}' not found in this clinic."}
            return {"ok": True, "queue_entry": rows[0]}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def record_patient_vitals(
        patient_id: str,
        appointment_id: str = "",
        blood_pressure: str = "",
        heart_rate: int = 0,
        temperature_c: float = 0.0,
        oxygen_saturation: int = 0,
        weight_kg: float = 0.0,
        notes: str = "",
    ) -> dict[str, Any]:
        """Record triage vital signs for a patient.

        Args:
            patient_id: The patient's user/profile ID.
            appointment_id: Optional related appointment ID.
            blood_pressure: Optional blood pressure reading (e.g. "120/80").
            heart_rate: Optional heart rate in BPM (0 to omit).
            temperature_c: Optional body temperature in Celsius (0.0 to omit).
            oxygen_saturation: Optional SpO2 percentage (0 to omit).
            weight_kg: Optional weight in kilograms (0.0 to omit).
            notes: Optional triage notes.

        Returns:
            Dictionary with `ok` and the saved `vitals` record (or `error`).
        """
        pid = patient_id.strip()
        ctx.notify(
            "record_patient_vitals",
            {"patient_id": pid, "appointment_id": appointment_id},
        )
        if not pid:
            return {"ok": False, "error": "patient_id is required."}
        try:
            payload: dict[str, Any] = {
                "patient_id": pid,
                "recorded_by": ctx.user.user_id,
            }
            if ctx.user.clinic_id:
                payload["clinic_id"] = ctx.user.clinic_id
            if appointment_id.strip():
                payload["appointment_id"] = appointment_id.strip()
            if blood_pressure.strip():
                payload["blood_pressure"] = blood_pressure.strip()
            if heart_rate > 0:
                payload["heart_rate"] = int(heart_rate)
            if temperature_c > 0.0:
                payload["temperature_c"] = float(temperature_c)
            if oxygen_saturation > 0:
                payload["oxygen_saturation"] = int(oxygen_saturation)
            if weight_kg > 0.0:
                payload["weight_kg"] = float(weight_kg)
            if notes.strip():
                payload["notes"] = notes.strip()

            resp = ctx.get_client().table("patient_vitals").insert(payload).execute()
            rows = resp.data or []
            return {"ok": True, "vitals": rows[0] if rows else payload}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_clinic_queue_today(
        status: str = "",
        doctor_id: str = "",
        limit: int = 50,
    ) -> dict[str, Any]:
        """Get today's patient queue for the nurse's clinic.

        Args:
            status: Optional queue status filter ("waiting", "in_triage", "with_doctor", "done").
            doctor_id: Optional doctor ID to filter queue entries for a specific doctor.
            limit: Maximum number of queue entries to return (1-100).

        Returns:
            Dictionary with `ok`, `clinic_id`, `count`, and `queue` (or `error`).
        """
        ctx.notify(
            "get_clinic_queue_today",
            {"status": status, "doctor_id": doctor_id, "limit": limit},
        )
        try:
            today = datetime.now(timezone.utc).date().isoformat()
            query = (
                ctx.get_client()
                .table("clinic_queue")
                .select(
                    "id, clinic_id, appointment_id, patient_id, doctor_id, queue_number, status, priority, checked_in_at"
                )
                .gte("checked_in_at", f"{today}T00:00:00Z")
            )
            if ctx.user.clinic_id:
                query = query.eq("clinic_id", ctx.user.clinic_id)
            if doctor_id.strip():
                query = query.eq("doctor_id", doctor_id.strip())
            if status.strip():
                valid_status = validate_choice(status, QUEUE_STATUSES, "status")
                query = query.eq("status", valid_status)
            resp = query.order("queue_number", desc=False).limit(clamp_limit(limit)).execute()
            rows = resp.data or []
            return {
                "ok": True,
                "clinic_id": ctx.user.clinic_id,
                "count": len(rows),
                "queue": rows,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_clinic_appointments(
        date: str = "",
        doctor_id: str = "",
        status: str = "",
        limit: int = 50,
    ) -> dict[str, Any]:
        """Get appointments for the nurse's clinic.

        Args:
            date: Optional UTC date in YYYY-MM-DD format.
            doctor_id: Optional doctor ID to filter by.
            status: Optional appointment status filter ("scheduled", "checked_in", "completed", "cancelled").
            limit: Maximum number of appointments to return (1-100).

        Returns:
            Dictionary with `ok`, `count`, and `appointments` (or `error`).
        """
        ctx.notify(
            "get_clinic_appointments",
            {"date": date, "doctor_id": doctor_id, "status": status, "limit": limit},
        )
        try:
            query = (
                ctx.get_client()
                .table("appointments")
                .select("id, clinic_id, patient_id, doctor_id, scheduled_at, status, reason")
            )
            if ctx.user.clinic_id:
                query = query.eq("clinic_id", ctx.user.clinic_id)
            if doctor_id.strip():
                query = query.eq("doctor_id", doctor_id.strip())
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

    def get_patient_checkin_summary(patient_id: str) -> dict[str, Any]:
        """Get check-in profile, recent appointments, and latest vitals for a patient.

        Args:
            patient_id: The patient's user/profile ID.

        Returns:
            Dictionary with `ok`, `patient`, `recent_appointments`, and `latest_vitals`.
        """
        pid = patient_id.strip()
        ctx.notify("get_patient_checkin_summary", {"patient_id": pid})
        if not pid:
            return {"ok": False, "error": "patient_id is required."}
        try:
            client = ctx.get_client()
            profile_resp = (
                client.table("profiles")
                .select("id, full_name, date_of_birth, phone, allergies")
                .eq("id", pid)
                .limit(1)
                .execute()
            )
            appt_query = (
                client.table("appointments")
                .select("id, doctor_id, scheduled_at, status, reason")
                .eq("patient_id", pid)
            )
            if ctx.user.clinic_id:
                appt_query = appt_query.eq("clinic_id", ctx.user.clinic_id)
            appt_resp = appt_query.order("scheduled_at", desc=True).limit(5).execute()

            vitals_resp = (
                client.table("patient_vitals")
                .select(
                    "blood_pressure, heart_rate, temperature_c, oxygen_saturation, weight_kg, notes, recorded_at"
                )
                .eq("patient_id", pid)
                .order("recorded_at", desc=True)
                .limit(3)
                .execute()
            )

            profiles = profile_resp.data or []
            return {
                "ok": True,
                "patient": profiles[0] if profiles else None,
                "recent_appointments": appt_resp.data or [],
                "latest_vitals": vitals_resp.data or [],
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    return [
        schedule_appointment,
        reorder_appointment,
        reschedule_appointment,
        cancel_appointment,
        check_in_patient,
        update_queue_status,
        record_patient_vitals,
        get_clinic_queue_today,
        get_clinic_appointments,
        get_patient_checkin_summary,
    ]
