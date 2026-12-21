from __future__ import annotations

from typing import Any, Callable

from agent.auth import UserContext
from agent.config import Settings
from agent.tools.clinic_tools import create_clinic_tools
from agent.tools.common import ToolCallback, ToolContext
from agent.tools.directory_tools import create_directory_tools
from agent.tools.doctor_tools import create_doctor_tools
from agent.tools.notification_tools import create_notification_tools
from agent.tools.nurse_tools import create_nurse_tools
from agent.tools.patient_tools import create_patient_tools
from agent.tools.utility_tools import create_utility_tools


def build_tools_for_user(
    user: UserContext,
    settings: Settings,
    *,
    supabase_client: Any | None = None,
    on_tool_call: ToolCallback | None = None,
) -> list[Callable[..., Any]]:
    """Return ONLY the tools authorized for the user's verified role."""
    ctx = ToolContext(
        user=user,
        settings=settings,
        db=supabase_client,
        on_tool_call=on_tool_call,
    )

    if user.role == "patient":
        role_tools = create_patient_tools(ctx)
    elif user.role == "clinic":
        role_tools = create_clinic_tools(ctx)
    elif user.role == "nurse":
        role_tools = create_nurse_tools(ctx)
    elif user.role == "doctor":
        role_tools = create_doctor_tools(ctx)
    else:
        raise ValueError(f"Unsupported role: {user.role}")

    return [
        *create_directory_tools(ctx),
        *role_tools,
        *create_notification_tools(ctx),
        *create_utility_tools(on_tool_call=lambda name, args: ctx.notify(name, args)),
    ]
