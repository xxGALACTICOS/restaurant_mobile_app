from __future__ import annotations

import re
import uuid
from datetime import datetime, timedelta, timezone
from typing import Any, Callable
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from agent.audit import log_tool_audit
from agent.auth import UserContext
from agent.config import Settings
from agent.db.supabase_client import get_supabase_client

MAX_LIMIT = 100
DEFAULT_DAILY_LIMIT = 25
DEFAULT_AVERAGE_VISIT_MINUTES = 10

# Live Supabase table names
PROFILES_TABLE = "profiles"
CLINICS_TABLE = "clinics"
CLINIC_SETTINGS_TABLE = "clinic_settings"
WORKING_HOURS_TABLE = "working_hours"
APPOINTMENTS_TABLE = "appointments"
CLINIC_PATIENTS_TABLE = "clinic_patients"
FAVORITES_TABLE = "favorites"
REVIEWS_TABLE = "reviews"
NOTIFICATIONS_TABLE = "account_notifications"
TRANSACTIONS_TABLE = "financial_transactions"

APPOINTMENT_STATUSES: frozenset[str] = frozenset(
    {
        "pending",
        "confirmed",
        "checked_in",
        "in_progress",
        "completed",
        "cancelled",
        "skipped",
        "no_show",
    }
)
ACTIVE_APPOINTMENT_STATUSES: frozenset[str] = frozenset(
    {
        "pending",
        "confirmed",
        "checked_in",
        "in_progress",
    }
)

PERIOD_DEFAULT_TIMES: dict[str, str] = {
    "morning": "10:00:00",
    "evening": "14:00:00",
    "night": "18:30:00",
}

PERIOD_ALIASES: dict[str, str] = {
    "morning": "morning",
    "am": "morning",
    "صباح": "morning",
    "صباحي": "morning",
    "صباحية": "morning",
    "الصباحية": "morning",
    "الفترة الصباحية": "morning",
    "evening": "evening",
    "afternoon": "evening",
    "مساء": "evening",
    "مسائي": "evening",
    "مسائية": "evening",
    "المسائية": "evening",
    "الفترة المسائية": "evening",
    "night": "night",
    "ليل": "night",
    "ليلي": "night",
    "ليلية": "night",
    "الليلية": "night",
    "الفترة الليلية": "night",
}

TRANSACTION_TYPES: frozenset[str] = frozenset({"income", "expense"})

STATUS_NOTIFICATION_META: dict[str, tuple[str, str]] = {
    "pending": ("queue", "طلب حجز جديد"),
    "confirmed": ("confirmed", "تم تأكيد الحجز"),
    "checked_in": ("queue", "تم تسجيل الحضور"),
    "in_progress": ("queue", "بدأ الكشف"),
    "completed": ("queue", "تم إنهاء الكشف"),
    "cancelled": ("cancelled", "تم إلغاء الحجز"),
}

ToolCallback = Callable[[str, dict[str, Any]], None]


class ToolContext:
    """Shared lazy Supabase client, clinic resolution, and audit/callback helper."""

    def __init__(
        self,
        *,
        user: UserContext,
        settings: Settings,
        db: Any | None = None,
        on_tool_call: ToolCallback | None = None,
    ) -> None:
        self.user = user
        self.settings = settings
        from agent.tools.booking_flow import BookingFlow
        self.flow = BookingFlow()
        self._booking_client = db
        self._db = db
        self._on_tool_call = on_tool_call
        self._resolved_clinic_id: int | None = user.clinic_id

    def booking_db(self) -> Any:
        """All patient reads and booking RPCs use the signed-in account."""
        if self._booking_client is None:
            from agent.db.supabase_client import is_privileged_supabase_key
            if not self.user.access_token or is_privileged_supabase_key(self.settings.supabase_key or ""):
                raise ValueError("Booking requires a signed-in account and a publishable Supabase key.")
            self._booking_client = get_supabase_client(self.settings, access_token=self.user.access_token)
        return self._booking_client

    def get_db(self) -> Any:
        if self.user.role == "patient":
            return self.booking_db()
        if self._db is None:
            self._db = get_supabase_client(
                self.settings,
                access_token=self.user.access_token,
            )
        return self._db

    def resolve_clinic_id(self) -> int:
        """Resolve the authoritative integer clinic_id for clinic/doctor/nurse operations."""
        if self._resolved_clinic_id is not None:
            return int(self._resolved_clinic_id)

        db = self.get_db()
        resp = (
            db.table(CLINICS_TABLE)
            .select("id")
            .eq("owner_id", self.user.user_id)
            .limit(1)
            .execute()
        )
        rows = resp.data or []
        if rows and rows[0].get("id") is not None:
            self._resolved_clinic_id = int(rows[0]["id"])
            return self._resolved_clinic_id

        raise ValueError(
            "Could not determine clinic_id for this user. Ensure the account owns a clinic "
            "or pass X-Dev-Clinic-Id / --clinic-id."
        )

    def notify(self, tool_name: str, args: dict[str, Any]) -> None:
        log_tool_audit(self.user, tool_name, args)
        if self._on_tool_call is not None:
            self._on_tool_call(tool_name, args)


