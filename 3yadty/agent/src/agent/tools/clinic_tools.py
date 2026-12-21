from __future__ import annotations

from typing import Any, Callable

from agent.tools.common import (
    ACTIVE_APPOINTMENT_STATUSES,
    APPOINTMENTS_TABLE,
    CLINIC_PATIENTS_TABLE,
    CLINIC_SETTINGS_TABLE,
    CLINICS_TABLE,
    NOTIFICATIONS_TABLE,
    PROFILES_TABLE,
    REVIEWS_TABLE,
    TRANSACTION_TYPES,
    TRANSACTIONS_TABLE,
    WORKING_HOURS_TABLE,
    ToolContext,
    allocate_next_queue_number,
    clamp_limit,
    compute_rating_stats,
    default_clinic_settings,
    default_scheduled_time,
    ensure_clinic_patient,
    fetch_clinic_appointments_for_date,
    find_appointment_by_id_or_ref,
    format_clinic_summary,
    generate_reference,
    get_clinic_settings,
    normalize_period_id,
    notify_appointment_event,
    parse_iso_timestamp,
    parse_number,
    utc_now_iso,
    utc_today_iso,
    validate_appointment_status,
    validate_iso_date,
    validate_time_str,
)


def _upsert_clinic_settings(
    db: Any,
    clinic_id: int,
    patch: dict[str, Any],
) -> dict[str, Any]:
    existing_resp = (
        db.table(CLINIC_SETTINGS_TABLE)
        .select("*")
        .eq("clinic_id", clinic_id)
        .limit(1)
        .execute()
    )
    if existing_resp.data:
        upd = (
            db.table(CLINIC_SETTINGS_TABLE)
            .update(patch)
            .eq("clinic_id", clinic_id)
            .execute()
        )
        return upd.data[0] if upd.data else {**existing_resp.data[0], **patch}

    full_row = {**default_clinic_settings(clinic_id), **patch}
    ins = db.table(CLINIC_SETTINGS_TABLE).insert(full_row).execute()
    return ins.data[0] if ins.data else full_row


