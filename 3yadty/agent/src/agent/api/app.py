from __future__ import annotations

import argparse
import json
from datetime import date, timedelta
from typing import Any, Iterator

import uvicorn
from fastapi import Depends, FastAPI, HTTPException, Query, Request, status
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field

from agent.agent import BasicAgent
from agent.auth import Role, UserContext, get_current_user
from agent.config import Settings
from agent.db.conversation_store import ConversationRepository
from agent.sessions import AgentFactory, SessionStore
from agent.tools import build_tools_for_user


class ChatRequest(BaseModel):
    message: str = Field(..., min_length=1, max_length=4000)
    session_id: str | None = Field(
        default=None,
        description="Optional conversation ID. Omit to start a new session.",
    )


class ToolCallTrace(BaseModel):
    name: str
    args: dict[str, Any] = Field(default_factory=dict)


class ChatResponse(BaseModel):
    session_id: str
    role: Role
    reply: str
    tool_calls: list[ToolCallTrace] = Field(default_factory=list)


class ConversationSummary(BaseModel):
    session_id: str
    role: str
    clinic_id: int | None = None
    title: str = ""
    message_count: int = 0
    created_at: str = ""
    updated_at: str = ""


class SessionsListResponse(BaseModel):
    sessions: list[ConversationSummary] = Field(default_factory=list)


class StoredMessage(BaseModel):
    id: str = ""
    sender: str
    content: str
    tool_calls: list[ToolCallTrace] = Field(default_factory=list)
    created_at: str = ""


class SessionMessagesResponse(BaseModel):
    session_id: str
    messages: list[StoredMessage] = Field(default_factory=list)


class ToolsResponse(BaseModel):
    user_id: str
    role: Role
    clinic_id: int | None = None
    tools: list[str]


class HealthResponse(BaseModel):
    status: str
    model: str
    dev_auth_enabled: bool
    conversation_storage: str


def _format_sse(event: str, data: dict[str, Any]) -> str:
    return f"event: {event}\ndata: {json.dumps(data, ensure_ascii=False)}\n\n"


def _parse_tool_traces(raw: Any) -> list[ToolCallTrace]:
    if not isinstance(raw, list):
        return []
    traces: list[ToolCallTrace] = []
    for item in raw:
        if isinstance(item, dict) and item.get("name"):
            args = item.get("args")
            traces.append(
                ToolCallTrace(
                    name=str(item["name"]),
                    args=args if isinstance(args, dict) else {},
                )
            )
    return traces