def clamp_limit(limit: int, maximum: int = MAX_LIMIT) -> int:
    return max(1, min(int(limit), maximum))


def validate_clinic_id(clinic_id: int | str) -> int:
    if isinstance(clinic_id, bool):
        raise ValueError("clinic_id must be a positive integer.")
    try:
        val = int(clinic_id)
    except (TypeError, ValueError) as exc:
        raise ValueError(
            f"Invalid clinic_id '{clinic_id}'. Expected a positive integer."
        ) from exc
    if val <= 0:
        raise ValueError("clinic_id must be a positive integer.")
    return val


def validate_iso_date(value: str, field_name: str = "date") -> str:
    cleaned = value.strip()
    if not cleaned:
        raise ValueError(f"{field_name} is required in YYYY-MM-DD format.")
    try:
        datetime.strptime(cleaned, "%Y-%m-%d")
    except ValueError as exc:
        raise ValueError(
            f"Invalid {field_name} '{value}'. Expected YYYY-MM-DD format."
        ) from exc
    return cleaned


def validate_time_str(value: str, field_name: str = "time") -> str:
    cleaned = value.strip()
    if not cleaned:
        raise ValueError(f"{field_name} is required in HH:MM or HH:MM:SS format.")
    for fmt in ("%H:%M:%S", "%H:%M"):
        try:
            parsed = datetime.strptime(cleaned, fmt)
            return parsed.strftime("%H:%M:%S")
        except ValueError:
            continue
    raise ValueError(
        f"Invalid {field_name} '{value}'. Expected HH:MM or HH:MM:SS (24-hour) format."
    )


def validate_appointment_status(value: str, field_name: str = "status") -> str:
    cleaned = value.strip().lower().replace(" ", "_").replace("-", "_")
    if cleaned not in APPOINTMENT_STATUSES:
        raise ValueError(
            f"Invalid {field_name} '{value}'. Allowed values: {', '.join(sorted(APPOINTMENT_STATUSES))}."
        )
    return cleaned


def normalize_period_id(value: str) -> str:
    cleaned = value.strip().lower()
    if not cleaned:
        raise ValueError(
            "period_id is required (e.g. 'morning', 'evening', or 'night')."
        )
    if cleaned in PERIOD_ALIASES:
        return PERIOD_ALIASES[cleaned]
    tokens = [tok for tok in re.split(r"[\s_\-/]+", cleaned) if tok]
    for tok in tokens:
        if tok in PERIOD_ALIASES:
            return PERIOD_ALIASES[tok]
    for alias, canonical in PERIOD_ALIASES.items():
        # Only allow substring matching for multi-character non-ASCII/long aliases,
        # never short ASCII strings like 'am' that appear inside unrelated words.
        if len(alias) >= 4 and alias in cleaned:
            return canonical
    raise ValueError(
        f"Invalid period_id '{value}'. Expected 'morning', 'evening', or 'night'."
    )


def default_scheduled_time(period_id: str) -> str:
    return PERIOD_DEFAULT_TIMES.get(period_id, "14:00:00")


def parse_number(raw: Any) -> float | None:
    if raw is None or isinstance(raw, bool):
        return None
    if isinstance(raw, (int, float)):
        return float(raw)
    text = str(raw).strip()
    if not text:
        return None
    try:
        return float(text)
    except ValueError:
        return None


def _clinic_timezone():
    return ZoneInfo("Africa/Cairo")


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def utc_today_iso() -> str:
    """Return today's date in the clinic's local timezone (Africa/Cairo)."""
    return datetime.now(_clinic_timezone()).date().isoformat()


