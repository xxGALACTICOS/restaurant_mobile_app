from __future__ import annotations

from typing import Any, Callable

from agent.tools.clinic_tools import create_nurse_clinic_tools
from agent.tools.common import ToolContext


def create_nurse_tools(ctx: ToolContext) -> list[Callable[..., dict[str, Any]]]:
    """Tools available ONLY to authenticated nurses, scoped to their clinic."""
    return create_nurse_clinic_tools(ctx)