def create_app(
    *,
    settings: Settings | None = None,
    agent_factory: AgentFactory | None = None,
    conversation_repository: ConversationRepository | None = None,
) -> FastAPI:
    """Create and configure the FastAPI application."""
    resolved_settings = settings or Settings.from_env()
    repo = (
        conversation_repository
        if conversation_repository is not None
        else ConversationRepository(resolved_settings)
    )

    def _default_factory(
        user: UserContext,
        *,
        history: list[dict[str, Any]] | None = None,
    ) -> BasicAgent:
        return BasicAgent(
            user=user,
            settings=resolved_settings,
            history=history,
        )

    app = FastAPI(
        title="3yadty AI Agent API",
        version="0.2.0",
        description=(
            "Role-scoped Gemini agent API for patients, doctors, clinics, and nurses "
            "backed by Supabase, with SSE streaming and persistent conversation history."
        ),
    )

    app.add_middleware(
        CORSMiddleware,
        allow_origins=list(resolved_settings.cors_origins),
        allow_credentials=True,
        allow_methods=["*"],
        allow_headers=["*"],
    )

    app.state.settings = resolved_settings
    app.state.sessions = SessionStore(
        agent_factory or _default_factory,
        repository=repo,
    )

    @app.get("/health", response_model=HealthResponse, tags=["system"])
    def health(request: Request) -> HealthResponse:
        cfg: Settings = request.app.state.settings
        store: SessionStore = request.app.state.sessions
        storage = (
            store.repository.storage_backend
            if store.repository is not None
            else "memory"
        )
        return HealthResponse(
            status="ok",
            model=cfg.gemini_model,
            dev_auth_enabled=cfg.allow_dev_auth_headers,
            conversation_storage=storage,
        )

    @app.get("/me/tools", response_model=ToolsResponse, tags=["auth"])
    def list_my_tools(
        request: Request,
        user: UserContext = Depends(get_current_user),
    ) -> ToolsResponse:
        cfg: Settings = request.app.state.settings
        tools = build_tools_for_user(user=user, settings=cfg)
        return ToolsResponse(
            user_id=user.user_id,
            role=user.role,
            clinic_id=user.clinic_id,
            tools=[fn.__name__ for fn in tools],
        )

    @app.get("/financial-summary", tags=["clinic"])
    def financial_summary(
        request: Request,
        date_from: str = Query(default=""),
        date_to: str = Query(default=""),
        user: UserContext = Depends(get_current_user),
    ) -> dict[str, Any]:
        if user.role not in {"clinic", "doctor"}:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Financial summary is available to clinic and doctor accounts only.",
            )
        current_start: date | None = None
        current_end: date | None = None
        try:
            if date_from.strip():
                current_start = date.fromisoformat(date_from.strip())
            if date_to.strip():
                current_end = date.fromisoformat(date_to.strip())
        except ValueError as exc:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Invalid date format (expected YYYY-MM-DD): {exc}",
            ) from exc
        if current_start and current_end and current_start > current_end:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="date_from must be on or before date_to.",
            )

        try:
            cfg: Settings = request.app.state.settings
            tools = build_tools_for_user(user=user, settings=cfg)
            analytics_tool = next(
                (tool for tool in tools if tool.__name__ == "get_clinic_analytics"),
                None,
            )
            if analytics_tool is None:
                raise HTTPException(
                    status_code=status.HTTP_403_FORBIDDEN,
                    detail="Financial access is not available for this account.",
                )
            analytics_result = analytics_tool(
                date_from=current_start.isoformat() if current_start else "",
                date_to=current_end.isoformat() if current_end else "",
            )
            if not analytics_result.get("ok"):
                raise HTTPException(
                    status_code=status.HTTP_502_BAD_GATEWAY,
                    detail=str(
                        analytics_result.get("error")
                        or "Unable to load financial summary."
                    ),
                )
            analytics_finances = analytics_result.get("financial_summary") or {}
            current_income = float(
                analytics_finances.get("completed_appointments_revenue") or 0
            )
            current_expense = float(
                analytics_finances.get("recorded_expenses") or 0
            )
            previous_income = 0.0
            if current_start and current_end:
                elapsed_days = (current_end - current_start).days
                previous_end_base = current_start - timedelta(days=1)
                if current_start.day == 1:
                    previous_start = previous_end_base.replace(day=1)
                    previous_end = min(
                        previous_end_base,
                        previous_start + timedelta(days=elapsed_days),
                    )
                else:
                    previous_end = previous_end_base
                    previous_start = previous_end - timedelta(days=elapsed_days)
                previous_result = analytics_tool(
                    date_from=previous_start.isoformat(),
                    date_to=previous_end.isoformat(),
                )
                if not previous_result.get("ok"):
                    raise HTTPException(
                        status_code=status.HTTP_502_BAD_GATEWAY,
                        detail=str(
                            previous_result.get("error")
                            or "Unable to load previous financial period."
                        ),
                    )
                previous_finances = previous_result.get("financial_summary") or {}
                previous_income = float(
                    previous_finances.get("completed_appointments_revenue") or 0
                )
            revenue_growth = (
                round(((current_income - previous_income) / previous_income) * 100, 2)
                if previous_income > 0
                else None
            )
            return {
                "ok": True,
                "clinic_id": analytics_result.get("clinic_id"),
                "totals": {
                    "total_income": current_income,
                    "total_expense": current_expense,
                    "net_balance": round(current_income - current_expense, 2),
                    "previous_income": previous_income,
                    "revenue_growth_percent": revenue_growth,
                },
            }
        except HTTPException:
            raise
        except Exception as exc:
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail=f"Unable to load financial data: {exc}",
            ) from exc

    @app.get("/sessions", response_model=SessionsListResponse, tags=["chat"])
    def list_sessions(
        request: Request,
        role: str | None = Query(default=None),
        limit: int = Query(default=30, ge=1, le=100),
        user: UserContext = Depends(get_current_user),
    ) -> SessionsListResponse:
        store: SessionStore = request.app.state.sessions
        effective_role = user.role if user.role == "patient" else (role or user.role)
        rows = store.list_sessions(user, role=effective_role, limit=limit)
        summaries = [
            ConversationSummary(
                session_id=str(r.get("id") or ""),
                role=str(r.get("role") or user.role),
                clinic_id=r.get("clinic_id"),
                title=str(r.get("title") or ""),
                message_count=int(r.get("message_count") or 0),
                created_at=str(r.get("created_at") or ""),
                updated_at=str(r.get("updated_at") or ""),
            )
            for r in rows
            if r.get("id")
        ]
        return SessionsListResponse(sessions=summaries)

    @app.get(
        "/sessions/{session_id}/messages",
        response_model=SessionMessagesResponse,
        tags=["chat"],
    )
    def get_session_messages(
        session_id: str,
        request: Request,
        limit: int = Query(default=200, ge=1, le=500),
        user: UserContext = Depends(get_current_user),
    ) -> SessionMessagesResponse:
        store: SessionStore = request.app.state.sessions
        rows = store.get_session_messages(user, session_id, limit=limit)
        if rows is None:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Conversation not found.",
            )
        messages = [
            StoredMessage(
                id=str(r.get("id") or ""),
                sender=str(r.get("sender") or "assistant"),
                content=str(r.get("content") or ""),
                tool_calls=_parse_tool_traces(r.get("tool_calls")),
                created_at=str(r.get("created_at") or ""),
            )
            for r in rows
        ]
        return SessionMessagesResponse(session_id=session_id, messages=messages)

    @app.post("/chat", response_model=ChatResponse, tags=["chat"])
    def chat(
        payload: ChatRequest,
        request: Request,
        user: UserContext = Depends(get_current_user),
    ) -> ChatResponse:
        store: SessionStore = request.app.state.sessions
        try:
            session_id, agent = store.get_or_create(user, payload.session_id)
            store.save_user_message(user, session_id, payload.message)
            result = agent.ask_with_trace(payload.message)
            store.save_assistant_message(
                user,
                session_id,
                result.reply,
                tool_calls=result.tool_calls,
            )
        except ValueError as exc:
            raise HTTPException(
                status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
                detail=str(exc),
            ) from exc
        except Exception as exc:
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail=f"Agent execution failed: {exc}",
            ) from exc

        return ChatResponse(
            session_id=session_id,
            role=user.role,
            reply=result.reply,
            tool_calls=[ToolCallTrace(**tc) for tc in result.tool_calls],
        )

    @app.post("/chat/stream", tags=["chat"])
    def chat_stream(
        payload: ChatRequest,
        request: Request,
        user: UserContext = Depends(get_current_user),
    ) -> StreamingResponse:
        """Stream agent responses as Server-Sent Events (SSE) and persist to the database.

        Events emitted: `session`, `tool_call`, `delta`, `done`, `error`.
        """
        store: SessionStore = request.app.state.sessions
        try:
            session_id, agent = store.get_or_create(user, payload.session_id)
            store.save_user_message(user, session_id, payload.message)
        except ValueError as exc:
            raise HTTPException(
                status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
                detail=str(exc),
            ) from exc

        def _event_generator() -> Iterator[str]:
            yield _format_sse(
                "session",
                {"session_id": session_id, "role": user.role},
            )
            for item in agent.stream_events(payload.message):
                event_name = item["event"]
                data = dict(item["data"])
                if event_name == "done":
                    reply_text = str(data.get("reply") or "")
                    tool_calls = list(data.get("tool_calls") or [])
                    store.save_assistant_message(
                        user,
                        session_id,
                        reply_text,
                        tool_calls=tool_calls,
                    )
                    data["session_id"] = session_id
                    data["role"] = user.role
                yield _format_sse(event_name, data)

        return StreamingResponse(
            _event_generator(),
            media_type="text/event-stream",
            headers={
                "Cache-Control": "no-cache",
                "Connection": "keep-alive",
                "X-Accel-Buffering": "no",
            },
        )

    @app.delete("/sessions/{session_id}", tags=["chat"])
    def delete_session(
        session_id: str,
        request: Request,
        user: UserContext = Depends(get_current_user),
    ) -> dict[str, Any]:
        store: SessionStore = request.app.state.sessions
        deleted = store.delete(user, session_id)
        return {"deleted": deleted, "session_id": session_id}

    return app


app = create_app()


def serve(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(
        prog="agent-server",
        description="Run the 3yadty FastAPI agent server.",
    )
    parser.add_argument("--host", default="0.0.0.0", help="Bind host (default: 0.0.0.0)")
    parser.add_argument("--port", type=int, default=8000, help="Bind port (default: 8000)")
    parser.add_argument("--reload", action="store_true", help="Enable auto-reload")
    args = parser.parse_args(argv)

    uvicorn.run(
        "agent.api.app:app",
        host=args.host,
        port=args.port,
        reload=args.reload,
    )
