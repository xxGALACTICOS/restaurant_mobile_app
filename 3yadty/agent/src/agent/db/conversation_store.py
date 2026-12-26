from __future__ import annotations

import json
import logging
import sqlite3
from contextlib import closing
import threading
import uuid
from datetime import datetime, timezone
from pathlib import Path
from typing import TYPE_CHECKING, Any, Literal

from agent.config import Settings
from agent.db.supabase_client import get_supabase_client

if TYPE_CHECKING:
    from agent.auth import UserContext

logger = logging.getLogger("agent.conversations")

CONVERSATIONS_TABLE = "agent_conversations"
MESSAGES_TABLE = "agent_messages"

Sender = Literal["user", "assistant"]


def _utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def _parse_valid_uuid(raw: str | None) -> str | None:
    cleaned = (raw or "").strip()
    if not cleaned:
        return None
    try:
        return str(uuid.UUID(cleaned))
    except ValueError:
        return None


def _normalize_uuid_or_new(raw: str | None) -> str:
    return _parse_valid_uuid(raw) or str(uuid.uuid4())


def _is_missing_table_error(exc: Exception) -> bool:
    text = str(exc).lower()
    return (
        "pgrst205" in text
        or "42p01" in text
        or "could not find the table" in text
        or ("relation" in text and "does not exist" in text)
    )


def _derive_title(text: str, max_len: int = 80) -> str:
    single = " ".join(text.strip().split())
    if len(single) <= max_len:
        return single
    return single[: max_len - 1].rstrip() + "…"


