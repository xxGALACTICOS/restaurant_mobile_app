from __future__ import annotations

import threading
import uuid
from typing import Callable

from agent.agent import BasicAgent
from agent.auth import UserContext

AgentFactory = Callable[[UserContext], BasicAgent]


class SessionStore:
    """In-memory chat session store strictly scoped by (user_id, session_id).

    Scoping by user_id ensures one user can never access another user's session.
    Replace with a Supabase/Redis-backed store when scaling to multiple workers.
    """

    def __init__(self, agent_factory: AgentFactory) -> None:
        self._agent_factory = agent_factory
        self._lock = threading.Lock()
        self._sessions: dict[tuple[str, str], BasicAgent] = {}

    def get_or_create(
        self,
        user: UserContext,
        session_id: str | None = None,
    ) -> tuple[str, BasicAgent]:
        sid = (session_id or "").strip() or str(uuid.uuid4())
        key = (user.user_id, sid)
        with self._lock:
            existing = self._sessions.get(key)
            if existing is not None and existing.user.role == user.role:
                return sid, existing
            agent = self._agent_factory(user)
            self._sessions[key] = agent
            return sid, agent

    def delete(self, user_id: str, session_id: str) -> bool:
        key = (user_id, session_id.strip())
        with self._lock:
            return self._sessions.pop(key, None) is not None
