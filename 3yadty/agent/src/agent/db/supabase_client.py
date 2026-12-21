from __future__ import annotations

from typing import Any

from supabase import Client, create_client

from agent.config import Settings


def get_supabase_client(
    settings: Settings,
    *,
    access_token: str | None = None,
) -> Client:
    """Create a Supabase client configured from settings.

    When `access_token` (a Supabase Auth user JWT) is supplied, it is attached
    to the PostgREST client so Row Level Security (`auth.uid()`) applies.
    """
    url, key = settings.require_supabase_config()
    client = create_client(url, key)
    if access_token:
        client.postgrest.auth(access_token)
    return client


def verify_supabase_access_token(
    access_token: str,
    settings: Settings,
) -> dict[str, Any]:
    """Verify a Supabase Auth JWT and return normalized user claims."""
    client = get_supabase_client(settings)
    user_response = client.auth.get_user(access_token)
    user = getattr(user_response, "user", None)
    if user is None:
        raise ValueError("Invalid or expired Supabase authorization token.")

    return {
        "id": str(getattr(user, "id", "") or "").strip(),
        "email": getattr(user, "email", None),
        "user_metadata": dict(getattr(user, "user_metadata", None) or {}),
        "app_metadata": dict(getattr(user, "app_metadata", None) or {}),
    }
