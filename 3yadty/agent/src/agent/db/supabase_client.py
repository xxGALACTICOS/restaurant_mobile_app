from __future__ import annotations

import base64
import json
from typing import Any

from supabase import Client, create_client

from agent.config import Settings


def is_privileged_supabase_key(key: str) -> bool:
    """Return True if `key` is a Supabase secret (`sb_secret_...`) or `service_role` JWT."""
    cleaned = (key or "").strip()
    if cleaned.startswith("sb_secret_"):
        return True
    if cleaned.count(".") == 2:
        try:
            payload = cleaned.split(".")[1]
            payload += "=" * (-len(payload) % 4)
            claims = json.loads(base64.urlsafe_b64decode(payload))
            return claims.get("role") == "service_role"
        except Exception:
            return False
    return False


def get_supabase_client(
    settings: Settings,
    *,
    access_token: str | None = None,
) -> Client:
    """Create a Supabase client configured from settings.

    When configured with a publishable/anon key and `access_token` is supplied,
    attaches the user JWT to PostgREST so RLS applies.

    When configured with a server-side secret / `service_role` key, keeps the
    privileged key for PostgREST after JWT verification in `auth.py`, because
    agent tools enforce strict `user_id`/`clinic_id` scoping in Python and need
    server-side access for operations blocked by direct client RLS (such as
    inserting into `appointments`, `clinic_patients`, `account_notifications`,
    or computing clinic-wide queue availability).
    """
    url, key = settings.require_supabase_config()
    client = create_client(url, key)
    if access_token and not is_privileged_supabase_key(key):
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
