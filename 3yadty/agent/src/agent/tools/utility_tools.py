from __future__ import annotations

from datetime import datetime, timezone
from typing import Any, Callable


def create_utility_tools(
    on_tool_call: Callable[[str, dict[str, Any]], None] | None = None,
) -> list[Callable[..., dict[str, Any]]]:
    """Build simple general-purpose utility tools for the agent."""

    def get_current_time() -> dict[str, Any]:
        """Get the current UTC date and time in ISO-8601 format.

        Returns:
            A dictionary containing the current UTC timestamp and date.
        """
        if on_tool_call is not None:
            on_tool_call("get_current_time", {})
        now = datetime.now(timezone.utc)
        return {
            "ok": True,
            "utc_iso": now.isoformat(),
            "utc_date": now.date().isoformat(),
        }

    return [get_current_time]