class _SqliteConversationBackend:
    """Local SQLite database fallback used if Supabase conversation tables aren't created yet."""

    def __init__(self, db_path: Path) -> None:
        self.db_path = db_path
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self._lock = threading.Lock()
        self._init_schema()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(str(self.db_path), check_same_thread=False)
        conn.row_factory = sqlite3.Row
        conn.execute("PRAGMA foreign_keys = ON")
        return conn

    def _init_schema(self) -> None:
        with self._lock, closing(self._connect()) as conn, conn:
            conn.executescript(
                """
                CREATE TABLE IF NOT EXISTS agent_conversations (
                    id TEXT PRIMARY KEY,
                    user_id TEXT NOT NULL,
                    role TEXT NOT NULL,
                    clinic_id INTEGER,
                    title TEXT NOT NULL DEFAULT '',
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                );
                CREATE TABLE IF NOT EXISTS agent_messages (
                    id TEXT PRIMARY KEY,
                    conversation_id TEXT NOT NULL REFERENCES agent_conversations(id) ON DELETE CASCADE,
                    user_id TEXT NOT NULL,
                    sender TEXT NOT NULL,
                    content TEXT NOT NULL,
                    tool_calls TEXT NOT NULL DEFAULT '[]',
                    created_at TEXT NOT NULL
                );
                CREATE INDEX IF NOT EXISTS idx_sqlite_conv_user_updated
                    ON agent_conversations (user_id, updated_at DESC);
                CREATE INDEX IF NOT EXISTS idx_sqlite_msg_conv_created
                    ON agent_messages (conversation_id, created_at ASC);
                """
            )

    def get_conversation(self, user_id: str, session_id: str) -> dict[str, Any] | None:
        with self._lock, closing(self._connect()) as conn, conn:
            row = conn.execute(
                "SELECT * FROM agent_conversations WHERE id = ? AND user_id = ? LIMIT 1",
                (session_id, user_id),
            ).fetchone()
            return dict(row) if row else None

    def ensure_conversation(
        self,
        user: UserContext,
        session_id: str,
        title: str = "",
    ) -> dict[str, Any]:
        now = _utc_now_iso()
        with self._lock, closing(self._connect()) as conn, conn:
            existing = conn.execute(
                "SELECT * FROM agent_conversations WHERE id = ? LIMIT 1",
                (session_id,),
            ).fetchone()
            if existing:
                if existing["user_id"] != user.user_id:
                    # Never reuse another user's conversation ID; allocate a fresh one.
                    session_id = str(uuid.uuid4())
                else:
                    return dict(existing)

            conn.execute(
                """
                INSERT INTO agent_conversations
                    (id, user_id, role, clinic_id, title, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    session_id,
                    user.user_id,
                    user.role,
                    user.clinic_id,
                    title,
                    now,
                    now,
                ),
            )
            return {
                "id": session_id,
                "user_id": user.user_id,
                "role": user.role,
                "clinic_id": user.clinic_id,
                "title": title,
                "created_at": now,
                "updated_at": now,
            }

    def append_message(
        self,
        user: UserContext,
        session_id: str,
        sender: Sender,
        content: str,
        tool_calls: list[dict[str, Any]] | None = None,
    ) -> dict[str, Any]:
        now = _utc_now_iso()
        msg_id = str(uuid.uuid4())
        tools = list(tool_calls or [])
        with self._lock, closing(self._connect()) as conn, conn:
            conn.execute(
                """
                INSERT INTO agent_messages
                    (id, conversation_id, user_id, sender, content, tool_calls, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    msg_id,
                    session_id,
                    user.user_id,
                    sender,
                    content,
                    json.dumps(tools, ensure_ascii=False, default=str),
                    now,
                ),
            )
            if sender == "user":
                conv = conn.execute(
                    "SELECT title FROM agent_conversations WHERE id = ? AND user_id = ?",
                    (session_id, user.user_id),
                ).fetchone()
                if conv and not (conv["title"] or "").strip():
                    conn.execute(
                        "UPDATE agent_conversations SET title = ?, updated_at = ? WHERE id = ? AND user_id = ?",
                        (_derive_title(content), now, session_id, user.user_id),
                    )
                else:
                    conn.execute(
                        "UPDATE agent_conversations SET updated_at = ? WHERE id = ? AND user_id = ?",
                        (now, session_id, user.user_id),
                    )
            else:
                conn.execute(
                    "UPDATE agent_conversations SET updated_at = ? WHERE id = ? AND user_id = ?",
                    (now, session_id, user.user_id),
                )
        return {
            "id": msg_id,
            "conversation_id": session_id,
            "user_id": user.user_id,
            "sender": sender,
            "content": content,
            "tool_calls": tools,
            "created_at": now,
        }

    def list_conversations(
        self,
        user_id: str,
        role: str | None = None,
        limit: int = 30,
    ) -> list[dict[str, Any]]:
        with self._lock, closing(self._connect()) as conn, conn:
            if role:
                rows = conn.execute(
                    """
                    SELECT c.*,
                           (SELECT COUNT(*) FROM agent_messages m WHERE m.conversation_id = c.id) AS message_count
                    FROM agent_conversations c
                    WHERE c.user_id = ? AND c.role = ?
                    ORDER BY c.updated_at DESC
                    LIMIT ?
                    """,
                    (user_id, role, limit),
                ).fetchall()
            else:
                rows = conn.execute(
                    """
                    SELECT c.*,
                           (SELECT COUNT(*) FROM agent_messages m WHERE m.conversation_id = c.id) AS message_count
                    FROM agent_conversations c
                    WHERE c.user_id = ?
                    ORDER BY c.updated_at DESC
                    LIMIT ?
                    """,
                    (user_id, limit),
                ).fetchall()
            return [dict(r) for r in rows]

    def get_messages(
        self,
        user_id: str,
        session_id: str,
        limit: int = 200,
    ) -> list[dict[str, Any]] | None:
        with self._lock, closing(self._connect()) as conn, conn:
            conv = conn.execute(
                "SELECT id FROM agent_conversations WHERE id = ? AND user_id = ? LIMIT 1",
                (session_id, user_id),
            ).fetchone()
            if not conv:
                return None
            rows = conn.execute(
                """
                SELECT * FROM agent_messages
                WHERE conversation_id = ? AND user_id = ?
                ORDER BY created_at ASC, rowid ASC
                LIMIT ?
                """,
                (session_id, user_id, limit),
            ).fetchall()
            out: list[dict[str, Any]] = []
            for r in rows:
                d = dict(r)
                raw_tc = d.get("tool_calls")
                if isinstance(raw_tc, str):
                    try:
                        d["tool_calls"] = json.loads(raw_tc)
                    except json.JSONDecodeError:
                        d["tool_calls"] = []
                out.append(d)
            return out

    def delete_conversation(self, user_id: str, session_id: str) -> bool:
        with self._lock, closing(self._connect()) as conn, conn:
            cur = conn.execute(
                "DELETE FROM agent_conversations WHERE id = ? AND user_id = ?",
                (session_id, user_id),
            )
            return cur.rowcount > 0


