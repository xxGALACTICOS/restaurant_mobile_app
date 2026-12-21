from __future__ import annotations

import os
from dataclasses import dataclass

from dotenv import load_dotenv

DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"


def _parse_bool(raw: str | None, default: bool = False) -> bool:
    if raw is None:
        return default
    return raw.strip().lower() in {"1", "true", "yes", "on"}


def _parse_csv(raw: str | None, default: tuple[str, ...] = ("*",)) -> tuple[str, ...]:
    if not raw or not raw.strip():
        return default
    items = tuple(part.strip() for part in raw.split(",") if part.strip())
    return items or default


@dataclass(frozen=True)
class Settings:
    """Application settings loaded from environment variables / .env."""

    gemini_api_key: str | None
    gemini_model: str = DEFAULT_GEMINI_MODEL
    supabase_url: str | None = None
    supabase_key: str | None = None
    allow_dev_auth_headers: bool = False
    cors_origins: tuple[str, ...] = ("*",)

    @classmethod
    def from_env(cls, env_file: str | None = None) -> Settings:
        """Load settings from `.env` and process environment."""
        load_dotenv(dotenv_path=env_file, override=False)

        gemini_api_key = (
            os.getenv("GEMINI_NEON_API_KEY") or os.getenv("GEMINI_API_KEY") or ""
        ).strip() or None
        gemini_model = (
            os.getenv("GEMINI_MODEL", DEFAULT_GEMINI_MODEL).strip()
            or DEFAULT_GEMINI_MODEL
        )
        supabase_url = (os.getenv("SUPABASE_URL") or "").strip() or None
        supabase_key = (
            os.getenv("SUPABASE_KEY")
            or os.getenv("SUPABASE_SERVICE_ROLE_KEY")
            or os.getenv("SUPABASE_ANON_KEY")
            or ""
        ).strip() or None
        allow_dev_auth_headers = _parse_bool(
            os.getenv("ALLOW_DEV_AUTH_HEADERS"),
            default=False,
        )
        cors_origins = _parse_csv(os.getenv("CORS_ORIGINS"), default=("*",))

        return cls(
            gemini_api_key=gemini_api_key,
            gemini_model=gemini_model,
            supabase_url=supabase_url,
            supabase_key=supabase_key,
            allow_dev_auth_headers=allow_dev_auth_headers,
            cors_origins=cors_origins,
        )

    def require_gemini_api_key(self) -> str:
        if not self.gemini_api_key:
            raise ValueError(
                "Missing Gemini API key. Set GEMINI_NEON_API_KEY (or GEMINI_API_KEY) in .env."
            )
        return self.gemini_api_key

    def require_supabase_config(self) -> tuple[str, str]:
        if not self.supabase_url or not self.supabase_key:
            raise ValueError(
                "Missing Supabase configuration. Set SUPABASE_URL and SUPABASE_KEY in .env."
            )
        return self.supabase_url, self.supabase_key
