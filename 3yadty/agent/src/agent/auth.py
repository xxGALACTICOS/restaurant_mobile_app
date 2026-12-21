from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Literal

from fastapi import Header, HTTPException, Request, status

from agent.config import Settings
from agent.db.supabase_client import (
    get_supabase_client,
    verify_supabase_access_token,
)

Role = Literal["patient", "clinic", "nurse", "doctor"]
VALID_ROLES: frozenset[str] = frozenset({"patient", "clinic", "nurse", "doctor"})


@dataclass(frozen=True)
class UserContext:
    """Verified identity and role for the authenticated caller."""

    user_id: str
    role: Role
    clinic_id: int | None = None
    access_token: str | None = None


def _parse_role(raw_role: Any) -> Role:
    if isinstance(raw_role, str):
        normalized = raw_role.strip().lower()
        if normalized in VALID_ROLES:
            return normalized  # type: ignore[return-value]
    raise HTTPException(
        status_code=status.HTTP_403_FORBIDDEN,
        detail=(
            "Authenticated user does not have a valid role "
            "(patient, clinic, nurse, or doctor)."
        ),
    )


def _parse_optional_clinic_id(raw: Any) -> int | None:
    if raw is None:
        return None
    if isinstance(raw, bool):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Invalid clinic_id: must be an integer.",
        )
    if isinstance(raw, int):
        return raw
    text = str(raw).strip()
    if not text:
        return None
    try:
        return int(text)
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Invalid clinic_id '{text}': must be an integer.",
        ) from exc


def verify_supabase_token(
    token: str,
    settings: Settings,
    *,
    requested_role: str | None = None,
) -> UserContext:
    """Verify a Supabase JWT and resolve the caller's role and clinic scope."""
    try:
        claims = verify_supabase_access_token(token, settings)
    except ValueError as exc:
        msg = str(exc)
        if "Missing Supabase configuration" in msg:
            raise HTTPException(
                status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
                detail=msg,
            ) from exc
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or expired Supabase authorization token.",
        ) from exc
    except Exception as exc:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or expired Supabase authorization token.",
        ) from exc

    uid = claims.get("id", "")
    if not uid:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid Supabase token: missing user id.",
        )

    # Never trust self-writable `user_metadata` for role or tenant clinic_id.
    # Only server-controlled `app_metadata` may act as fallback when DB lookup has no row.
    app_meta = claims.get("app_metadata") or {}

    raw_role = app_meta.get("role")
    clinic_id_raw: Any = None

    # Resolve authoritative role from `profiles` and clinic ownership from `clinics`.
    try:
        client = get_supabase_client(settings, access_token=token)
        prof_resp = (
            client.table("profiles")
            .select("role")
            .eq("id", uid)
            .limit(1)
            .execute()
        )
        prof_rows = prof_resp.data or []
        if prof_rows and prof_rows[0].get("role"):
            raw_role = prof_rows[0]["role"]

        clinic_resp = (
            client.table("clinics")
            .select("id")
            .eq("owner_id", uid)
            .limit(1)
            .execute()
        )
        clinic_rows = clinic_resp.data or []
        if clinic_rows and clinic_rows[0].get("id") is not None:
            clinic_id_raw = clinic_rows[0]["id"]
            if not raw_role:
                raw_role = "clinic"
        elif app_meta.get("clinic_id") is not None:
            # Allow server-assigned staff (e.g. nurse) clinic scope via admin app_metadata only.
            clinic_id_raw = app_meta.get("clinic_id")
    except HTTPException:
        raise
    except Exception as exc:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Unable to verify user profile and clinic permissions.",
        ) from exc

    role = _parse_role(raw_role)
    # Clinic owners / doctors may switch between staff assistant modes
    # (clinic / doctor / nurse) within their own verified clinic scope.
    # Patients are strictly locked to the patient role.
    if role in {"clinic", "doctor"} and requested_role:
        normalized_req = requested_role.strip().lower()
        if normalized_req in {"clinic", "doctor", "nurse"}:
            role = normalized_req  # type: ignore[assignment]

    resolved_clinic_id = _parse_optional_clinic_id(clinic_id_raw)

    return UserContext(
        user_id=uid,
        role=role,
        clinic_id=resolved_clinic_id,
        access_token=token,
    )


def get_current_user(
    request: Request,
    authorization: str | None = Header(default=None),
    x_agent_role: str | None = Header(default=None, alias="X-Agent-Role"),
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
        return verify_supabase_token(token, settings, requested_role=x_agent_role)

    if settings.allow_dev_auth_headers and x_dev_user_id and x_dev_role:
        uid = x_dev_user_id.strip()
        role = _parse_role(x_dev_role)
        cid = _parse_optional_clinic_id(x_dev_clinic_id)
        return UserContext(
            user_id=uid,
            role=role,
            clinic_id=cid,
            access_token=None,
        )

    hint = (
        " Send 'Authorization: Bearer <supabase_access_token>' "
        "(or X-Dev-User-Id & X-Dev-Role in local dev)."
        if settings.allow_dev_auth_headers
        else " Send 'Authorization: Bearer <supabase_access_token>'."
    )
    raise HTTPException(
        status_code=status.HTTP_401_UNAUTHORIZED,
        detail=f"Missing authentication credentials.{hint}",
    )
