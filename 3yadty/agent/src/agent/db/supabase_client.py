from __future__ import annotations

from supabase import Client, create_client

from agent.config import Settings


def create_user_supabase_client(
    settings: Settings,
    *,
    access_token: str | None = None,
) -> Client:
    """Create a Supabase client scoped to the caller's JWT so RLS applies.

    Always configure SUPABASE_KEY with your anon/publishable key (not service_role)
    when forwarding end-user requests.
    """
    url, key = settings.require_supabase_credentials()
    client = create_client(url, key)
    if access_token:
        client.postgrest.auth(access_token)
    return client
