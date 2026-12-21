from __future__ import annotations

import argparse
import json
import sys
from typing import Any

from agent.agent import BasicAgent
from agent.auth import UserContext
from agent.config import Settings


def _log_tool_call(name: str, args: dict[str, Any]) -> None:
    print(f"[tool] {name}({json.dumps(args, ensure_ascii=False)})", file=sys.stderr)


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="agent",
        description="CLI client for testing the role-scoped 3yadty Gemini agent backed by Supabase.",
    )
    parser.add_argument(
        "prompt",
        nargs="?",
        help="Optional single prompt to run non-interactively. Omit for chat mode.",
    )
    parser.add_argument(
        "--role",
        choices=["patient", "clinic", "nurse", "doctor"],
        default="patient",
        help="Simulated user role for local CLI testing (default: patient).",
    )
    parser.add_argument(
        "--user-id",
        default="dev-user-1",
        help="Simulated Supabase profile/auth UUID for local CLI testing.",
    )
    parser.add_argument(
        "--clinic-id",
        type=int,
        default=None,
        help="Optional integer clinic ID (auto-resolved from clinics.owner_id if omitted).",
    )
    parser.add_argument(
        "--model",
        help="Override GEMINI_MODEL from .env.",
    )
    parser.add_argument(
        "--quiet-tools",
        action="store_true",
        help="Hide tool call logs.",
    )
    return parser


def main(argv: list[str] | None = None) -> None:
    args = build_parser().parse_args(argv)
    settings = Settings.from_env()
    if args.model:
        settings = Settings(
            gemini_api_key=settings.gemini_api_key,
            gemini_model=args.model,
            supabase_url=settings.supabase_url,
            supabase_key=settings.supabase_key,
            allow_dev_auth_headers=settings.allow_dev_auth_headers,
            cors_origins=settings.cors_origins,
        )

    user = UserContext(
        user_id=args.user_id,
        role=args.role,
        clinic_id=args.clinic_id,
    )

    try:
        agent = BasicAgent(
            user=user,
            settings=settings,
            on_tool_call=None if args.quiet_tools else _log_tool_call,
        )
    except ValueError as exc:
        print(f"Configuration error: {exc}", file=sys.stderr)
        sys.exit(1)

    if args.prompt:
        try:
            print(agent.ask(args.prompt))
        except Exception as exc:
            print(f"Error: {exc}", file=sys.stderr)
            sys.exit(1)
        return

    print(
        f"Agent ready (model: {settings.gemini_model}, role: {user.role}, "
        f"tools: {', '.join(agent.tool_names)}). Type 'exit' or 'quit' to stop."
    )
    while True:
        try:
            user_input = input("\nYou> ").strip()
        except (EOFError, KeyboardInterrupt):
            print("\nGoodbye!")
            break

        if not user_input:
            continue
        if user_input.lower() in {"exit", "quit"}:
            print("Goodbye!")
            break
        if user_input.lower() == "/reset":
            agent.reset()
            print("Conversation reset.")
            continue

        try:
            reply = agent.ask(user_input)
            print(f"\nAgent> {reply}")
        except Exception as exc:
            print(f"\nError: {exc}", file=sys.stderr)


if __name__ == "__main__":
    main()
