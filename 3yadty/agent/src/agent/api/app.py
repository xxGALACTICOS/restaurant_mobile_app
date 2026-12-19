from __future__ import annotations

import argparse
from typing import Any

import uvicorn
from fastapi import Depends, FastAPI, HTTPException, Request, status
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

from agent.agent import BasicAgent
from agent.auth import Role, UserContext, get_current_user
from agent.config import Settings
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


class ToolsResponse(BaseModel):
    user_id: str
    role: Role
    clinic_id: str | None = None
    tools: list[str]


class HealthResponse(BaseModel):
    status: str
    model: str
    dev_auth_enabled: bool


def create_app(
    *,
    settings: Settings | None = None,
    agent_factory: AgentFactory | None = None,
) -> FastAPI:
    """Create and configure the FastAPI application."""
    resolved_settings = settings or Settings.from_env()

    def _default_factory(user: UserContext) -> BasicAgent:
        return BasicAgent(user=user, settings=resolved_settings)

    app = FastAPI(
        title="3yadty AI Agent API",
        version="0.1.0",
        description=(
            "Role-scoped Gemini agent API for patients, nurses, and doctors "
            "backed by Supabase."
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
    app.state.sessions = SessionStore(agent_factory or _default_factory)

    @app.get("/health", response_model=HealthResponse, tags=["system"])
    def health(request: Request) -> HealthResponse:
        cfg: Settings = request.app.state.settings
        return HealthResponse(
            status="ok",
            model=cfg.gemini_model,
            dev_auth_enabled=cfg.allow_dev_auth_headers,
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

    @app.post("/chat", response_model=ChatResponse, tags=["chat"])
    def chat(
        payload: ChatRequest,
        request: Request,
        user: UserContext = Depends(get_current_user),
    ) -> ChatResponse:
        store: SessionStore = request.app.state.sessions
        try:
            session_id, agent = store.get_or_create(user, payload.session_id)
            result = agent.ask_with_trace(payload.message)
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

    @app.delete("/sessions/{session_id}", tags=["chat"])
    def delete_session(
        session_id: str,
        request: Request,
        user: UserContext = Depends(get_current_user),
    ) -> dict[str, Any]:
        store: SessionStore = request.app.state.sessions
        deleted = store.delete(user.user_id, session_id)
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