def parse_iso_timestamp(raw: Any) -> datetime | None:
    if not raw:
        return None
    text = str(raw).strip()
    if not text:
        return None
    if text.endswith("Z"):
        text = text[:-1] + "+00:00"
    try:
        return datetime.fromisoformat(text)
    except ValueError:
        return None


def default_clinic_settings(clinic_id: int) -> dict[str, Any]:
    return {
        "clinic_id": clinic_id,
        "is_open": True,
        "temporary_closure": False,
        "daily_limit": DEFAULT_DAILY_LIMIT,
        "average_visit_minutes": DEFAULT_AVERAGE_VISIT_MINUTES,
        "break_start": None,
        "break_end": None,
    }


def get_clinic_settings(db: Any, clinic_id: int) -> dict[str, Any]:
    """Fetch a clinic's `clinic_settings` row, falling back to schema defaults."""
    resp = (
        db.table(CLINIC_SETTINGS_TABLE)
        .select("*")
        .eq("clinic_id", clinic_id)
        .limit(1)
        .execute()
    )
    rows = resp.data or []
    if rows:
        merged = default_clinic_settings(clinic_id)
        merged.update(rows[0])
        return merged
    return default_clinic_settings(clinic_id)


def get_clinic_settings_map(db: Any) -> dict[int, dict[str, Any]]:
    """Fetch all `clinic_settings` rows keyed by integer clinic_id."""
    resp = db.table(CLINIC_SETTINGS_TABLE).select("*").execute()
    out: dict[int, dict[str, Any]] = {}
    for row in resp.data or []:
        cid = row.get("clinic_id")
        if cid is not None:
            merged = default_clinic_settings(int(cid))
            merged.update(row)
            out[int(cid)] = merged
    return out


def compute_rating_stats(reviews: list[dict[str, Any]]) -> dict[str, Any]:
    breakdown = {str(star): 0 for star in range(1, 6)}
    ratings: list[int] = []
    for rev in reviews:
        r = rev.get("rating")
        if isinstance(r, (int, float)) and 1 <= int(r) <= 5:
            star = int(r)
            ratings.append(star)
            breakdown[str(star)] += 1
    avg = round(sum(ratings) / len(ratings), 2) if ratings else None
    return {
        "average_rating": avg,
        "review_count": len(ratings),
        "rating_breakdown": breakdown,
    }


def get_clinic_rating_stats_map(db: Any) -> dict[int, dict[str, Any]]:
    """Aggregate review ratings per clinic_id."""
    resp = db.table(REVIEWS_TABLE).select("clinic_id, rating").execute()
    grouped: dict[int, list[dict[str, Any]]] = {}
    for row in resp.data or []:
        cid = row.get("clinic_id")
        if cid is not None:
            grouped.setdefault(int(cid), []).append(row)
    return {cid: compute_rating_stats(rows) for cid, rows in grouped.items()}


def format_clinic_summary(
    clinic: dict[str, Any],
    settings_row: dict[str, Any] | None = None,
    rating_stats: dict[str, Any] | None = None,
) -> dict[str, Any]:
    cid = int(clinic["id"])
    cfg = settings_row or default_clinic_settings(cid)
    stats = rating_stats or {
        "average_rating": None,
        "review_count": 0,
    }
    is_open = bool(cfg.get("is_open", True))
    temp_closed = bool(cfg.get("temporary_closure", False))
    return {
        "id": cid,
        "owner_id": clinic.get("owner_id"),
        "name": clinic.get("name"),
        "doctor_name": clinic.get("doctor_name"),
        "specialty": clinic.get("specialty"),
        "phone": clinic.get("phone"),
        "address": clinic.get("address"),
        "area": clinic.get("area"),
        "price": parse_number(clinic.get("price")),
        "latitude": clinic.get("latitude"),
        "longitude": clinic.get("longitude"),
        "is_open": is_open,
        "temporary_closure": temp_closed,
        "accepting_bookings": is_open and not temp_closed,
        "daily_limit": cfg.get("daily_limit", DEFAULT_DAILY_LIMIT),
        "average_visit_minutes": cfg.get(
            "average_visit_minutes", DEFAULT_AVERAGE_VISIT_MINUTES
        ),
        "average_rating": stats.get("average_rating"),
        "review_count": stats.get("review_count", 0),
    }


