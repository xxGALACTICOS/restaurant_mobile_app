from __future__ import annotations

import inspect
import threading
import uuid
from typing import Any, Callable

from agent.agent import BasicAgent
from agent.auth import UserContext
from agent.db.conversation_store import ConversationRepository

AgentFactory = Callable[..., BasicAgent]


def _invoke_factory(
    factory: AgentFactory,
    user: UserContext,
    history: list[dict[str, Any]],
) -> BasicAgent:
    sig = inspect.signature(factory)
    if "history" in sig.parameters or any(
        p.kind == inspect.Parameter.VAR_KEYWORD for p in sig.parameters.values()
    ):
        return factory(user, history=history)
    return factory(user)


class SessionStore:
    """Chat session store scoped by (user_id, session_id) with database persistence.

    When a `ConversationRepository` is attached, conversations and messages are
    persisted in Supabase (with SQLite fallback if conversation tables aren't
    migrated yet), and resuming an existing `session_id` automatically restores
    prior messages into Gemini's conversation history.
    """

    def __init__(
        self,
        agent_factory: AgentFactory,
        *,
        repository: ConversationRepository | None = None,
    ) -> None:
        self._agent_factory = agent_factory
        self._repository = repository
        self._lock = threading.Lock()
        self._sessions: dict[tuple[str, str], BasicAgent] = {}

    @property
    def repository(self) -> ConversationRepository | None:
        return self._repository

    def get_or_create(
        self,
        user: UserContext,
        session_id: str | None = None,
    ) -> tuple[str, BasicAgent]:
        if self._repository is not None:
            sid = self._repository.ensure_conversation(user, session_id)
        else:
            sid = (session_id or "").strip() or str(uuid.uuid4())

        key = (user.user_id, sid)
        with self._lock:
            existing = self._sessions.get(key)
            if existing is not None and existing.user.role == user.role:
                return sid, existing

            prior_messages: list[dict[str, Any]] = []
            if self._repository is not None:
                prior_messages = self._repository.get_messages(user, sid) or []

            agent = _invoke_factory(self._agent_factory, user, prior_messages)
            self._sessions[key] = agent
            return sid, agent

    def save_turn_messages(
        self,
        user: UserContext,
        session_id: str,
        *,
        user_message: str,
        assistant_reply: str | None = None,
        tool_calls: list[dict[str, Any]] | None = None,
    ) -> None:
        if self._repository is None:
            return
        self._repository.append_message(
            user=user,
            session_id=session_id,
            sender="user",
            content=user_message,
        )
        if assistant_reply is not None and assistant_reply.strip():
            self._repository.append_message(
                user=user,
                session_id=session_id,
                sender="assistant",
                content=assistant_reply,
                tool_calls=tool_calls or [],
            )

    def save_user_message(
        self,
        user: UserContext,
        session_id: str,
        content: str,
    ) -> None:
        if self._repository is None:
            return
        self._repository.append_message(
            user=user,
            session_id=session_id,
            sender="user",
            content=content,
        )

    def save_assistant_message(
        self,
        user: UserContext,
        session_id: str,
        content: str,
        tool_calls: list[dict[str, Any]] | None = None,
    ) -> None:
        if self._repository is None or not content.strip():
            return
        self._repository.append_message(
            user=user,
            session_id=session_id,
            sender="assistant",
            content=content,
            tool_calls=tool_calls or [],
        )

    def list_sessions(
        self,
        user: UserContext,
        *,
        role: str | None = None,
        limit: int = 30,
    ) -> list[dict[str, Any]]:
        if self._repository is not None:
            return self._repository.list_conversations(user, role=role, limit=limit)

        with self._lock:
            out: list[dict[str, Any]] = []
            for (uid, sid), agent in self._sessions.items():
                if uid != user.user_id:
                    continue
                if role and agent.user.role != role:
                    continue
                out.append(
                    {
                        "id": sid,
                        "user_id": uid,
                        "role": agent.user.role,
                        "clinic_id": agent.user.clinic_id,
                        "title": "",
                        "message_count": 0,
                        "created_at": "",
                        "updated_at": "",
                    }
                )
            return out[:limit]

    def get_session_messages(
        self,
        user: UserContext,
        session_id: str,
        *,
        limit: int = 200,
    ) -> list[dict[str, Any]] | None:
        if self._repository is not None:
            return self._repository.get_messages(user, session_id, limit=limit)
        with self._lock:
            if (user.user_id, session_id.strip()) in self._sessions:
                return []
        return None

    def delete(self, user: UserContext | str, session_id: str) -> bool:
        sid = session_id.strip()
        uid = user.user_id if isinstance(user, UserContext) else user
        key = (uid, sid)
        with self._lock:
            mem_deleted = self._sessions.pop(key, None) is not None

        db_deleted = False
        if self._repository is not None and isinstance(user, UserContext):
            db_deleted = self._repository.delete_conversation(user, sid)
        return mem_deleted or db_deleted
