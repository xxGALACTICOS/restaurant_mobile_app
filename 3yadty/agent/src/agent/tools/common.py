from __future__ import annotations

from datetime import datetime
from typing import Any, Callable

from supabase import Client

from agent.audit import log_tool_audit
from agent.auth import UserContext
from agent.config import Settings
from agent.db.supabase_client import create_user_supabase_client

MAX_LIMIT = 100
ToolCallback = Callable[[str, dict[str, Any]], None]

APPOINTMENT_STATUSES = frozenset({"scheduled", "checked_in", "completed", "cancelled"})
QUEUE_STATUSES = frozenset({"waiting", "in_triage", "with_doctor", "done"})
QUEUE_PRIORITIES = frozenset({"normal", "urgent"})


class ToolContext:
    """Shared lazy Supabase client and audit/callback helper for domain tools."""

    def __init__(
        self,
        *,
        user: UserContext,
        settings: Settings,
        client: Client | None = None,
        on_tool_call: ToolCallback | None = None,
    ) -> None:
        self.user = user
        self.settings = settings
        self._client = client
        self._on_tool_call = on_tool_call

    def get_client(self) -> Client:
        if self._client is None:
            self._client = create_user_supabase_client(
                self.settings,
                access_token=self.user.access_token,
            )
        return self._client

    def notify(self, tool_name: str, args: dict[str, Any]) -> None:
        log_tool_audit(self.user, tool_name, args)
        if self._on_tool_call is not None:
            self._on_tool_call(tool_name, args)


def clamp_limit(limit: int, maximum: int = MAX_LIMIT) -> int:
    return max(1, min(int(limit), maximum))


def validate_iso_datetime(value: str, field_name: str = "scheduled_at") -> str:
    cleaned = value.strip()
    if not cleaned:
        raise ValueError(f"{field_name} is required in ISO-8601 format (e.g. '2026-12-20T14:30:00Z').")
    try:
        normalized = cleaned.replace("Z", "+00:00")
        datetime.fromisoformat(normalized)
    except ValueError as exc:
        raise ValueError(
            f"Invalid {field_name} '{value}'. Expected ISO-8601 format (e.g. '2026-12-20T14:30:00Z')."
        ) from exc
    return cleaned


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


def validate_choice(value: str, allowed: frozenset[str], field_name: str) -> str:
    cleaned = value.strip().lower()
    if cleaned not in allowed:
        raise ValueError(
            f"Invalid {field_name} '{value}'. Allowed values: {', '.join(sorted(allowed))}."
        )
    return cleaned