def _build_clinic_tool_map(ctx: ToolContext) -> dict[str, Callable[..., dict[str, Any]]]:
    """Build all clinic/doctor/nurse management tools scoped to `clinic_id`."""

    def get_my_clinic_overview() -> dict[str, Any]:
        """Get a complete overview of your clinic: profile, settings, working hours, ratings, patient count, and today's queue summary.

        Returns:
            Dictionary with `ok`, `clinic`, `settings`, `working_hours`, `rating_summary`,
            `total_patients`, `unread_notifications_count`, and `today_summary`.
        """
        ctx.notify("get_my_clinic_overview", {})
        try:
            cid = ctx.resolve_clinic_id()
            db = ctx.get_db()

            clinic_resp = (
                db.table(CLINICS_TABLE).select("*").eq("id", cid).limit(1).execute()
            )
            if not clinic_resp.data:
                return {"ok": False, "error": f"Clinic {cid} not found."}
            clinic_row = clinic_resp.data[0]

            cfg = get_clinic_settings(db, cid)
            wh_rows = sorted(
                db.table(WORKING_HOURS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .execute()
                .data
                or [],
                key=lambda w: int(w.get("weekday") or 0),
            )
            rev_rows = (
                db.table(REVIEWS_TABLE)
                .select("rating")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )
            rating_stats = compute_rating_stats(rev_rows)

            patients_rows = (
                db.table(CLINIC_PATIENTS_TABLE)
                .select("id")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )

            today = utc_today_iso()
            today_appts = fetch_clinic_appointments_for_date(db, cid, today)
            status_counts: dict[str, int] = {}
            for a in today_appts:
                st = str(a.get("status") or "pending").lower()
                status_counts[st] = status_counts.get(st, 0) + 1

            unread_notifs = (
                db.table(NOTIFICATIONS_TABLE)
                .select("id")
                .eq("recipient_id", ctx.user.user_id)
                .eq("is_read", False)
                .execute()
                .data
                or []
            )

            return {
                "ok": True,
                "clinic": format_clinic_summary(clinic_row, cfg, rating_stats),
                "settings": cfg,
                "working_hours": wh_rows,
                "rating_summary": rating_stats,
                "total_patients": len(patients_rows),
                "unread_notifications_count": len(unread_notifs),
                "today_summary": {
                    "date": today,
                    "total_appointments": len(today_appts),
                    "active_in_queue": sum(
                        status_counts.get(s, 0) for s in ACTIVE_APPOINTMENT_STATUSES
                    ),
                    "by_status": status_counts,
                },
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def update_clinic_profile(
        name: str = "",
        doctor_name: str = "",
        specialty: str = "",
        phone: str = "",
        address: str = "",
        area: str = "",
        price: float = -1.0,
    ) -> dict[str, Any]:
        """Update your clinic's public profile details (name, doctor name, specialty, phone, address, area, consultation price).

        Args:
            name: Optional new clinic name.
            doctor_name: Optional updated doctor name.
            specialty: Optional updated specialty.
            phone: Optional updated clinic phone number.
            address: Optional updated full address.
            area: Optional updated neighborhood/area.
            price: Optional updated consultation price (pass -1 to leave unchanged).

        Returns:
            Dictionary with `ok` and updated `clinic` (or `error`).
        """
        ctx.notify(
            "update_clinic_profile",
            {
                "name": name,
                "doctor_name": doctor_name,
                "specialty": specialty,
                "phone": phone,
                "area": area,
                "price": price,
            },
        )
        patch: dict[str, Any] = {}
        if name.strip():
            patch["name"] = name.strip()
        if doctor_name.strip():
            patch["doctor_name"] = doctor_name.strip()
        if specialty.strip():
            patch["specialty"] = specialty.strip()
        if phone.strip():
            patch["phone"] = phone.strip()
        if address.strip():
            patch["address"] = address.strip()
        if area.strip():
            patch["area"] = area.strip()
        if float(price) >= 0:
            patch["price"] = float(price)

        if not patch:
            return {"ok": False, "error": "Provide at least one profile field to update."}
        try:
            cid = ctx.resolve_clinic_id()
            db = ctx.get_db()
            upd = (
                db.table(CLINICS_TABLE)
                .update(patch)
                .eq("id", cid)
                .execute()
            )
            if upd.data:
                return {"ok": True, "clinic": upd.data[0]}
            check = (
                db.table(CLINICS_TABLE).select("*").eq("id", cid).limit(1).execute()
            )
            if not check.data:
                return {"ok": False, "error": f"Clinic {cid} not found."}
            return {"ok": True, "clinic": check.data[0]}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def update_clinic_closure(
        temporary_closure: bool,
        is_open: bool = True,
    ) -> dict[str, Any]:
        """Open or temporarily close the clinic for bookings.

        Args:
            temporary_closure: True to temporarily close the clinic, False to reopen it.
            is_open: Whether the clinic is generally open (defaults to True; forced False when temporary_closure is True if desired, or set explicitly).

        Returns:
            Dictionary with `ok`, `clinic_id`, and updated `settings`.
        """
        temp_flag = bool(temporary_closure)
        open_flag = False if temp_flag else bool(is_open)
        ctx.notify(
            "update_clinic_closure",
            {"temporary_closure": temp_flag, "is_open": open_flag},
        )
        try:
            cid = ctx.resolve_clinic_id()
            db = ctx.get_db()
            updated = _upsert_clinic_settings(
                db,
                cid,
                {"temporary_closure": temp_flag, "is_open": open_flag},
            )
            return {"ok": True, "clinic_id": cid, "settings": updated}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def update_clinic_settings(
        daily_limit: int = -1,
        average_visit_minutes: int = -1,
        break_start: str = "",
        break_end: str = "",
    ) -> dict[str, Any]:
        """Update clinic scheduling settings: daily booking limit, average visit duration, and break window.

        Args:
            daily_limit: New maximum daily appointments (pass -1 to leave unchanged).
            average_visit_minutes: Average duration per patient visit in minutes (pass -1 to leave unchanged).
            break_start: Break start time in HH:MM or HH:MM:SS (or "clear" to remove break; empty to keep unchanged).
            break_end: Break end time in HH:MM or HH:MM:SS (or "clear" to remove break; empty to keep unchanged).

        Returns:
            Dictionary with `ok`, `clinic_id`, and updated `settings`.
        """
        ctx.notify(
            "update_clinic_settings",
            {
                "daily_limit": daily_limit,
                "average_visit_minutes": average_visit_minutes,
                "break_start": break_start,
                "break_end": break_end,
            },
        )
        try:
            patch: dict[str, Any] = {}
            if int(daily_limit) >= 0:
                if int(daily_limit) == 0:
                    return {"ok": False, "error": "daily_limit must be at least 1."}
                patch["daily_limit"] = int(daily_limit)
            if int(average_visit_minutes) >= 0:
                if int(average_visit_minutes) == 0:
                    return {
                        "ok": False,
                        "error": "average_visit_minutes must be at least 1.",
                    }
                patch["average_visit_minutes"] = int(average_visit_minutes)
            if break_start.strip():
                if break_start.strip().lower() in {"none", "clear", "null"}:
                    patch["break_start"] = None
                else:
                    patch["break_start"] = validate_time_str(break_start, "break_start")
            if break_end.strip():
                if break_end.strip().lower() in {"none", "clear", "null"}:
                    patch["break_end"] = None
                else:
                    patch["break_end"] = validate_time_str(break_end, "break_end")

            if not patch:
                return {
                    "ok": False,
                    "error": "Provide at least one setting to update.",
                }

            cid = ctx.resolve_clinic_id()
            db = ctx.get_db()
            updated = _upsert_clinic_settings(db, cid, patch)
            return {"ok": True, "clinic_id": cid, "settings": updated}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def update_working_hours(
        weekday: int,
        enabled: bool,
        start_time: str = "13:00",
        end_time: str = "22:00",
    ) -> dict[str, Any]:
        """Set or update working hours for a specific day of the week (weekday 0..6).

        Args:
            weekday: Day index from 0 to 6 matching the clinic's `working_hours` table.
            enabled: True if the clinic works on this day, False if closed on this day.
            start_time: Opening time in HH:MM or HH:MM:SS (24-hour format).
            end_time: Closing time in HH:MM or HH:MM:SS (24-hour format).

        Returns:
            Dictionary with `ok`, `clinic_id`, and updated `working_day`.
        """
        ctx.notify(
            "update_working_hours",
            {
                "weekday": weekday,
                "enabled": enabled,
                "start_time": start_time,
                "end_time": end_time,
            },
        )
        if not isinstance(weekday, int) or isinstance(weekday, bool) or not (0 <= weekday <= 6):
            return {"ok": False, "error": "weekday must be an integer between 0 and 6."}
        try:
            start_norm = validate_time_str(start_time, "start_time")
            end_norm = validate_time_str(end_time, "end_time")
            if enabled and start_norm >= end_norm:
                return {
                    "ok": False,
                    "error": "start_time must be earlier than end_time.",
                }
            cid = ctx.resolve_clinic_id()
            db = ctx.get_db()

            existing = (
                db.table(WORKING_HOURS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .eq("weekday", weekday)
                .limit(1)
                .execute()
                .data
                or []
            )
            payload = {
                "enabled": bool(enabled),
                "start_time": start_norm,
                "end_time": end_norm,
            }
            if existing:
                upd = (
                    db.table(WORKING_HOURS_TABLE)
                    .update(payload)
                    .eq("clinic_id", cid)
                    .eq("weekday", weekday)
                    .execute()
                )
                row = upd.data[0] if upd.data else {**existing[0], **payload}
            else:
                full_row = {"clinic_id": cid, "weekday": weekday, **payload}
                ins = db.table(WORKING_HOURS_TABLE).insert(full_row).execute()
                row = ins.data[0] if ins.data else full_row

            return {"ok": True, "clinic_id": cid, "working_day": row}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_clinic_appointments(
        date: str = "",
        date_from: str = "",
        date_to: str = "",
        status: str = "",
        period_id: str = "",
        source: str = "",
        limit: int = 50,
    ) -> dict[str, Any]:
        """List appointments for your clinic with optional date, range, status, period, and source filters.

        Args:
            date: Optional exact date filter in YYYY-MM-DD format.
            date_from: Optional start date (inclusive) in YYYY-MM-DD format.
            date_to: Optional end date (inclusive) in YYYY-MM-DD format.
            status: Optional status filter (pending, confirmed, checked_in, in_progress, completed, cancelled).
            period_id: Optional period filter (morning, evening, night).
            source: Optional source filter ("online" or "manual").
            limit: Maximum number of appointments to return (1-100).

        Returns:
            Dictionary with `ok`, `clinic_id`, `count`, and `appointments`.
        """
        ctx.notify(
            "get_clinic_appointments",
            {
                "date": date,
                "date_from": date_from,
                "date_to": date_to,
                "status": status,
                "period_id": period_id,
                "source": source,
                "limit": limit,
            },
        )
        try:
            cid = ctx.resolve_clinic_id()
            exact_date = validate_iso_date(date, "date") if date.strip() else ""
            d_from = validate_iso_date(date_from, "date_from") if date_from.strip() else ""
            d_to = validate_iso_date(date_to, "date_to") if date_to.strip() else ""
            valid_status = (
                validate_appointment_status(status, "status") if status.strip() else ""
            )
            valid_period = normalize_period_id(period_id) if period_id.strip() else ""
            source_q = source.strip().lower()

            db = ctx.get_db()
            rows = (
                db.table(APPOINTMENTS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )

            filtered: list[dict[str, Any]] = []
            for row in rows:
                adate = str(row.get("appointment_date") or "")
                if exact_date and adate != exact_date:
                    continue
                if d_from and adate < d_from:
                    continue
                if d_to and adate > d_to:
                    continue
                if valid_status and str(row.get("status") or "").lower() != valid_status:
                    continue
                if valid_period and str(row.get("period_id") or "").lower() != valid_period:
                    continue
                if source_q and str(row.get("source") or "").lower() != source_q:
                    continue
                filtered.append(row)

            filtered.sort(
                key=lambda r: (
                    str(r.get("appointment_date") or ""),
                    int(r.get("queue_number") or 0),
                )
            )
            limited = filtered[: clamp_limit(limit)]
            return {
                "ok": True,
                "clinic_id": cid,
                "count": len(limited),
                "appointments": limited,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_clinic_queue(
        date: str = "",
        period_id: str = "",
        include_completed: bool = False,
        limit: int = 50,
    ) -> dict[str, Any]:
        """Get the ordered live patient queue for your clinic on a date (defaults to today UTC).

        Args:
            date: Optional date in YYYY-MM-DD format (defaults to today UTC).
            period_id: Optional period filter (morning, evening, night).
            include_completed: If True, also include completed appointments.
            limit: Maximum number of queue entries to return (1-100).

        Returns:
            Dictionary with `ok`, `clinic_id`, `date`, queue stats, and ordered `queue`.
        """
        ctx.notify(
            "get_clinic_queue",
            {
                "date": date,
                "period_id": period_id,
                "include_completed": include_completed,
                "limit": limit,
            },
        )
        try:
            cid = ctx.resolve_clinic_id()
            day = validate_iso_date(date, "date") if date.strip() else utc_today_iso()
            valid_period = normalize_period_id(period_id) if period_id.strip() else ""

            db = ctx.get_db()
            cfg = get_clinic_settings(db, cid)
            avg_minutes = int(cfg.get("average_visit_minutes") or 10)
            all_appts = fetch_clinic_appointments_for_date(db, cid, day)

            if valid_period:
                all_appts = [
                    a
                    for a in all_appts
                    if str(a.get("period_id") or "").lower() == valid_period
                ]

            allowed_statuses = (
                ACTIVE_APPOINTMENT_STATUSES | {"completed"}
                if include_completed
                else ACTIVE_APPOINTMENT_STATUSES
            )

            in_progress_entry = next(
                (a for a in all_appts if str(a.get("status") or "").lower() == "in_progress"),
                None,
            )
            completed_count = sum(
                1 for a in all_appts if str(a.get("status") or "").lower() == "completed"
            )
            cancelled_count = sum(
                1 for a in all_appts if str(a.get("status") or "").lower() == "cancelled"
            )

            queue_rows: list[dict[str, Any]] = []
            waiting_pos = 0
            for row in all_appts:
                st = str(row.get("status") or "pending").lower()
                if st not in allowed_statuses:
                    continue
                entry = dict(row)
                if st in ACTIVE_APPOINTMENT_STATUSES:
                    if st == "in_progress":
                        entry["estimated_wait_minutes"] = 0
                    else:
                        entry["estimated_wait_minutes"] = waiting_pos * avg_minutes
                    waiting_pos += 1
                queue_rows.append(entry)

            limited = queue_rows[: clamp_limit(limit)]
            return {
                "ok": True,
                "clinic_id": cid,
                "date": day,
                "average_visit_minutes": avg_minutes,
                "active_count": waiting_pos,
                "completed_count": completed_count,
                "cancelled_count": cancelled_count,
                "in_progress_patient": in_progress_entry,
                "count": len(limited),
                "queue": limited,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def create_manual_appointment(
        patient_name: str,
        phone: str,
        date: str,
        period_id: str,
        category: str = "consultation",
        notes: str = "",
        visit_price: float = -1.0,
        email: str = "",
    ) -> dict[str, Any]:
        """Create a manual / walk-in or staff-scheduled appointment for your clinic.

        Automatically links or creates a record in `clinic_patients` and assigns the next queue number.

        Args:
            patient_name: Patient's full name.
            phone: Patient's phone number.
            date: Appointment date in YYYY-MM-DD format.
            period_id: Shift/period ("morning", "evening", or "night" — Arabic labels accepted).
            category: Visit category (default: "consultation", e.g. "follow_up").
            notes: Optional visit notes or reason.
            visit_price: Optional custom price override (pass -1 to use clinic's default price).
            email: Optional patient email to store in `clinic_patients`.

        Returns:
            Dictionary with `ok`, `appointment`, and `clinic_patient` (or `error`).
        """
        pname = patient_name.strip()
        pphone = phone.strip()
        ctx.notify(
            "create_manual_appointment",
            {
                "patient_name": pname,
                "phone": pphone,
                "date": date,
                "period_id": period_id,
                "category": category,
            },
        )
        if not pname:
            return {"ok": False, "error": "patient_name is required."}
        try:
            cid = ctx.resolve_clinic_id()
            day = validate_iso_date(date, "date")
            period = normalize_period_id(period_id)
            cat = category.strip().lower() or "consultation"
            db = ctx.get_db()

            clinic_resp = (
                db.table(CLINICS_TABLE).select("*").eq("id", cid).limit(1).execute()
            )
            clinic = clinic_resp.data[0] if clinic_resp.data else {}
            resolved_price = (
                float(visit_price)
                if float(visit_price) >= 0
                else (parse_number(clinic.get("price")) or 0.0)
            )

            clinic_patient = ensure_clinic_patient(
                db,
                clinic_id=cid,
                full_name=pname,
                phone=pphone,
                email=email.strip() or None,
                patient_profile_id=None,
            )

            existing = fetch_clinic_appointments_for_date(db, cid, day)
            queue_number = allocate_next_queue_number(existing)
            scheduled_time = default_scheduled_time(period)

            payload: dict[str, Any] = {
                "reference": generate_reference(),
                "clinic_id": cid,
                "patient_profile_id": (
                    clinic_patient.get("patient_profile_id") if clinic_patient else None
                ),
                "clinic_patient_id": clinic_patient["id"] if clinic_patient else None,
                "patient_name": pname,
                "phone": pphone,
                "appointment_date": day,
                "period_id": period,
                "scheduled_time": scheduled_time,
                "queue_number": queue_number,
                "source": "manual",
                "status": "pending",
                "category": cat,
                "notes": notes.strip(),
                "visit_price": resolved_price,
            }
            inserted = db.table(APPOINTMENTS_TABLE).insert(payload).execute()
            created = inserted.data[0] if inserted.data else payload

            notify_appointment_event(
                db,
                status="pending",
                queue_number=queue_number,
                appointment_date=day,
                patient_profile_id=payload.get("patient_profile_id"),
                clinic_owner_id=clinic.get("owner_id"),
            )

            return {
                "ok": True,
                "appointment": created,
                "clinic_patient": clinic_patient,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def update_appointment_status(
        appointment_id_or_ref: str,
        status: str,
        notes: str = "",
    ) -> dict[str, Any]:
        """Update the lifecycle status of an appointment in your clinic.

        Automatically records `started_at` when moving to `in_progress` and `completed_at`
        when moving to `completed`, and dispatches notifications.

        Args:
            appointment_id_or_ref: Appointment UUID (`id`) or `reference`.
            status: New status (pending, confirmed, checked_in, in_progress, completed, cancelled).
            notes: Optional notes to save on the appointment (leave empty to keep existing notes).

        Returns:
            Dictionary with `ok` and the updated `appointment` (or `error`).
        """
        ident = appointment_id_or_ref.strip()
        ctx.notify(
            "update_appointment_status",
            {"appointment_id_or_ref": ident, "status": status},
        )
        if not ident:
            return {"ok": False, "error": "appointment_id_or_ref is required."}
        try:
            cid = ctx.resolve_clinic_id()
            valid_status = validate_appointment_status(status, "status")
            db = ctx.get_db()

            existing = find_appointment_by_id_or_ref(db, ident, clinic_id=cid)
            if not existing:
                return {
                    "ok": False,
                    "error": f"Appointment '{ident}' not found in clinic {cid}.",
                }

            patch: dict[str, Any] = {"status": valid_status}
            if notes.strip():
                patch["notes"] = notes.strip()
            now_iso = utc_now_iso()
            if valid_status == "in_progress" and not existing.get("started_at"):
                patch["started_at"] = now_iso
            if valid_status == "completed":
                if not existing.get("started_at"):
                    patch["started_at"] = now_iso
                patch["completed_at"] = now_iso

            upd = (
                db.table(APPOINTMENTS_TABLE)
                .update(patch)
                .eq("id", existing["id"])
                .eq("clinic_id", cid)
                .execute()
            )
            updated = upd.data[0] if upd.data else {**existing, **patch}

            clinic_resp = (
                db.table(CLINICS_TABLE)
                .select("owner_id")
                .eq("id", cid)
                .limit(1)
                .execute()
            )
            owner_id = clinic_resp.data[0].get("owner_id") if clinic_resp.data else None
            notify_appointment_event(
                db,
                status=valid_status,
                queue_number=int(existing.get("queue_number") or 0),
                appointment_date=str(existing.get("appointment_date") or ""),
                patient_profile_id=existing.get("patient_profile_id"),
                clinic_owner_id=owner_id,
            )

            return {"ok": True, "appointment": updated}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def update_appointment_notes(
        appointment_id_or_ref: str,
        notes: str,
        append: bool = False,
    ) -> dict[str, Any]:
        """Add or update clinical/visit notes on an appointment in your clinic.

        Args:
            appointment_id_or_ref: Appointment UUID (`id`) or `reference`.
            notes: Clinical or visit notes to store.
            append: If True, append to existing notes on a new line instead of replacing.

        Returns:
            Dictionary with `ok` and the updated `appointment` (or `error`).
        """
        ident = appointment_id_or_ref.strip()
        ctx.notify(
            "update_appointment_notes",
            {"appointment_id_or_ref": ident, "append": append},
        )
        if not ident or not notes.strip():
            return {
                "ok": False,
                "error": "Both appointment_id_or_ref and notes are required.",
            }
        try:
            cid = ctx.resolve_clinic_id()
            db = ctx.get_db()
            existing = find_appointment_by_id_or_ref(db, ident, clinic_id=cid)
            if not existing:
                return {
                    "ok": False,
                    "error": f"Appointment '{ident}' not found in clinic {cid}.",
                }

            new_notes = notes.strip()
            if append and str(existing.get("notes") or "").strip():
                new_notes = f"{str(existing['notes']).strip()}\n{new_notes}"

            upd = (
                db.table(APPOINTMENTS_TABLE)
                .update({"notes": new_notes})
                .eq("id", existing["id"])
                .eq("clinic_id", cid)
                .execute()
            )
            updated = upd.data[0] if upd.data else {**existing, "notes": new_notes}
            return {"ok": True, "appointment": updated}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def reschedule_appointment(
        appointment_id_or_ref: str,
        new_date: str,
        new_period_id: str = "",
        reason: str = "",
    ) -> dict[str, Any]:
        """Reschedule an appointment in your clinic to a new date and/or shift period.

        Args:
            appointment_id_or_ref: Appointment UUID (`id`) or `reference`.
            new_date: Target date in YYYY-MM-DD format.
            new_period_id: Optional new period ("morning", "evening", "night"; keeps existing if empty).
            reason: Optional note explaining why it was rescheduled.

        Returns:
            Dictionary with `ok` and the updated `appointment` (or `error`).
        """
        ident = appointment_id_or_ref.strip()
        ctx.notify(
            "reschedule_appointment",
            {
                "appointment_id_or_ref": ident,
                "new_date": new_date,
                "new_period_id": new_period_id,
                "reason": reason,
            },
        )
        if not ident:
            return {"ok": False, "error": "appointment_id_or_ref is required."}
        try:
            cid = ctx.resolve_clinic_id()
            target_day = validate_iso_date(new_date, "new_date")
            db = ctx.get_db()

            existing = find_appointment_by_id_or_ref(db, ident, clinic_id=cid)
            if not existing:
                return {
                    "ok": False,
                    "error": f"Appointment '{ident}' not found in clinic {cid}.",
                }
            if str(existing.get("status") or "").lower() == "completed":
                return {
                    "ok": False,
                    "error": "Cannot reschedule a completed appointment.",
                }

            patch: dict[str, Any] = {
                "appointment_date": target_day,
                "status": "pending",
            }
            if new_period_id.strip():
                period = normalize_period_id(new_period_id)
                patch["period_id"] = period
                patch["scheduled_time"] = default_scheduled_time(period)

            if str(existing.get("appointment_date") or "") != target_day:
                existing_on_new = fetch_clinic_appointments_for_date(db, cid, target_day)
                patch["queue_number"] = allocate_next_queue_number(existing_on_new)

            if reason.strip():
                prev_notes = str(existing.get("notes") or "").strip()
                note_line = f"Rescheduled: {reason.strip()}"
                patch["notes"] = f"{prev_notes}\n{note_line}".strip()

            upd = (
                db.table(APPOINTMENTS_TABLE)
                .update(patch)
                .eq("id", existing["id"])
                .eq("clinic_id", cid)
                .execute()
            )
            updated = upd.data[0] if upd.data else {**existing, **patch}
            return {"ok": True, "appointment": updated}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def reorder_queue_appointment(
        appointment_id_or_ref: str,
        new_queue_number: int,
    ) -> dict[str, Any]:
        """Move an active appointment to a new 1-based queue position on its date and shift others.

        Args:
            appointment_id_or_ref: Appointment UUID (`id`) or `reference` to move.
            new_queue_number: Desired 1-based queue position (e.g. 1 for next up).

        Returns:
            Dictionary with `ok`, `moved_appointment_id`, `date`, `new_queue_number`, and updated `queue`.
        """
        ident = appointment_id_or_ref.strip()
        ctx.notify(
            "reorder_queue_appointment",
            {"appointment_id_or_ref": ident, "new_queue_number": new_queue_number},
        )
        if not ident:
            return {"ok": False, "error": "appointment_id_or_ref is required."}
        if int(new_queue_number) < 1:
            return {"ok": False, "error": "new_queue_number must be at least 1."}
        try:
            cid = ctx.resolve_clinic_id()
            db = ctx.get_db()
            target = find_appointment_by_id_or_ref(db, ident, clinic_id=cid)
            if not target:
                return {
                    "ok": False,
                    "error": f"Appointment '{ident}' not found in clinic {cid}.",
                }
            if str(target.get("status") or "").lower() not in ACTIVE_APPOINTMENT_STATUSES:
                return {
                    "ok": False,
                    "error": f"Appointment '{ident}' is not active (status={target.get('status')}).",
                }

            day = str(target["appointment_date"])
            day_appts = fetch_clinic_appointments_for_date(db, cid, day)
            active = [
                a
                for a in day_appts
                if str(a.get("status") or "").lower() in ACTIVE_APPOINTMENT_STATUSES
            ]
            non_active_nums = {
                int(a.get("queue_number") or 0)
                for a in day_appts
                if str(a.get("status") or "").lower() not in ACTIVE_APPOINTMENT_STATUSES
                and int(a.get("queue_number") or 0) > 0
            }
            target_id = str(target["id"])
            others = [a for a in active if str(a["id"]) != target_id]
            target_idx = min(int(new_queue_number) - 1, len(others))
            reordered = others[:target_idx] + [target] + others[target_idx:]

            # Preserve existing active queue slots and never collide with completed/cancelled slots.
            slots = sorted(
                {
                    int(a.get("queue_number") or 0)
                    for a in active
                    if int(a.get("queue_number") or 0) > 0
                    and int(a.get("queue_number") or 0) not in non_active_nums
                }
            )
            candidate = 1
            while len(slots) < len(reordered):
                if candidate not in non_active_nums and candidate not in slots:
                    slots.append(candidate)
                candidate += 1
            slots.sort()

            updated_queue: list[dict[str, Any]] = []
            for slot, entry in zip(slots, reordered):
                db.table(APPOINTMENTS_TABLE).update({"queue_number": slot}).eq(
                    "id", entry["id"]
                ).eq("clinic_id", cid).execute()
                merged = dict(entry)
                merged["queue_number"] = slot
                updated_queue.append(merged)

            return {
                "ok": True,
                "moved_appointment_id": target_id,
                "date": day,
                "new_queue_number": slots[target_idx],
                "queue": updated_queue,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def cancel_clinic_appointment(
        appointment_id_or_ref: str,
        reason: str = "",
    ) -> dict[str, Any]:
        """Cancel an appointment belonging to your clinic and notify the patient if registered.

        Args:
            appointment_id_or_ref: Appointment UUID (`id`) or `reference`.
            reason: Optional cancellation reason.

        Returns:
            Dictionary with `ok` and the updated `appointment` (or `error`).
        """
        ident = appointment_id_or_ref.strip()
        ctx.notify(
            "cancel_clinic_appointment",
            {"appointment_id_or_ref": ident, "reason": reason},
        )
        if not ident:
            return {"ok": False, "error": "appointment_id_or_ref is required."}
        try:
            cid = ctx.resolve_clinic_id()
            db = ctx.get_db()
            existing = find_appointment_by_id_or_ref(db, ident, clinic_id=cid)
            if not existing:
                return {
                    "ok": False,
                    "error": f"Appointment '{ident}' not found in clinic {cid}.",
                }
            if str(existing.get("status") or "").lower() == "completed":
                return {
                    "ok": False,
                    "error": "Cannot cancel an appointment that is already completed.",
                }

            patch: dict[str, Any] = {"status": "cancelled"}
            if reason.strip():
                prev_notes = str(existing.get("notes") or "").strip()
                cancel_line = f"Cancelled by clinic: {reason.strip()}"
                patch["notes"] = f"{prev_notes}\n{cancel_line}".strip()

            upd = (
                db.table(APPOINTMENTS_TABLE)
                .update(patch)
                .eq("id", existing["id"])
                .eq("clinic_id", cid)
                .execute()
            )
            updated = upd.data[0] if upd.data else {**existing, **patch}

            clinic_resp = (
                db.table(CLINICS_TABLE)
                .select("owner_id")
                .eq("id", cid)
                .limit(1)
                .execute()
            )
            owner_id = clinic_resp.data[0].get("owner_id") if clinic_resp.data else None
            notify_appointment_event(
                db,
                status="cancelled",
                queue_number=int(existing.get("queue_number") or 0),
                appointment_date=str(existing.get("appointment_date") or ""),
                patient_profile_id=existing.get("patient_profile_id"),
                clinic_owner_id=owner_id,
            )

            return {"ok": True, "appointment": updated}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def list_clinic_patients(
        query: str = "",
        limit: int = 30,
    ) -> dict[str, Any]:
        """List or search your clinic's patient roster (`clinic_patients`) with visit counts and spend summary.

        Args:
            query: Optional partial name, phone, or email to filter patients.
            limit: Maximum number of patients to return (1-100).

        Returns:
            Dictionary with `ok`, `clinic_id`, `count`, and `patients`.
        """
        q = query.strip().lower()
        ctx.notify("list_clinic_patients", {"query": query, "limit": limit})
        try:
            cid = ctx.resolve_clinic_id()
            db = ctx.get_db()
            patients = (
                db.table(CLINIC_PATIENTS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )
            appts = (
                db.table(APPOINTMENTS_TABLE)
                .select("clinic_patient_id, patient_profile_id, phone, appointment_date, status, visit_price")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )

            enriched: list[dict[str, Any]] = []
            for p in patients:
                if q:
                    haystack = " ".join(
                        str(p.get(k) or "")
                        for k in ("id", "full_name", "phone", "email", "patient_profile_id")
                    ).lower()
                    if q not in haystack:
                        continue

                pid = str(p.get("id") or "")
                prof_id = str(p.get("patient_profile_id") or "")
                p_phone = str(p.get("phone") or "").strip()

                p_appts = [
                    a
                    for a in appts
                    if (pid and str(a.get("clinic_patient_id") or "") == pid)
                    or (prof_id and str(a.get("patient_profile_id") or "") == prof_id)
                    or (p_phone and str(a.get("phone") or "").strip() == p_phone)
                ]
                completed = [
                    a for a in p_appts if str(a.get("status") or "").lower() == "completed"
                ]
                dates = sorted(
                    (str(a.get("appointment_date") or "") for a in p_appts if a.get("appointment_date")),
                    reverse=True,
                )
                total_spend = round(
                    sum(parse_number(a.get("visit_price")) or 0.0 for a in completed), 2
                )

                enriched.append(
                    {
                        **p,
                        "is_registered_app_user": bool(p.get("patient_profile_id")),
                        "total_appointments": len(p_appts),
                        "completed_visits": len(completed),
                        "last_visit_date": dates[0] if dates else None,
                        "total_spend": total_spend,
                    }
                )

            enriched.sort(
                key=lambda p: (
                    str(p.get("last_visit_date") or ""),
                    str(p.get("created_at") or ""),
                ),
                reverse=True,
            )
            limited = enriched[: clamp_limit(limit)]
            return {
                "ok": True,
                "clinic_id": cid,
                "count": len(limited),
                "patients": limited,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_patient_history(
        query: str,
        limit: int = 20,
    ) -> dict[str, Any]:
        """Look up a patient at your clinic by name, phone, email, or ID and return their full visit history, notes, spend, and reviews.

        Args:
            query: Patient name, phone number, email, `clinic_patient_id`, `patient_profile_id`, or appointment reference.
            limit: Maximum number of appointments/patients to return (1-100).

        Returns:
            Dictionary with `ok`, `clinic_id`, `matched_patients`, `appointments`, `summary`, and `reviews`.
        """
        q = query.strip()
        ctx.notify("get_patient_history", {"query": q, "limit": limit})
        if not q:
            return {"ok": False, "error": "query is required."}
        try:
            cid = ctx.resolve_clinic_id()
            q_lower = q.lower()
            cap = clamp_limit(limit)
            db = ctx.get_db()

            roster = (
                db.table(CLINIC_PATIENTS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )
            matched_patients: list[dict[str, Any]] = []
            matched_cp_ids: set[str] = set()
            matched_profile_ids: set[str] = set()
            matched_phones: set[str] = set()

            for p in roster:
                haystack = " ".join(
                    str(p.get(k) or "")
                    for k in ("id", "full_name", "phone", "email", "patient_profile_id")
                ).lower()
                if q_lower in haystack:
                    matched_patients.append(p)
                    if p.get("id"):
                        matched_cp_ids.add(str(p["id"]))
                    if p.get("patient_profile_id"):
                        matched_profile_ids.add(str(p["patient_profile_id"]))
                    if p.get("phone"):
                        matched_phones.add(str(p["phone"]).strip())

            appts = (
                db.table(APPOINTMENTS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )
            matched_appts: list[dict[str, Any]] = []
            for a in appts:
                a_cp = str(a.get("clinic_patient_id") or "")
                a_prof = str(a.get("patient_profile_id") or "")
                a_phone = str(a.get("phone") or "").strip()
                a_name = str(a.get("patient_name") or "").lower()
                a_ref = str(a.get("reference") or "").lower()
                a_id = str(a.get("id") or "").lower()
                if (
                    (a_cp and a_cp in matched_cp_ids)
                    or (a_prof and a_prof in matched_profile_ids)
                    or (a_phone and a_phone in matched_phones)
                    or q_lower in a_name
                    or q_lower in a_phone.lower()
                    or q_lower in a_ref
                    or q_lower == a_id
                ):
                    matched_appts.append(a)
                    if a_prof:
                        matched_profile_ids.add(a_prof)

            matched_appts.sort(
                key=lambda r: (
                    str(r.get("appointment_date") or ""),
                    int(r.get("queue_number") or 0),
                ),
                reverse=True,
            )

            # Find any reviews left by this patient for this clinic
            clinic_reviews = (
                db.table(REVIEWS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )
            appt_ids = {str(a.get("id") or "") for a in matched_appts}
            patient_reviews = [
                r
                for r in clinic_reviews
                if (r.get("patient_id") and str(r["patient_id"]) in matched_profile_ids)
                or (r.get("appointment_id") and str(r["appointment_id"]) in appt_ids)
            ]

            completed_appts = [
                a for a in matched_appts if str(a.get("status") or "").lower() == "completed"
            ]
            cancelled_appts = [
                a for a in matched_appts if str(a.get("status") or "").lower() == "cancelled"
            ]
            total_spend = round(
                sum(parse_number(a.get("visit_price")) or 0.0 for a in completed_appts),
                2,
            )

            return {
                "ok": True,
                "clinic_id": cid,
                "matched_patients": matched_patients[:cap],
                "appointments": matched_appts[:cap],
                "reviews": patient_reviews[:cap],
                "summary": {
                    "total_appointments": len(matched_appts),
                    "completed_visits": len(completed_appts),
                    "cancelled_visits": len(cancelled_appts),
                    "total_spend": total_spend,
                    "reviews_count": len(patient_reviews),
                },
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def add_or_update_clinic_patient(
        full_name: str,
        phone: str = "",
        email: str = "",
        clinic_patient_id: str = "",
    ) -> dict[str, Any]:
        """Add a new patient to your clinic's roster (`clinic_patients`) or update an existing patient's contact info.

        Args:
            full_name: Patient's full name.
            phone: Patient's phone number.
            email: Optional patient email address.
            clinic_patient_id: Optional existing `clinic_patients.id` UUID to update (leave empty to create new).

        Returns:
            Dictionary with `ok`, `action` ("created" or "updated"), and `patient`.
        """
        fname = full_name.strip()
        pphone = phone.strip()
        pemail = email.strip()
        cpid = clinic_patient_id.strip()
        ctx.notify(
            "add_or_update_clinic_patient",
            {"full_name": fname, "phone": pphone, "clinic_patient_id": cpid},
        )
        if not fname and not cpid:
            return {"ok": False, "error": "full_name is required when creating a patient."}
        try:
            cid = ctx.resolve_clinic_id()
            db = ctx.get_db()
            if cpid:
                existing = (
                    db.table(CLINIC_PATIENTS_TABLE)
                    .select("*")
                    .eq("id", cpid)
                    .eq("clinic_id", cid)
                    .limit(1)
                    .execute()
                    .data
                    or []
                )
                if not existing:
                    return {
                        "ok": False,
                        "error": f"Patient '{cpid}' not found in clinic {cid}.",
                    }
                patch: dict[str, Any] = {}
                if fname:
                    patch["full_name"] = fname
                if pphone:
                    patch["phone"] = pphone
                if pemail:
                    patch["email"] = pemail
                if not patch:
                    return {"ok": False, "error": "Provide at least one field to update."}
                upd = (
                    db.table(CLINIC_PATIENTS_TABLE)
                    .update(patch)
                    .eq("id", cpid)
                    .eq("clinic_id", cid)
                    .execute()
                )
                row = upd.data[0] if upd.data else {**existing[0], **patch}
                return {"ok": True, "action": "updated", "patient": row}

            payload: dict[str, Any] = {
                "clinic_id": cid,
                "full_name": fname,
                "phone": pphone or None,
                "email": pemail or None,
                "patient_profile_id": None,
            }
            ins = db.table(CLINIC_PATIENTS_TABLE).insert(payload).execute()
            row = ins.data[0] if ins.data else payload
            return {"ok": True, "action": "created", "patient": row}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_clinic_analytics(
        date_from: str = "",
        date_to: str = "",
    ) -> dict[str, Any]:
        """Get a comprehensive operational, clinical, financial, and patient-satisfaction analytics report for your clinic.

        Args:
            date_from: Optional start date (inclusive, YYYY-MM-DD). Omit for all time.
            date_to: Optional end date (inclusive, YYYY-MM-DD). Omit for all time.

        Returns:
            Dictionary with `ok`, `clinic_id`, `date_range`, `appointments_summary`,
            `average_actual_visit_minutes`, `financial_summary`, `patient_summary`, and `rating_summary`.
        """
        ctx.notify(
            "get_clinic_analytics",
            {"date_from": date_from, "date_to": date_to},
        )
        try:
            cid = ctx.resolve_clinic_id()
            d_from = validate_iso_date(date_from, "date_from") if date_from.strip() else ""
            d_to = validate_iso_date(date_to, "date_to") if date_to.strip() else ""
            db = ctx.get_db()

            appts_all = (
                db.table(APPOINTMENTS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )
            appts = [
                a
                for a in appts_all
                if (not d_from or str(a.get("appointment_date") or "") >= d_from)
                and (not d_to or str(a.get("appointment_date") or "") <= d_to)
            ]

            by_status: dict[str, int] = {}
            by_source: dict[str, int] = {}
            by_period: dict[str, int] = {}
            by_category: dict[str, int] = {}
            visit_durations_min: list[float] = []
            completed_revenue = 0.0

            for a in appts:
                st = str(a.get("status") or "pending").lower()
                by_status[st] = by_status.get(st, 0) + 1
                src = str(a.get("source") or "unknown").lower()
                by_source[src] = by_source.get(src, 0) + 1
                per = str(a.get("period_id") or "unspecified").lower()
                by_period[per] = by_period.get(per, 0) + 1
                cat = str(a.get("category") or "consultation").lower()
                by_category[cat] = by_category.get(cat, 0) + 1

                if st == "completed":
                    completed_revenue += parse_number(a.get("visit_price")) or 0.0
                    started = parse_iso_timestamp(a.get("started_at"))
                    ended = parse_iso_timestamp(a.get("completed_at"))
                    if started and ended and ended >= started:
                        visit_durations_min.append(
                            (ended - started).total_seconds() / 60.0
                        )

            total_appts = len(appts)
            completed_count = by_status.get("completed", 0)
            cancelled_count = by_status.get("cancelled", 0)
            completion_rate = (
                round((completed_count / total_appts) * 100, 1) if total_appts else 0.0
            )
            cancellation_rate = (
                round((cancelled_count / total_appts) * 100, 1) if total_appts else 0.0
            )
            avg_duration = (
                round(sum(visit_durations_min) / len(visit_durations_min), 1)
                if visit_durations_min
                else None
            )

            # Financial transactions
            tx_all = (
                db.table(TRANSACTIONS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )
            txs = [
                t
                for t in tx_all
                if (not d_from or str(t.get("transaction_date") or "") >= d_from)
                and (not d_to or str(t.get("transaction_date") or "") <= d_to)
            ]
            total_income = round(
                sum(
                    parse_number(t.get("amount")) or 0.0
                    for t in txs
                    if str(t.get("type") or "").lower() == "income"
                ),
                2,
            )
            total_expense = round(
                sum(
                    parse_number(t.get("amount")) or 0.0
                    for t in txs
                    if str(t.get("type") or "").lower() == "expense"
                ),
                2,
            )

            # Patients & Reviews
            patients = (
                db.table(CLINIC_PATIENTS_TABLE)
                .select("id, patient_profile_id")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )
            reviews = (
                db.table(REVIEWS_TABLE)
                .select("rating, created_at")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )
            rating_stats = compute_rating_stats(reviews)

            return {
                "ok": True,
                "clinic_id": cid,
                "date_range": {"from": d_from or None, "to": d_to or None},
                "appointments_summary": {
                    "total": total_appts,
                    "by_status": by_status,
                    "by_source": by_source,
                    "by_period": by_period,
                    "by_category": by_category,
                    "completion_rate_pct": completion_rate,
                    "cancellation_rate_pct": cancellation_rate,
                    "average_actual_visit_minutes": avg_duration,
                },
                "financial_summary": {
                    "completed_appointments_revenue": round(completed_revenue, 2),
                    "recorded_transactions_count": len(txs),
                    "recorded_income": total_income,
                    "recorded_expenses": total_expense,
                    "recorded_net_balance": round(total_income - total_expense, 2),
                },
                "patient_summary": {
                    "total_roster_patients": len(patients),
                    "registered_app_patients": sum(
                        1 for p in patients if p.get("patient_profile_id")
                    ),
                    "walk_in_manual_patients": sum(
                        1 for p in patients if not p.get("patient_profile_id")
                    ),
                },
                "rating_summary": rating_stats,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_financial_transactions(
        date_from: str = "",
        date_to: str = "",
        transaction_type: str = "",
        category: str = "",
        payment_method: str = "",
        limit: int = 50,
    ) -> dict[str, Any]:
        """List financial transactions (`financial_transactions`) for your clinic with income/expense totals.

        Args:
            date_from: Optional start date (inclusive, YYYY-MM-DD).
            date_to: Optional end date (inclusive, YYYY-MM-DD).
            transaction_type: Optional type filter ("income" or "expense").
            category: Optional category filter (partial match).
            payment_method: Optional payment method filter (e.g. "cash", "card", "wallet").
            limit: Maximum number of transactions to return (1-100).

        Returns:
            Dictionary with `ok`, `clinic_id`, `totals`, `count`, and `transactions`.
        """
        ctx.notify(
            "get_financial_transactions",
            {
                "date_from": date_from,
                "date_to": date_to,
                "transaction_type": transaction_type,
                "category": category,
                "payment_method": payment_method,
                "limit": limit,
            },
        )
        try:
            cid = ctx.resolve_clinic_id()
            d_from = validate_iso_date(date_from, "date_from") if date_from.strip() else ""
            d_to = validate_iso_date(date_to, "date_to") if date_to.strip() else ""
            tx_type = transaction_type.strip().lower()
            if tx_type and tx_type not in TRANSACTION_TYPES:
                return {
                    "ok": False,
                    "error": f"Invalid transaction_type '{transaction_type}'. Use 'income' or 'expense'.",
                }
            cat_q = category.strip().lower()
            pm_q = payment_method.strip().lower()

            db = ctx.get_db()
            rows = (
                db.table(TRANSACTIONS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )

            filtered: list[dict[str, Any]] = []
            for row in rows:
                tdate = str(row.get("transaction_date") or "")
                if d_from and tdate < d_from:
                    continue
                if d_to and tdate > d_to:
                    continue
                if tx_type and str(row.get("type") or "").lower() != tx_type:
                    continue
                if cat_q and cat_q not in str(row.get("category") or "").lower():
                    continue
                if pm_q and pm_q not in str(row.get("payment_method") or "").lower():
                    continue
                filtered.append(row)

            filtered.sort(
                key=lambda r: (
                    str(r.get("transaction_date") or ""),
                    str(r.get("created_at") or ""),
                ),
                reverse=True,
            )

            total_income = round(
                sum(
                    parse_number(r.get("amount")) or 0.0
                    for r in filtered
                    if str(r.get("type") or "").lower() == "income"
                ),
                2,
            )
            total_expense = round(
                sum(
                    parse_number(r.get("amount")) or 0.0
                    for r in filtered
                    if str(r.get("type") or "").lower() == "expense"
                ),
                2,
            )

            limited = filtered[: clamp_limit(limit)]
            return {
                "ok": True,
                "clinic_id": cid,
                "totals": {
                    "total_income": total_income,
                    "total_expense": total_expense,
                    "net_balance": round(total_income - total_expense, 2),
                },
                "count": len(limited),
                "transactions": limited,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def record_financial_transaction(
        transaction_type: str,
        amount: float,
        category: str,
        payment_method: str = "cash",
        transaction_date: str = "",
        description: str = "",
        notes: str = "",
        appointment_id: str = "",
    ) -> dict[str, Any]:
        """Record an income or expense transaction in `financial_transactions` for your clinic.

        Args:
            transaction_type: Transaction type ("income" or "expense").
            amount: Positive monetary amount.
            category: Category label (e.g. "consultation", "supplies", "rent", "salary").
            payment_method: Payment method (default: "cash", e.g. "card", "wallet", "bank_transfer").
            transaction_date: Optional YYYY-MM-DD date (defaults to today UTC).
            description: Optional short description.
            notes: Optional detailed notes.
            appointment_id: Optional appointment UUID or reference to link this transaction to.

        Returns:
            Dictionary with `ok` and the created `transaction` (or `error`).
        """
        tx_type = transaction_type.strip().lower()
        cat = category.strip()
        pm = payment_method.strip().lower() or "cash"
        ctx.notify(
            "record_financial_transaction",
            {
                "transaction_type": tx_type,
                "amount": amount,
                "category": cat,
                "payment_method": pm,
                "transaction_date": transaction_date,
            },
        )
        if tx_type not in TRANSACTION_TYPES:
            return {
                "ok": False,
                "error": f"Invalid transaction_type '{transaction_type}'. Must be 'income' or 'expense'.",
            }
        amt = parse_number(amount)
        if amt is None or amt <= 0:
            return {"ok": False, "error": "amount must be a positive number."}
        if not cat:
            return {"ok": False, "error": "category is required."}

        try:
            cid = ctx.resolve_clinic_id()
            tdate = (
                validate_iso_date(transaction_date, "transaction_date")
                if transaction_date.strip()
                else utc_today_iso()
            )
            db = ctx.get_db()

            resolved_appt_id: str | None = None
            if appointment_id.strip():
                appt = find_appointment_by_id_or_ref(
                    db, appointment_id.strip(), clinic_id=cid
                )
                if not appt:
                    return {
                        "ok": False,
                        "error": f"Appointment '{appointment_id}' not found in clinic {cid}.",
                    }
                resolved_appt_id = str(appt["id"])

            payload: dict[str, Any] = {
                "clinic_id": cid,
                "appointment_id": resolved_appt_id,
                "type": tx_type,
                "amount": round(amt, 2),
                "category": cat,
                "transaction_date": tdate,
                "payment_method": pm,
                "description": description.strip(),
                "notes": notes.strip(),
            }
            ins = db.table(TRANSACTIONS_TABLE).insert(payload).execute()
            created = ins.data[0] if ins.data else payload
            return {"ok": True, "transaction": created}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_my_clinic_reviews(
        min_rating: int = 0,
        max_rating: int = 5,
        limit: int = 20,
    ) -> dict[str, Any]:
        """Get patient reviews and star breakdown for your own clinic.

        Args:
            min_rating: Optional minimum star rating (1-5; 0 for no minimum).
            max_rating: Optional maximum star rating (1-5; default 5).
            limit: Maximum number of reviews to return (1-100).

        Returns:
            Dictionary with `ok`, `clinic_id`, `rating_summary`, `count`, and `reviews`.
        """
        ctx.notify(
            "get_my_clinic_reviews",
            {"min_rating": min_rating, "max_rating": max_rating, "limit": limit},
        )
        try:
            cid = ctx.resolve_clinic_id()
            db = ctx.get_db()
            all_revs = (
                db.table(REVIEWS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .execute()
                .data
                or []
            )
            summary = compute_rating_stats(all_revs)

            filtered = [
                r
                for r in all_revs
                if (int(min_rating) <= 0 or int(r.get("rating") or 0) >= int(min_rating))
                and (int(max_rating) <= 0 or int(r.get("rating") or 0) <= int(max_rating))
            ]
            filtered.sort(key=lambda r: str(r.get("created_at") or ""), reverse=True)
            limited = filtered[: clamp_limit(limit)]

            patient_ids = {
                str(r["patient_id"]) for r in limited if r.get("patient_id")
            }
            name_map: dict[str, str] = {}
            if patient_ids:
                try:
                    profs = (
                        db.table(PROFILES_TABLE)
                        .select("id, full_name")
                        .in_("id", sorted(patient_ids))
                        .execute()
                        .data
                        or []
                    )
                    for p in profs:
                        if str(p.get("id")) in patient_ids and p.get("full_name"):
                            name_map[str(p["id"])] = str(p["full_name"])
                except Exception:
                    pass

            enriched = [
                {
                    **r,
                    "patient_name": name_map.get(str(r.get("patient_id") or "")),
                }
                for r in limited
            ]

            return {
                "ok": True,
                "clinic_id": cid,
                "rating_summary": summary,
                "count": len(enriched),
                "reviews": enriched,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    return {
        "get_my_clinic_overview": get_my_clinic_overview,
        "update_clinic_profile": update_clinic_profile,
        "update_clinic_closure": update_clinic_closure,
        "update_clinic_settings": update_clinic_settings,
        "update_working_hours": update_working_hours,
        "get_clinic_appointments": get_clinic_appointments,
        "get_clinic_queue": get_clinic_queue,
        "create_manual_appointment": create_manual_appointment,
        "update_appointment_status": update_appointment_status,
        "update_appointment_notes": update_appointment_notes,
        "reschedule_appointment": reschedule_appointment,
        "reorder_queue_appointment": reorder_queue_appointment,
        "cancel_clinic_appointment": cancel_clinic_appointment,
        "list_clinic_patients": list_clinic_patients,
        "get_patient_history": get_patient_history,
        "add_or_update_clinic_patient": add_or_update_clinic_patient,
        "get_clinic_analytics": get_clinic_analytics,
        "get_financial_transactions": get_financial_transactions,
        "record_financial_transaction": record_financial_transaction,
        "get_my_clinic_reviews": get_my_clinic_reviews,
    }


def create_clinic_tools(ctx: ToolContext) -> list[Callable[..., dict[str, Any]]]:
    """Full management & analytics toolset for authenticated `clinic` accounts."""
    tool_map = _build_clinic_tool_map(ctx)
    return list(tool_map.values())


def create_doctor_clinic_tools(ctx: ToolContext) -> list[Callable[..., dict[str, Any]]]:
    """Full clinical, queue, patient history, schedule, review, and finance toolset for `doctor` accounts."""
    tool_map = _build_clinic_tool_map(ctx)
    return list(tool_map.values())


def create_nurse_clinic_tools(ctx: ToolContext) -> list[Callable[..., dict[str, Any]]]:
    """Operational queue, booking, and patient roster tools for `nurse` users scoped to their clinic."""
    tool_map = _build_clinic_tool_map(ctx)
    return [
        tool_map["get_my_clinic_overview"],
        tool_map["get_clinic_appointments"],
        tool_map["get_clinic_queue"],
        tool_map["create_manual_appointment"],
        tool_map["update_appointment_status"],
        tool_map["reschedule_appointment"],
        tool_map["reorder_queue_appointment"],
        tool_map["cancel_clinic_appointment"],
        tool_map["list_clinic_patients"],
        tool_map["get_patient_history"],
        tool_map["add_or_update_clinic_patient"],
    ]