def fetch_clinic_appointments_for_date(
    db: Any,
    clinic_id: int,
    date_str: str,
) -> list[dict[str, Any]]:
    """Fetch all appointments for a clinic on a YYYY-MM-DD date ordered by queue_number."""
    resp = (
        db.table(APPOINTMENTS_TABLE)
        .select("*")
        .eq("clinic_id", clinic_id)
        .eq("appointment_date", date_str)
        .execute()
    )
    rows = list(resp.data or [])
    rows.sort(
        key=lambda r: (int(r.get("queue_number") or 0), str(r.get("created_at") or ""))
    )
    return rows


def allocate_next_queue_number(existing_appointments: list[dict[str, Any]]) -> int:
    max_q = max(
        (int(a.get("queue_number") or 0) for a in existing_appointments),
        default=0,
    )
    return max_q + 1


def find_appointment_by_id_or_ref(
    db: Any,
    identifier: str,
    *,
    clinic_id: int | None = None,
    patient_profile_id: str | None = None,
) -> dict[str, Any] | None:
    """Locate an appointment by its `id` or `reference`, with optional tenant scoping."""
    cleaned = identifier.strip()
    if not cleaned:
        return None

    for col in ("id", "reference"):
        try:
            query = db.table(APPOINTMENTS_TABLE).select("*").eq(col, cleaned)
            if clinic_id is not None:
                query = query.eq("clinic_id", clinic_id)
            if patient_profile_id is not None:
                query = query.eq("patient_profile_id", patient_profile_id)
            resp = query.limit(1).execute()
            rows = resp.data or []
            if rows:
                return rows[0]
        except Exception:
            # e.g. invalid UUID syntax when trying `id` on a non-UUID reference string
            continue
    return None


def ensure_clinic_patient(
    db: Any,
    *,
    clinic_id: int,
    full_name: str,
    phone: str = "",
    email: str | None = None,
    patient_profile_id: str | None = None,
) -> dict[str, Any] | None:
    """Find or create a `clinic_patients` roster record for a clinic."""
    try:
        if patient_profile_id:
            resp = (
                db.table(CLINIC_PATIENTS_TABLE)
                .select("*")
                .eq("clinic_id", clinic_id)
                .eq("patient_profile_id", patient_profile_id)
                .limit(1)
                .execute()
            )
            if resp.data:
                return resp.data[0]

        cleaned_phone = phone.strip()
        if cleaned_phone:
            resp = (
                db.table(CLINIC_PATIENTS_TABLE)
                .select("*")
                .eq("clinic_id", clinic_id)
                .eq("phone", cleaned_phone)
                .limit(1)
                .execute()
            )
            if resp.data:
                return resp.data[0]

        payload: dict[str, Any] = {
            "clinic_id": clinic_id,
            "full_name": full_name.strip(),
            "phone": cleaned_phone or None,
            "email": email.strip() if email and email.strip() else None,
            "patient_profile_id": patient_profile_id,
        }
        inserted = db.table(CLINIC_PATIENTS_TABLE).insert(payload).execute()
        if inserted.data:
            return inserted.data[0]
    except Exception:
        return None
    return None


def create_notification(
    db: Any,
    *,
    recipient_id: str | None,
    kind: str,
    title: str,
    message: str,
) -> None:
    """Insert a row into `account_notifications` (non-fatal on failure)."""
    if not recipient_id:
        return
    try:
        db.table(NOTIFICATIONS_TABLE).insert(
            {
                "recipient_id": recipient_id,
                "kind": kind,
                "title": title,
                "message": message,
                "is_read": False,
            }
        ).execute()
    except Exception:
        pass


def notify_appointment_event(
    db: Any,
    *,
    status: str,
    queue_number: int,
    appointment_date: str,
    patient_profile_id: str | None = None,
    clinic_owner_id: str | None = None,
) -> None:
    """Send status change notifications to patient and/or clinic owner."""
    kind, title = STATUS_NOTIFICATION_META.get(status, ("queue", f"تحديث الحجز ({status})"))
    msg = f"رقم الدور: {queue_number} - {appointment_date}"
    if patient_profile_id:
        create_notification(
            db,
            recipient_id=patient_profile_id,
            kind=kind,
            title=title,
            message=msg,
        )
    if clinic_owner_id:
        create_notification(
            db,
            recipient_id=clinic_owner_id,
            kind=kind,
            title=title,
            message=msg,
        )


def generate_reference() -> str:
    return str(uuid.uuid4())
