from __future__ import annotations

import json
import logging
from datetime import datetime, timezone
from typing import Any

from agent.auth import UserContext

logger = logging.getLogger("agent.audit")


def log_tool_audit(
    user: UserContext,
    tool_name: str,
    args: dict[str, Any],
) -> None:
    """Emit a structured audit log entry for every tool call."""
    event = {
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "user_id": user.user_id,
        "role": user.role,
        "clinic_id": user.clinic_id,
        "tool": tool_name,
        "args": args,
    }
    logger.info(json.dumps(event, ensure_ascii=False, default=str))
