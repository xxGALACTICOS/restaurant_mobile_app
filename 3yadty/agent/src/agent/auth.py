from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Literal

from fastapi import Header, HTTPException, Request, status

from agent.config import Settings
from agent.db.supabase_client import create_user_supabase_client

Role = Literal["patient", "nurse", "doctor"]
VALID_ROLES: frozenset[str] = frozenset({"patient", "nurse", "doctor"})


@dataclass(frozen=True)
class UserContext:
    """Verified identity and role for the authenticated caller."""

    user_id: str
    role: Role
    clinic_id: str | None = None
    access_token: str | None = None


def _parse_role(raw_role: Any) -> Role:
    if isinstance(raw_role, str):
        normalized = raw_role.strip().lower()
        if normalized in VALID_ROLES:
            return normalized  # type: ignore[return-value]
    raise HTTPException(
        status_code=status.HTTP_403_FORBIDDEN,
        detail="Authenticated user does not have a valid role (patient, nurse, or doctor).",
    )


def verify_supabase_token(token: str, settings: Settings) -> UserContext:
    """Verify a Supabase JWT and resolve the caller's role and clinic scope."""
    try:
        client = create_user_supabase_client(settings, access_token=token)
        auth_resp = client.auth.get_user(token)
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=str(exc),
        ) from exc
    except Exception as exc:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or expired authorization token.",
        ) from exc

    user = getattr(auth_resp, "user", None)
    if user is None:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or expired authorization token.",
        )

    app_meta = getattr(user, "app_metadata", None) or {}
    user_meta = getattr(user, "user_metadata", None) or {}

    # Prefer server-managed app_metadata over client-editable user_metadata.
    raw_role = app_meta.get("role") or user_meta.get("role")
    clinic_id = app_meta.get("clinic_id") or user_meta.get("clinic_id")

    # Fallback: read role/clinic_id from the user's own profile row (protected by RLS).
    if not raw_role:
        try:
            profile_resp = (
                client.table("profiles")
                .select("role, clinic_id")
                .eq("id", user.id)
                .limit(1)
                .execute()
            )
            rows = profile_resp.data or []
            if rows:
                raw_role = rows[0].get("role")
                clinic_id = clinic_id or rows[0].get("clinic_id")
        except Exception:
            pass

    return UserContext(
        user_id=str(user.id),
        role=_parse_role(raw_role),
        clinic_id=str(clinic_id) if clinic_id else None,
        access_token=token,
    )


def get_current_user(
    request: Request,
    authorization: str | None = Header(default=None),
    x_dev_user_id: str | None = Header(default=None, alias="X-Dev-User-Id"),
    x_dev_role: str | None = Header(default=None, alias="X-Dev-Role"),
    x_dev_clinic_id: str | None = Header(default=None, alias="X-Dev-Clinic-Id"),
) -> UserContext:
    """FastAPI dependency that authenticates each request into a UserContext."""
    settings: Settings = request.app.state.settings

    if authorization and authorization.lower().startswith("bearer "):
        token = authorization[7:].strip()
        if not token:
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Empty Bearer token.",
            )
        return verify_supabase_token(token, settings)

    if settings.allow_dev_auth_headers and x_dev_user_id and x_dev_role:
        return UserContext(
            user_id=x_dev_user_id.strip(),
            role=_parse_role(x_dev_role),
            clinic_id=x_dev_clinic_id.strip() if x_dev_clinic_id else None,
            access_token=None,
        )

    hint = (
        " Send 'Authorization: Bearer <supabase_jwt>' (or X-Dev-User-Id & X-Dev-Role in local dev)."
        if settings.allow_dev_auth_headers
        else " Send 'Authorization: Bearer <supabase_jwt>'."
    )
    raise HTTPException(
        status_code=status.HTTP_401_UNAUTHORIZED,
        detail=f"Missing authentication credentials.{hint}",
    )