class ConversationRepository:
    """Database-backed conversation store using Supabase with automatic SQLite fallback.

    Primary storage: Supabase tables `agent_conversations` and `agent_messages`
    (defined in `supabase/agent_conversations.sql`).

    If those tables have not been created in Supabase yet, automatically falls
    back to a local SQLite database so conversations are still persisted across
    restarts and screen reloads without losing any messages.
    """

    def __init__(
        self,
        settings: Settings,
        *,
        supabase_client: Any | None = None,
        sqlite_path: Path | None = None,
    ) -> None:
        self._settings = settings
        self._injected_client = supabase_client
        default_sqlite = Path(__file__).resolve().parents[3] / ".data" / "conversations.db"
        self._sqlite_path = sqlite_path or default_sqlite
        self._sqlite: _SqliteConversationBackend | None = None
        self._use_sqlite_fallback = False
        self._warned_fallback = False
        self._lock = threading.Lock()

    @property
    def storage_backend(self) -> str:
        if self._use_sqlite_fallback:
            return "sqlite_fallback"
        if self._injected_client is not None or (
            self._settings.supabase_url and self._settings.supabase_key
        ):
            return "supabase"
        return "sqlite_fallback"

    def _get_sqlite(self) -> _SqliteConversationBackend:
        with self._lock:
            if self._sqlite is None:
                self._sqlite = _SqliteConversationBackend(self._sqlite_path)
            return self._sqlite

    def _activate_fallback(self, exc: Exception) -> None:
        self._use_sqlite_fallback = True
        if not self._warned_fallback:
            self._warned_fallback = True
            logger.warning(
                "Supabase conversation tables (%s / %s) are not available yet (%s). "
                "Using local SQLite fallback at %s. Run supabase/agent_conversations.sql "
                "in Supabase SQL Editor to store conversations in Supabase.",
                CONVERSATIONS_TABLE,
                MESSAGES_TABLE,
                exc,
                self._sqlite_path,
            )

    def _get_supabase(self, user: UserContext) -> Any | None:
        if self._use_sqlite_fallback:
            return None
        if self._injected_client is not None:
            return self._injected_client
        if not self._settings.supabase_url or not self._settings.supabase_key:
            self._use_sqlite_fallback = True
            return None
        return get_supabase_client(self._settings, access_token=user.access_token)

    def ensure_conversation(
        self,
        user: UserContext,
        session_id: str | None = None,
        title: str = "",
    ) -> str:
        sid = _normalize_uuid_or_new(session_id)
        db = self._get_supabase(user)
        if db is not None:
            try:
                existing = (
                    db.table(CONVERSATIONS_TABLE)
                    .select("id, user_id")
                    .eq("id", sid)
                    .limit(1)
                    .execute()
                    .data
                    or []
                )
                if existing:
                    if str(existing[0].get("user_id") or "") == user.user_id:
                        return sid
                    # Never allow accessing another user's conversation ID.
                    sid = str(uuid.uuid4())

                now = _utc_now_iso()
                payload: dict[str, Any] = {
                    "id": sid,
                    "user_id": user.user_id,
                    "role": user.role,
                    "clinic_id": user.clinic_id,
                    "title": title,
                    "created_at": now,
                    "updated_at": now,
                }
                db.table(CONVERSATIONS_TABLE).insert(payload).execute()
                return sid
            except Exception as exc:
                if _is_missing_table_error(exc):
                    self._activate_fallback(exc)
                else:
                    logger.exception("Failed to ensure conversation in Supabase: %s", exc)
                    raise

        row = self._get_sqlite().ensure_conversation(user, sid, title=title)
        return str(row["id"])

    def append_message(
        self,
        user: UserContext,
        session_id: str,
        sender: Sender,
        content: str,
        tool_calls: list[dict[str, Any]] | None = None,
    ) -> dict[str, Any]:
        sid = _normalize_uuid_or_new(session_id)
        tools = list(tool_calls or [])
        db = self._get_supabase(user)
        if db is not None:
            try:
                now = _utc_now_iso()
                msg_payload: dict[str, Any] = {
                    "conversation_id": sid,
                    "user_id": user.user_id,
                    "sender": sender,
                    "content": content,
                    "tool_calls": tools,
                    "created_at": now,
                }
                ins = db.table(MESSAGES_TABLE).insert(msg_payload).execute()
                created = ins.data[0] if ins.data else msg_payload

                conv_patch: dict[str, Any] = {"updated_at": now}
                if sender == "user":
                    conv_rows = (
                        db.table(CONVERSATIONS_TABLE)
                        .select("title")
                        .eq("id", sid)
                        .eq("user_id", user.user_id)
                        .limit(1)
                        .execute()
                        .data
                        or []
                    )
                    if conv_rows and not str(conv_rows[0].get("title") or "").strip():
                        conv_patch["title"] = _derive_title(content)

                db.table(CONVERSATIONS_TABLE).update(conv_patch).eq("id", sid).eq(
                    "user_id", user.user_id
                ).execute()
                return created
            except Exception as exc:
                if _is_missing_table_error(exc):
                    self._activate_fallback(exc)
                else:
                    logger.exception("Failed to save message in Supabase: %s", exc)
                    raise

        # Ensure conversation exists in SQLite before inserting message
        self._get_sqlite().ensure_conversation(user, sid)
        return self._get_sqlite().append_message(
            user=user,
            session_id=sid,
            sender=sender,
            content=content,
            tool_calls=tools,
        )

    def list_conversations(
        self,
        user: UserContext,
        role: str | None = None,
        limit: int = 30,
    ) -> list[dict[str, Any]]:
        cap = max(1, min(int(limit), 100))
        db = self._get_supabase(user)
        if db is not None:
            try:
                query = (
                    db.table(CONVERSATIONS_TABLE)
                    .select("*")
                    .eq("user_id", user.user_id)
                )
                if role:
                    query = query.eq("role", role)
                convs = list(query.execute().data or [])
                convs.sort(
                    key=lambda c: str(c.get("updated_at") or c.get("created_at") or ""),
                    reverse=True,
                )
                convs = convs[:cap]

                msgs = (
                    db.table(MESSAGES_TABLE)
                    .select("conversation_id")
                    .eq("user_id", user.user_id)
                    .execute()
                    .data
                    or []
                )
                counts: dict[str, int] = {}
                for m in msgs:
                    cid = str(m.get("conversation_id") or "")
                    if cid:
                        counts[cid] = counts.get(cid, 0) + 1

                for c in convs:
                    c["message_count"] = counts.get(str(c.get("id") or ""), 0)
                return convs
            except Exception as exc:
                if _is_missing_table_error(exc):
                    self._activate_fallback(exc)
                else:
                    logger.exception("Failed to list conversations in Supabase: %s", exc)
                    raise

        return self._get_sqlite().list_conversations(user.user_id, role=role, limit=cap)

    def get_messages(
        self,
        user: UserContext,
        session_id: str,
        limit: int = 200,
    ) -> list[dict[str, Any]] | None:
        sid = _parse_valid_uuid(session_id)
        if not sid:
            return None
        db = self._get_supabase(user)
        if db is not None:
            try:
                conv = (
                    db.table(CONVERSATIONS_TABLE)
                    .select("id")
                    .eq("id", sid)
                    .eq("user_id", user.user_id)
                    .limit(1)
                    .execute()
                    .data
                    or []
                )
                if not conv:
                    return None
                rows = (
                    db.table(MESSAGES_TABLE)
                    .select("*")
                    .eq("conversation_id", sid)
                    .eq("user_id", user.user_id)
                    .execute()
                    .data
                    or []
                )
                rows.sort(key=lambda r: str(r.get("created_at") or ""))
                return rows[: max(1, min(int(limit), 500))]
            except Exception as exc:
                if _is_missing_table_error(exc):
                    self._activate_fallback(exc)
                else:
                    logger.exception("Failed to load messages from Supabase: %s", exc)
                    raise

        return self._get_sqlite().get_messages(user.user_id, sid, limit=limit)

    def delete_conversation(self, user: UserContext, session_id: str) -> bool:
        sid = _parse_valid_uuid(session_id)
        if not sid:
            return False
        db = self._get_supabase(user)
        if db is not None:
            try:
                existing = (
                    db.table(CONVERSATIONS_TABLE)
                    .select("id")
                    .eq("id", sid)
                    .eq("user_id", user.user_id)
                    .limit(1)
                    .execute()
                    .data
                    or []
                )
                if not existing:
                    return False
                # Delete child messages explicitly too (helpful for fakes without ON DELETE CASCADE)
                db.table(MESSAGES_TABLE).delete().eq("conversation_id", sid).eq(
                    "user_id", user.user_id
                ).execute()
                db.table(CONVERSATIONS_TABLE).delete().eq("id", sid).eq(
                    "user_id", user.user_id
                ).execute()
                return True
            except Exception as exc:
                if _is_missing_table_error(exc):
                    self._activate_fallback(exc)
                else:
                    logger.exception("Failed to delete conversation in Supabase: %s", exc)
                    raise

        return self._get_sqlite().delete_conversation(user.user_id, sid)
