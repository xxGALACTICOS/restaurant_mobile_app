from __future__ import annotations

from datetime import datetime, timedelta
from typing import Any, Callable

from agent.tools.common import ToolContext, clamp_limit, validate_iso_date


def create_directory_tools(ctx: ToolContext) -> list[Callable[..., dict[str, Any]]]:
    """Shared clinic & doctor discovery tools safe for patients, nurses, and doctors."""

    def list_doctors(
        specialty: str = "",
        clinic_id: str = "",
        name_query: str = "",
        available_only: bool = False,
        limit: int = 20,
    ) -> dict[str, Any]:
        """List doctors in the system with optional specialty, clinic, name, and availability filters.

        Args:
            specialty: Optional medical specialty to filter by (e.g. "Cardiology", "Pediatrics").
            clinic_id: Optional clinic ID to filter doctors belonging to a specific clinic.
            name_query: Optional partial doctor name to search for.
            available_only: If True, return only doctors currently marked as available.
            limit: Maximum number of doctors to return (1-100).

        Returns:
            Dictionary with `ok`, `count`, and `doctors` (or `error`).
        """
        ctx.notify(
            "list_doctors",
            {
                "specialty": specialty,
                "clinic_id": clinic_id,
                "name_query": name_query,
                "available_only": available_only,
                "limit": limit,
            },
        )
        try:
            query = (
                ctx.get_client()
                .table("doctors")
                .select(
                    "id, full_name, specialty, clinic_id, is_available, consultation_fee, bio"
                )
            )
            if specialty.strip():
                query = query.ilike("specialty", f"%{specialty.strip()}%")
            if clinic_id.strip():
                query = query.eq("clinic_id", clinic_id.strip())
            if name_query.strip():
                query = query.ilike("full_name", f"%{name_query.strip()}%")
            if available_only:
                query = query.eq("is_available", True)

            resp = query.order("full_name", desc=False).limit(clamp_limit(limit)).execute()
            rows = resp.data or []
            return {"ok": True, "count": len(rows), "doctors": rows}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_doctor_feedbacks(
        doctor_id: str,
        limit: int = 20,
    ) -> dict[str, Any]:
        """Get patient ratings and feedback reviews for a specific doctor.

        Args:
            doctor_id: The doctor's ID.
            limit: Maximum number of feedback entries to return (1-100).

        Returns:
            Dictionary with `ok`, `doctor_id`, `review_count`, `average_rating`, and `feedbacks`.
        """
        did = doctor_id.strip()
        ctx.notify("get_doctor_feedbacks", {"doctor_id": did, "limit": limit})
        if not did:
            return {"ok": False, "error": "doctor_id is required."}
        try:
            resp = (
                ctx.get_client()
                .table("doctor_feedbacks")
                .select("id, doctor_id, rating, comment, created_at")
                .eq("doctor_id", did)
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
                "doctor_id": did,
                "review_count": len(rows),
                "average_rating": avg_rating,
                "feedbacks": rows,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def list_clinics(
        name_query: str = "",
        limit: int = 20,
    ) -> dict[str, Any]:
        """List clinics with their address, phone number, and working hours.

        Args:
            name_query: Optional partial clinic name to search for.
            limit: Maximum number of clinics to return (1-100).

        Returns:
            Dictionary with `ok`, `count`, and `clinics` (or `error`).
        """
        ctx.notify("list_clinics", {"name_query": name_query, "limit": limit})
        try:
            query = (
                ctx.get_client()
                .table("clinics")
                .select("id, name, address, phone, working_hours")
            )
            if name_query.strip():
                query = query.ilike("name", f"%{name_query.strip()}%")
            resp = query.order("name", desc=False).limit(clamp_limit(limit)).execute()
            rows = resp.data or []
            return {"ok": True, "count": len(rows), "clinics": rows}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_doctor_available_slots(
        doctor_id: str,
        date: str,
        slot_minutes: int = 30,
    ) -> dict[str, Any]:
        """Get available appointment time slots for a doctor on a specific UTC date.

        Args:
            doctor_id: The doctor's ID.
            date: Date in YYYY-MM-DD format.
            slot_minutes: Slot duration in minutes (default 30, clamped between 15 and 120).

        Returns:
            Dictionary with `ok`, `doctor_id`, `date`, `booked_times`, and `available_slots`.
        """
        did = doctor_id.strip()
        ctx.notify(
            "get_doctor_available_slots",
            {"doctor_id": did, "date": date, "slot_minutes": slot_minutes},
        )
        if not did:
            return {"ok": False, "error": "doctor_id is required."}
        try:
            day = validate_iso_date(date, "date")
            duration = max(15, min(int(slot_minutes), 120))

            booked_resp = (
                ctx.get_client()
                .table("appointments")
                .select("scheduled_at, status")
                .eq("doctor_id", did)
                .gte("scheduled_at", f"{day}T00:00:00Z")
                .lte("scheduled_at", f"{day}T23:59:59Z")
                .neq("status", "cancelled")
                .execute()
            )
            booked_rows = booked_resp.data or []
            booked_hhmm = set()
            booked_times: list[str] = []
            for row in booked_rows:
                raw_ts = row.get("scheduled_at") if isinstance(row, dict) else None
                if raw_ts:
                    booked_times.append(str(raw_ts))
                    try:
                        dt = datetime.fromisoformat(str(raw_ts).replace("Z", "+00:00"))
                        booked_hhmm.add(dt.strftime("%H:%M"))
                    except ValueError:
                        pass

            # Default clinic working window: 09:00 to 17:00 UTC
            cursor = datetime.strptime(f"{day} 09:00", "%Y-%m-%d %H:%M")
            end = datetime.strptime(f"{day} 17:00", "%Y-%m-%d %H:%M")
            available_slots: list[str] = []
            while cursor < end:
                hhmm = cursor.strftime("%H:%M")
                if hhmm not in booked_hhmm:
                    available_slots.append(cursor.strftime("%Y-%m-%dT%H:%M:00Z"))
                cursor += timedelta(minutes=duration)

            return {
                "ok": True,
                "doctor_id": did,
                "date": day,
                "booked_times": booked_times,
                "available_slots": available_slots,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    return [
        list_doctors,
        get_doctor_feedbacks,
        list_clinics,
        get_doctor_available_slots,
    ]
