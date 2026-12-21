from __future__ import annotations

from typing import Any, Callable

from agent.tools.common import (
    ACTIVE_APPOINTMENT_STATUSES,
    APPOINTMENTS_TABLE,
    CLINICS_TABLE,
    FAVORITES_TABLE,
    NOTIFICATIONS_TABLE,
    PROFILES_TABLE,
    REVIEWS_TABLE,
    ToolContext,
    allocate_next_queue_number,
    clamp_limit,
    default_clinic_settings,
    default_scheduled_time,
    ensure_clinic_patient,
    fetch_clinic_appointments_for_date,
    find_appointment_by_id_or_ref,
    format_clinic_summary,
    generate_reference,
    get_clinic_rating_stats_map,
    get_clinic_settings,
    get_clinic_settings_map,
    normalize_period_id,
    notify_appointment_event,
    parse_number,
    utc_today_iso,
    validate_appointment_status,
    validate_clinic_id,
    validate_iso_date,
)


def create_patient_tools(ctx: ToolContext) -> list[Callable[..., dict[str, Any]]]:
    """Tools available ONLY to authenticated patients.

    Every query and mutation locks `id` / `patient_profile_id` / `patient_id`
    to `ctx.user.user_id` so a patient can never view or modify another user's data.
    """

    def get_my_profile() -> dict[str, Any]:
        """Get the currently logged-in patient's profile and quick account summary.

        Returns:
            Dictionary with `ok`, `profile`, and `summary` (counts of appointments,
            favorites, reviews, and unread notifications).
        """
        ctx.notify("get_my_profile", {})
        try:
            db = ctx.get_db()
            prof_resp = (
                db.table(PROFILES_TABLE)
                .select("*")
                .eq("id", ctx.user.user_id)
                .limit(1)
                .execute()
            )
            if not prof_resp.data:
                return {"ok": False, "error": "Patient profile not found."}

            profile = prof_resp.data[0]
            today = utc_today_iso()

            appts = (
                db.table(APPOINTMENTS_TABLE)
                .select("id, status, appointment_date")
                .eq("patient_profile_id", ctx.user.user_id)
                .execute()
                .data
                or []
            )
            upcoming_count = sum(
                1
                for a in appts
                if str(a.get("status") or "").lower() in ACTIVE_APPOINTMENT_STATUSES
                and str(a.get("appointment_date") or "") >= today
            )
            favs = (
                db.table(FAVORITES_TABLE)
                .select("clinic_id")
                .eq("patient_id", ctx.user.user_id)
                .execute()
                .data
                or []
            )
            revs = (
                db.table(REVIEWS_TABLE)
                .select("id")
                .eq("patient_id", ctx.user.user_id)
                .execute()
                .data
                or []
            )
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
                "profile": profile,
                "summary": {
                    "total_appointments": len(appts),
                    "upcoming_appointments": upcoming_count,
                    "favorite_clinics_count": len(favs),
                    "reviews_written_count": len(revs),
                    "unread_notifications_count": len(unread_notifs),
                },
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def update_my_profile(
        full_name: str = "",
        phone: str = "",
    ) -> dict[str, Any]:
        """Update the currently logged-in patient's full name and/or phone number.

        Args:
            full_name: Optional new full name (leave empty to keep unchanged).
            phone: Optional new phone number (leave empty to keep unchanged).

        Returns:
            Dictionary with `ok` and updated `profile` (or `error`).
        """
        ctx.notify("update_my_profile", {"full_name": full_name, "phone": phone})
        patch: dict[str, Any] = {}
        if full_name.strip():
            patch["full_name"] = full_name.strip()
        if phone.strip():
            patch["phone"] = phone.strip()
        if not patch:
            return {
                "ok": False,
                "error": "Provide at least one field to update (full_name or phone).",
            }
        try:
            db = ctx.get_db()
            resp = (
                db.table(PROFILES_TABLE)
                .update(patch)
                .eq("id", ctx.user.user_id)
                .execute()
            )
            rows = resp.data or []
            if not rows:
                check = (
                    db.table(PROFILES_TABLE)
                    .select("*")
                    .eq("id", ctx.user.user_id)
                    .limit(1)
                    .execute()
                )
                if not check.data:
                    return {"ok": False, "error": "Patient profile not found."}
                return {"ok": True, "profile": check.data[0]}
            return {"ok": True, "profile": rows[0]}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_my_favorites() -> dict[str, Any]:
        """Get the currently logged-in patient's favorite clinics with live details and ratings.

        Returns:
            Dictionary with `ok`, `count`, and `favorites`.
        """
        ctx.notify("get_my_favorites", {})
        try:
            db = ctx.get_db()
            fav_rows = (
                db.table(FAVORITES_TABLE)
                .select("*")
                .eq("patient_id", ctx.user.user_id)
                .execute()
                .data
                or []
            )
            if not fav_rows:
                return {"ok": True, "count": 0, "favorites": []}

            clinics_rows = db.table(CLINICS_TABLE).select("*").execute().data or []
            clinics_by_id = {int(c["id"]): c for c in clinics_rows}
            settings_map = get_clinic_settings_map(db)
            ratings_map = get_clinic_rating_stats_map(db)

            favorites: list[dict[str, Any]] = []
            for fav in fav_rows:
                cid = int(fav["clinic_id"])
                clinic = clinics_by_id.get(cid)
                entry: dict[str, Any] = {
                    "clinic_id": cid,
                    "favorited_at": fav.get("created_at"),
                }
                if clinic:
                    entry["clinic"] = format_clinic_summary(
                        clinic,
                        settings_row=settings_map.get(cid, default_clinic_settings(cid)),
                        rating_stats=ratings_map.get(cid),
                    )
                favorites.append(entry)

            favorites.sort(
                key=lambda f: str(f.get("favorited_at") or ""), reverse=True
            )
            return {"ok": True, "count": len(favorites), "favorites": favorites}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def add_favorite_clinic(clinic_id: int) -> dict[str, Any]:
        """Save a clinic to the patient's favorites list.

        Args:
            clinic_id: The integer clinic ID to favorite.

        Returns:
            Dictionary with `ok`, `clinic_id`, `clinic_name`, and `already_favorited`.
        """
        ctx.notify("add_favorite_clinic", {"clinic_id": clinic_id})
        try:
            cid = validate_clinic_id(clinic_id)
            db = ctx.get_db()
            clinic_resp = (
                db.table(CLINICS_TABLE)
                .select("id, name, doctor_name")
                .eq("id", cid)
                .limit(1)
                .execute()
            )
            if not clinic_resp.data:
                return {"ok": False, "error": f"Clinic {cid} not found."}

            existing = (
                db.table(FAVORITES_TABLE)
                .select("*")
                .eq("patient_id", ctx.user.user_id)
                .eq("clinic_id", cid)
                .limit(1)
                .execute()
                .data
                or []
            )
            if existing:
                return {
                    "ok": True,
                    "clinic_id": cid,
                    "clinic_name": clinic_resp.data[0].get("name"),
                    "already_favorited": True,
                }

            db.table(FAVORITES_TABLE).insert(
                {"patient_id": ctx.user.user_id, "clinic_id": cid}
            ).execute()
            return {
                "ok": True,
                "clinic_id": cid,
                "clinic_name": clinic_resp.data[0].get("name"),
                "already_favorited": False,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def remove_favorite_clinic(clinic_id: int) -> dict[str, Any]:
        """Remove a clinic from the patient's favorites list.

        Args:
            clinic_id: The integer clinic ID to remove from favorites.

        Returns:
            Dictionary with `ok`, `clinic_id`, and `removed`.
        """
        ctx.notify("remove_favorite_clinic", {"clinic_id": clinic_id})
        try:
            cid = validate_clinic_id(clinic_id)
            db = ctx.get_db()
            existing = (
                db.table(FAVORITES_TABLE)
                .select("clinic_id")
                .eq("patient_id", ctx.user.user_id)
                .eq("clinic_id", cid)
                .limit(1)
                .execute()
                .data
                or []
            )
            if not existing:
                return {"ok": True, "clinic_id": cid, "removed": False}

            db.table(FAVORITES_TABLE).delete().eq(
                "patient_id", ctx.user.user_id
            ).eq("clinic_id", cid).execute()
            return {"ok": True, "clinic_id": cid, "removed": True}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_my_appointments(
        status: str = "",
        date: str = "",
        upcoming_only: bool = False,
        limit: int = 20,
    ) -> dict[str, Any]:
        """Get the currently logged-in patient's appointments with clinic info and review status.

        Args:
            status: Optional status filter (pending, confirmed, checked_in, in_progress, completed, cancelled).
            date: Optional exact date filter in YYYY-MM-DD format.
            upcoming_only: If True, return only active appointments on or after today (UTC).
            limit: Maximum number of appointments to return (1-100).

        Returns:
            Dictionary with `ok`, `count`, and `appointments`.
        """
        ctx.notify(
            "get_my_appointments",
            {
                "status": status,
                "date": date,
                "upcoming_only": upcoming_only,
                "limit": limit,
            },
        )
        try:
            valid_status = (
                validate_appointment_status(status, "status") if status.strip() else ""
            )
            valid_date = validate_iso_date(date, "date") if date.strip() else ""
            today = utc_today_iso()

            db = ctx.get_db()
            appts = (
                db.table(APPOINTMENTS_TABLE)
                .select("*")
                .eq("patient_profile_id", ctx.user.user_id)
                .execute()
                .data
                or []
            )

            clinics_rows = db.table(CLINICS_TABLE).select("*").execute().data or []
            clinics_by_id = {int(c["id"]): c for c in clinics_rows}

            reviewed_rows = (
                db.table(REVIEWS_TABLE)
                .select("appointment_id")
                .eq("patient_id", ctx.user.user_id)
                .execute()
                .data
                or []
            )
            reviewed_appt_ids = {
                str(r["appointment_id"])
                for r in reviewed_rows
                if r.get("appointment_id")
            }

            filtered: list[dict[str, Any]] = []
            for row in appts:
                st = str(row.get("status") or "").lower()
                adate = str(row.get("appointment_date") or "")
                if valid_status and st != valid_status:
                    continue
                if valid_date and adate != valid_date:
                    continue
                if upcoming_only and (
                    st not in ACTIVE_APPOINTMENT_STATUSES or adate < today
                ):
                    continue

                cid = row.get("clinic_id")
                clinic = clinics_by_id.get(int(cid)) if cid is not None else None
                enriched = {
                    **row,
                    "clinic_name": clinic.get("name") if clinic else None,
                    "doctor_name": clinic.get("doctor_name") if clinic else None,
                    "specialty": clinic.get("specialty") if clinic else None,
                    "clinic_address": clinic.get("address") if clinic else None,
                    "clinic_phone": clinic.get("phone") if clinic else None,
                    "has_review": str(row.get("id") or "") in reviewed_appt_ids,
                }
                filtered.append(enriched)

            filtered.sort(
                key=lambda r: (
                    str(r.get("appointment_date") or ""),
                    int(r.get("queue_number") or 0),
                ),
                reverse=True,
            )
            limited = filtered[: clamp_limit(limit)]
            return {"ok": True, "count": len(limited), "appointments": limited}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_my_queue_status(appointment_id_or_ref: str) -> dict[str, Any]:
        """Check live queue position, patients ahead, and estimated wait time for your appointment.

        Args:
            appointment_id_or_ref: The appointment UUID (`id`) or booking `reference`.

        Returns:
            Dictionary with `ok`, `appointment`, `queue_number`, `patients_ahead`,
            `current_in_progress_queue`, and `estimated_wait_minutes`.
        """
        ident = appointment_id_or_ref.strip()
        ctx.notify("get_my_queue_status", {"appointment_id_or_ref": ident})
        if not ident:
            return {"ok": False, "error": "appointment_id_or_ref is required."}
        try:
            db = ctx.get_db()
            appt = find_appointment_by_id_or_ref(
                db, ident, patient_profile_id=ctx.user.user_id
            )
            if not appt:
                return {
                    "ok": False,
                    "error": f"Appointment '{ident}' not found for the current patient.",
                }

            cid = int(appt["clinic_id"])
            day = str(appt["appointment_date"])
            my_q = int(appt.get("queue_number") or 0)
            my_status = str(appt.get("status") or "").lower()

            cfg = get_clinic_settings(db, cid)
            avg_minutes = int(cfg.get("average_visit_minutes") or 10)
            day_appts = fetch_clinic_appointments_for_date(db, cid, day)

            in_progress = [
                a
                for a in day_appts
                if str(a.get("status") or "").lower() == "in_progress"
            ]
            current_q = int(in_progress[0]["queue_number"]) if in_progress else None

            if my_status in ACTIVE_APPOINTMENT_STATUSES:
                ahead = [
                    a
                    for a in day_appts
                    if str(a.get("status") or "").lower() in ACTIVE_APPOINTMENT_STATUSES
                    and int(a.get("queue_number") or 0) < my_q
                ]
                patients_ahead = len(ahead)
                est_wait = 0 if my_status == "in_progress" else patients_ahead * avg_minutes
            else:
                patients_ahead = 0
                est_wait = 0

            clinic_resp = (
                db.table(CLINICS_TABLE)
                .select("id, name, doctor_name, specialty")
                .eq("id", cid)
                .limit(1)
                .execute()
            )
            clinic = clinic_resp.data[0] if clinic_resp.data else {}

            return {
                "ok": True,
                "appointment": appt,
                "clinic_name": clinic.get("name"),
                "doctor_name": clinic.get("doctor_name"),
                "date": day,
                "status": my_status,
                "queue_number": my_q,
                "current_in_progress_queue": current_q,
                "patients_ahead": patients_ahead,
                "average_visit_minutes": avg_minutes,
                "estimated_wait_minutes": est_wait,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def create_my_appointment(
        clinic_id: int,
        date: str,
        period_id: str,
        category: str = "consultation",
        notes: str = "",
        phone: str = "",
    ) -> dict[str, Any]:
        """Book a new appointment at a clinic for the currently logged-in patient.

        Args:
            clinic_id: The integer clinic ID.
            date: Booking date in YYYY-MM-DD format.
            period_id: Shift/period ("morning", "evening", or "night" — Arabic labels also accepted).
            category: Visit category (default: "consultation", e.g. "follow_up").
            notes: Optional patient notes or reason for visit.
            phone: Optional contact phone (defaults to the patient's profile phone).

        Returns:
            Dictionary with `ok` and the newly created `appointment` (or `error`).
        """
        ctx.notify(
            "create_my_appointment",
            {
                "clinic_id": clinic_id,
                "date": date,
                "period_id": period_id,
                "category": category,
                "notes": notes,
            },
        )
        try:
            cid = validate_clinic_id(clinic_id)
            day = validate_iso_date(date, "date")
            period = normalize_period_id(period_id)
            cat = category.strip().lower() or "consultation"
            db = ctx.get_db()

            clinic_resp = (
                db.table(CLINICS_TABLE).select("*").eq("id", cid).limit(1).execute()
            )
            if not clinic_resp.data:
                return {"ok": False, "error": f"Clinic {cid} not found."}
            clinic = clinic_resp.data[0]

            cfg = get_clinic_settings(db, cid)
            if not bool(cfg.get("is_open", True)) or bool(
                cfg.get("temporary_closure", False)
            ):
                return {
                    "ok": False,
                    "error": f"Clinic '{clinic.get('name') or cid}' is currently closed and not accepting bookings.",
                }

            existing = fetch_clinic_appointments_for_date(db, cid, day)
            non_cancelled_count = sum(
                1 for a in existing if str(a.get("status") or "").lower() != "cancelled"
            )
            daily_limit = int(cfg.get("daily_limit") or 25)
            if non_cancelled_count >= daily_limit:
                return {
                    "ok": False,
                    "error": f"Clinic has reached its daily booking limit ({daily_limit}) for {day}.",
                }

            prof_resp = (
                db.table(PROFILES_TABLE)
                .select("*")
                .eq("id", ctx.user.user_id)
                .limit(1)
                .execute()
            )
            profile = prof_resp.data[0] if prof_resp.data else {}
            patient_name = str(profile.get("full_name") or "Patient").strip()
            patient_phone = phone.strip() or str(profile.get("phone") or "").strip()

            clinic_patient = ensure_clinic_patient(
                db,
                clinic_id=cid,
                full_name=patient_name,
                phone=patient_phone,
                patient_profile_id=ctx.user.user_id,
            )
            queue_number = allocate_next_queue_number(existing)
            scheduled_time = default_scheduled_time(period)
            visit_price = parse_number(clinic.get("price")) or 0.0

            payload: dict[str, Any] = {
                "reference": generate_reference(),
                "clinic_id": cid,
                "patient_profile_id": ctx.user.user_id,
                "clinic_patient_id": clinic_patient["id"] if clinic_patient else None,
                "patient_name": patient_name,
                "phone": patient_phone,
                "appointment_date": day,
                "period_id": period,
                "scheduled_time": scheduled_time,
                "queue_number": queue_number,
                "source": "online",
                "status": "pending",
                "category": cat,
                "notes": notes.strip(),
                "visit_price": visit_price,
            }
            inserted = db.table(APPOINTMENTS_TABLE).insert(payload).execute()
            created = inserted.data[0] if inserted.data else payload

            notify_appointment_event(
                db,
                status="pending",
                queue_number=queue_number,
                appointment_date=day,
                patient_profile_id=ctx.user.user_id,
                clinic_owner_id=clinic.get("owner_id"),
            )

            return {
                "ok": True,
                "appointment": {
                    **created,
                    "clinic_name": clinic.get("name"),
                    "doctor_name": clinic.get("doctor_name"),
                    "specialty": clinic.get("specialty"),
                },
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def cancel_my_appointment(
        appointment_id_or_ref: str,
        reason: str = "",
    ) -> dict[str, Any]:
        """Cancel one of the currently logged-in patient's appointments.

        Args:
            appointment_id_or_ref: The appointment UUID (`id`) or `reference` to cancel.
            reason: Optional cancellation reason.

        Returns:
            Dictionary with `ok` and the updated `appointment` (or `error`).
        """
        ident = appointment_id_or_ref.strip()
        ctx.notify(
            "cancel_my_appointment",
            {"appointment_id_or_ref": ident, "reason": reason},
        )
        if not ident:
            return {"ok": False, "error": "appointment_id_or_ref is required."}
        try:
            db = ctx.get_db()
            existing = find_appointment_by_id_or_ref(
                db, ident, patient_profile_id=ctx.user.user_id
            )
            if not existing:
                return {
                    "ok": False,
                    "error": f"Appointment '{ident}' not found for the current patient.",
                }

            current_status = str(existing.get("status") or "").lower()
            if current_status == "cancelled":
                return {"ok": True, "appointment": existing}
            if current_status == "completed":
                return {
                    "ok": False,
                    "error": "Cannot cancel an appointment that is already completed.",
                }

            patch: dict[str, Any] = {"status": "cancelled"}
            if reason.strip():
                prev_notes = str(existing.get("notes") or "").strip()
                cancel_note = f"Cancelled by patient: {reason.strip()}"
                patch["notes"] = f"{prev_notes}\n{cancel_note}".strip()

            upd = (
                db.table(APPOINTMENTS_TABLE)
                .update(patch)
                .eq("id", existing["id"])
                .eq("patient_profile_id", ctx.user.user_id)
                .execute()
            )
            updated = upd.data[0] if upd.data else {**existing, **patch}

            clinic_resp = (
                db.table(CLINICS_TABLE)
                .select("owner_id")
                .eq("id", existing["clinic_id"])
                .limit(1)
                .execute()
            )
            owner_id = (
                clinic_resp.data[0].get("owner_id") if clinic_resp.data else None
            )
            notify_appointment_event(
                db,
                status="cancelled",
                queue_number=int(existing.get("queue_number") or 0),
                appointment_date=str(existing.get("appointment_date") or ""),
                patient_profile_id=ctx.user.user_id,
                clinic_owner_id=owner_id,
            )

            return {"ok": True, "appointment": updated}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def submit_clinic_review(
        appointment_id_or_ref: str,
        rating: int,
        comment: str = "",
    ) -> dict[str, Any]:
        """Submit a 1-5 star review for a completed appointment.

        Args:
            appointment_id_or_ref: The completed appointment UUID (`id`) or `reference`.
            rating: Star rating from 1 (lowest) to 5 (highest).
            comment: Optional written review comment.

        Returns:
            Dictionary with `ok` and the created `review` (or `error`).
        """
        ident = appointment_id_or_ref.strip()
        ctx.notify(
            "submit_clinic_review",
            {"appointment_id_or_ref": ident, "rating": rating},
        )
        if not ident:
            return {"ok": False, "error": "appointment_id_or_ref is required."}
        if not isinstance(rating, int) or isinstance(rating, bool) or not (1 <= rating <= 5):
            return {"ok": False, "error": "rating must be an integer between 1 and 5."}
        try:
            db = ctx.get_db()
            appt = find_appointment_by_id_or_ref(
                db, ident, patient_profile_id=ctx.user.user_id
            )
            if not appt:
                return {
                    "ok": False,
                    "error": f"Appointment '{ident}' not found for the current patient.",
                }
            if str(appt.get("status") or "").lower() != "completed":
                return {
                    "ok": False,
                    "error": "You can only review an appointment after it is completed.",
                }

            existing_rev = (
                db.table(REVIEWS_TABLE)
                .select("id")
                .eq("appointment_id", appt["id"])
                .limit(1)
                .execute()
                .data
                or []
            )
            if existing_rev:
                return {
                    "ok": False,
                    "error": "A review has already been submitted for this appointment.",
                }

            payload = {
                "appointment_id": appt["id"],
                "clinic_id": int(appt["clinic_id"]),
                "patient_id": ctx.user.user_id,
                "rating": int(rating),
                "comment": comment.strip(),
            }
            inserted = db.table(REVIEWS_TABLE).insert(payload).execute()
            created = inserted.data[0] if inserted.data else payload
            return {"ok": True, "review": created}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_my_reviews(limit: int = 20) -> dict[str, Any]:
        """Get all clinic reviews written by the currently logged-in patient.

        Args:
            limit: Maximum number of reviews to return (1-100).

        Returns:
            Dictionary with `ok`, `count`, and `reviews`.
        """
        ctx.notify("get_my_reviews", {"limit": limit})
        try:
            db = ctx.get_db()
            revs = (
                db.table(REVIEWS_TABLE)
                .select("*")
                .eq("patient_id", ctx.user.user_id)
                .execute()
                .data
                or []
            )
            revs.sort(key=lambda r: str(r.get("created_at") or ""), reverse=True)
            limited = revs[: clamp_limit(limit)]

            clinics_rows = db.table(CLINICS_TABLE).select("id, name, doctor_name, specialty").execute().data or []
            clinics_by_id = {int(c["id"]): c for c in clinics_rows}

            enriched = []
            for r in limited:
                c = clinics_by_id.get(int(r["clinic_id"])) if r.get("clinic_id") is not None else None
                enriched.append(
                    {
                        **r,
                        "clinic_name": c.get("name") if c else None,
                        "doctor_name": c.get("doctor_name") if c else None,
                        "specialty": c.get("specialty") if c else None,
                    }
                )
            return {"ok": True, "count": len(enriched), "reviews": enriched}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    return [
        get_my_profile,
        update_my_profile,
        get_my_favorites,
        add_favorite_clinic,
        remove_favorite_clinic,
        get_my_appointments,
        get_my_queue_status,
        create_my_appointment,
        cancel_my_appointment,
        submit_clinic_review,
        get_my_reviews,
    ]
