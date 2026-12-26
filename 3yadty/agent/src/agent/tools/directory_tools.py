from __future__ import annotations

from typing import Any, Callable

from agent.tools.booking_flow import slots
from agent.tools.common import (
    ACTIVE_APPOINTMENT_STATUSES,
    CLINICS_TABLE,
    PROFILES_TABLE,
    REVIEWS_TABLE,
    WORKING_HOURS_TABLE,
    ToolContext,
    allocate_next_queue_number,
    clamp_limit,
    compute_rating_stats,
    default_clinic_settings,
    fetch_clinic_appointments_for_date,
    format_clinic_summary,
    get_clinic_rating_stats_map,
    get_clinic_settings,
    get_clinic_settings_map,
    parse_number,
    validate_clinic_id,
    validate_iso_date,
)


def create_directory_tools(ctx: ToolContext) -> list[Callable[..., dict[str, Any]]]:
    """Shared clinic discovery, reviews, and availability tools for all roles."""

    def list_clinics(
        specialty: str = "",
        name_query: str = "",
        doctor_name: str = "",
        area: str = "",
        open_only: bool = False,
        max_price: float = 0.0,
        min_rating: float = 0.0,
        sort_by: str = "rating",
        limit: int = 20,
    ) -> dict[str, Any]:
        """Search and list clinics and their doctors with ratings, pricing, and open status.

        Args:
            specialty: Optional medical specialty filter (Arabic or English, e.g. "الباطنة", "طب الأطفال", "أمراض القلب").
            name_query: Optional partial clinic name or address to search for.
            doctor_name: Optional partial doctor name to search for.
            area: Optional area/neighborhood filter.
            open_only: If True, only return clinics that are open and not temporarily closed.
            max_price: Optional maximum consultation price (0 or negative to ignore).
            min_rating: Optional minimum average star rating (1.0-5.0; 0 to ignore).
            sort_by: Sort order: "rating" (highest rated first), "price_asc", "price_desc", or "name".
            limit: Maximum number of clinics to return (1-100).

        Returns:
            Dictionary with `ok`, `count`, and `clinics` (enriched with settings and rating stats).
        """
        ctx.notify(
            "list_clinics",
            {
                "specialty": specialty,
                "name_query": name_query,
                "doctor_name": doctor_name,
                "area": area,
                "open_only": open_only,
                "max_price": max_price,
                "min_rating": min_rating,
                "sort_by": sort_by,
                "limit": limit,
            },
        )
        try:
            spec_q = specialty.strip().lower()
            name_q = name_query.strip().lower()
            doc_q = doctor_name.strip().lower()
            area_q = area.strip().lower()
            max_p = float(max_price) if max_price else 0.0
            min_r = float(min_rating) if min_rating else 0.0

            db = ctx.get_db()
            clinics_resp = db.table(CLINICS_TABLE).select("*").execute()
            settings_map = get_clinic_settings_map(db)
            ratings_map = get_clinic_rating_stats_map(db)

            results: list[dict[str, Any]] = []
            for row in clinics_resp.data or []:
                cid = int(row["id"])
                summary = format_clinic_summary(
                    row,
                    settings_row=settings_map.get(cid, default_clinic_settings(cid)),
                    rating_stats=ratings_map.get(cid),
                )
                if spec_q and spec_q not in str(summary.get("specialty") or "").lower():
                    continue
                if name_q:
                    haystack = (
                        f"{summary.get('name') or ''} {summary.get('address') or ''} {summary.get('area') or ''}"
                    ).lower()
                    if name_q not in haystack:
                        continue
                if doc_q and doc_q not in str(summary.get("doctor_name") or "").lower():
                    continue
                if area_q:
                    area_haystack = (
                        f"{summary.get('area') or ''} {summary.get('address') or ''}"
                    ).lower()
                    if area_q not in area_haystack:
                        continue
                if max_p > 0:
                    price_val = parse_number(summary.get("price"))
                    if price_val is None or price_val > max_p:
                        continue
                if min_r > 0:
                    avg_r = summary.get("average_rating")
                    if avg_r is None or float(avg_r) < min_r:
                        continue
                if ctx.user.role == "patient":
                    summary["accepting_bookings"] = bool(slots(db, cid))
                if not open_only or summary["accepting_bookings"]:
                    results.append(summary)

            sort_key = sort_by.strip().lower()
            if sort_key == "price_asc":
                results.sort(
                    key=lambda c: (
                        c["price"] is None,
                        c["price"] if c["price"] is not None else 0.0,
                    )
                )
            elif sort_key == "price_desc":
                results.sort(
                    key=lambda c: (
                        c["price"] is None,
                        -(c["price"] if c["price"] is not None else 0.0),
                    )
                )
            elif sort_key == "name":
                results.sort(key=lambda c: str(c.get("name") or "").lower())
            else:
                results.sort(
                    key=lambda c: (
                        c["average_rating"] is None,
                        -(c["average_rating"] if c["average_rating"] is not None else 0.0),
                        -(c.get("review_count") or 0),
                        str(c.get("name") or "").lower(),
                    )
                )

            limited = results[: clamp_limit(limit)]
            return {"ok": True, "count": len(limited), "clinics": limited}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_clinic_details(clinic_id: int) -> dict[str, Any]:
        """Get full details, settings, weekly working hours, and rating summary for a clinic.

        Args:
            clinic_id: The integer clinic ID.

        Returns:
            Dictionary with `ok`, `clinic`, `settings`, `working_hours`, `rating_summary`,
            and `recent_reviews` (or `error`).
        """
        ctx.notify("get_clinic_details", {"clinic_id": clinic_id})
        try:
            cid = validate_clinic_id(clinic_id)
            db = ctx.get_db()
            clinic_resp = (
                db.table(CLINICS_TABLE).select("*").eq("id", cid).limit(1).execute()
            )
            if not clinic_resp.data:
                return {"ok": False, "error": f"Clinic {cid} not found."}

            clinic_row = clinic_resp.data[0]
            cfg = get_clinic_settings(db, cid)
            wh_resp = (
                db.table(WORKING_HOURS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .execute()
            )
            working_hours = sorted(
                wh_resp.data or [], key=lambda w: int(w.get("weekday") or 0)
            )

            rev_resp = (
                db.table(REVIEWS_TABLE).select("*").eq("clinic_id", cid).execute()
            )
            reviews = sorted(
                rev_resp.data or [],
                key=lambda r: str(r.get("created_at") or ""),
                reverse=True,
            )
            rating_stats = compute_rating_stats(reviews)

            summary = format_clinic_summary(clinic_row, cfg, rating_stats)
            if ctx.user.role == "patient":
                summary["accepting_bookings"] = bool(slots(db, cid))
            return {
                "ok": True,
                "clinic": summary,
                "settings": cfg,
                "working_hours": working_hours,
                "rating_summary": rating_stats,
                "recent_reviews": reviews[:5],
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_clinic_reviews(
        clinic_id: int,
        min_rating: int = 0,
        limit: int = 20,
    ) -> dict[str, Any]:
        """Get patient reviews and star rating breakdown for a specific clinic.

        Args:
            clinic_id: The integer clinic ID.
            min_rating: Optional minimum rating filter (1-5; 0 for all).
            limit: Maximum number of reviews to return (1-100).

        Returns:
            Dictionary with `ok`, `clinic_id`, `rating_summary`, `count`, and `reviews`.
        """
        ctx.notify(
            "get_clinic_reviews",
            {"clinic_id": clinic_id, "min_rating": min_rating, "limit": limit},
        )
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

            rev_resp = (
                db.table(REVIEWS_TABLE).select("*").eq("clinic_id", cid).execute()
            )
            all_reviews = list(rev_resp.data or [])
            summary = compute_rating_stats(all_reviews)

            filtered = [
                r
                for r in all_reviews
                if int(min_rating) <= 0 or int(r.get("rating") or 0) >= int(min_rating)
            ]
            filtered.sort(key=lambda r: str(r.get("created_at") or ""), reverse=True)
            limited = filtered[: clamp_limit(limit)]

            # Enrich reviewer display names when available in profiles
            patient_ids = {
                str(r["patient_id"]) for r in limited if r.get("patient_id")
            }
            name_map: dict[str, str] = {}
            if patient_ids:
                try:
                    prof_resp = (
                        db.table(PROFILES_TABLE)
                        .select("id, full_name")
                        .in_("id", sorted(patient_ids))
                        .execute()
                    )
                    for p in prof_resp.data or []:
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
                "clinic_name": clinic_resp.data[0].get("name"),
                "doctor_name": clinic_resp.data[0].get("doctor_name"),
                "rating_summary": summary,
                "count": len(enriched),
                "reviews": enriched,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def get_clinic_availability(clinic_id: int, date: str = "") -> dict[str, Any]:
        """Get the patient's bookable Cairo windows for an ISO date or the whole current seven-day horizon."""
        if ctx.user.role != "patient":
            return staff_availability(clinic_id, date)
        ctx.notify("get_clinic_availability", {"clinic_id": clinic_id, "date": date})
        try:
            available = slots(ctx.booking_db(), validate_clinic_id(clinic_id))
            day = validate_iso_date(date, "date") if date.strip() else ""
            windows = [w for w in available if not day or w["visit_date"] == day]
            return {"ok": True, "clinic_id": clinic_id, "windows": windows,
                    "accepting_bookings": bool(windows), "alternatives": [] if windows else available[:3]}
        except Exception:
            return {"ok": False, "error": "تعذر تحميل الفترات المتاحة."}

    def staff_availability(clinic_id: int, date: str) -> dict[str, Any]:
        """Check booking load, daily limit, live queue status, and working hours for a clinic on a date.

        Args:
            clinic_id: The integer clinic ID.
            date: Date in YYYY-MM-DD format.

        Returns:
            Dictionary with `ok`, closure/open flags, `booked_count`, `daily_limit`,
            `remaining_slots`, `next_queue_number`, `estimated_wait_minutes`,
            `current_in_progress_queue`, `bookings_by_period`, `settings`, and `working_hours`.
        """
        ctx.notify("get_clinic_availability", {"clinic_id": clinic_id, "date": date})
        try:
            cid = validate_clinic_id(clinic_id)
            day = validate_iso_date(date, "date")
            db = ctx.get_db()

            clinic_resp = (
                db.table(CLINICS_TABLE).select("*").eq("id", cid).limit(1).execute()
            )
            if not clinic_resp.data:
                return {"ok": False, "error": f"Clinic {cid} not found."}
            clinic = clinic_resp.data[0]
            cfg = get_clinic_settings(db, cid)

            wh_resp = (
                db.table(WORKING_HOURS_TABLE)
                .select("*")
                .eq("clinic_id", cid)
                .execute()
            )
            working_hours = sorted(
                wh_resp.data or [], key=lambda w: int(w.get("weekday") or 0)
            )

            all_appts = fetch_clinic_appointments_for_date(db, cid, day)
            non_cancelled = [
                a for a in all_appts if str(a.get("status") or "").lower() != "cancelled"
            ]
            active_waiting = [
                a
                for a in all_appts
                if str(a.get("status") or "").lower() in ACTIVE_APPOINTMENT_STATUSES
            ]
            in_progress = [
                a
                for a in all_appts
                if str(a.get("status") or "").lower() == "in_progress"
            ]

            bookings_by_period: dict[str, int] = {}
            for appt in non_cancelled:
                pid = str(appt.get("period_id") or "unspecified")
                bookings_by_period[pid] = bookings_by_period.get(pid, 0) + 1

            daily_limit = int(cfg.get("daily_limit") or 25)
            avg_minutes = int(cfg.get("average_visit_minutes") or 10)
            remaining_slots = max(0, daily_limit - len(non_cancelled))
            next_queue = allocate_next_queue_number(all_appts)
            est_wait = len(active_waiting) * avg_minutes

            is_open = bool(cfg.get("is_open", True))
            temp_closed = bool(cfg.get("temporary_closure", False))

            return {
                "ok": True,
                "clinic_id": cid,
                "clinic_name": clinic.get("name"),
                "doctor_name": clinic.get("doctor_name"),
                "date": day,
                "is_open": is_open,
                "temporary_closure": temp_closed,
                "accepting_bookings": is_open and not temp_closed and remaining_slots > 0,
                "booked_count": len(non_cancelled),
                "active_queue_count": len(active_waiting),
                "current_in_progress_queue": (
                    int(in_progress[0]["queue_number"]) if in_progress else None
                ),
                "daily_limit": daily_limit,
                "remaining_slots": remaining_slots,
                "next_queue_number": next_queue,
                "average_visit_minutes": avg_minutes,
                "estimated_wait_minutes": est_wait,
                "bookings_by_period": bookings_by_period,
                "break_start": cfg.get("break_start"),
                "break_end": cfg.get("break_end"),
                "working_hours": working_hours,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    return [
        list_clinics,
        get_clinic_details,
        get_clinic_reviews,
        get_clinic_availability,
    ]
