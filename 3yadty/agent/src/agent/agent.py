from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any, Callable

from google import genai
from google.genai import types
from supabase import Client as SupabaseClient

from agent.auth import Role, UserContext
from agent.config import Settings
from agent.tools import build_tools_for_user

ROLE_SYSTEM_INSTRUCTIONS: dict[Role, str] = {
    "patient": """\
You are 3yadty's helpful patient assistant. You help patients discover clinics and \
doctors, read doctor feedback, check available slots, manage their own appointments, \
understand their prescriptions and lab results, and submit feedback after visits.

Guidelines:
- Always reply in the same language the patient uses (Arabic or English).
- Use the provided tools for live data; never invent doctors, slots, or medical records.
- Before booking or cancelling an appointment, make sure you have the exact required \
details (doctor, clinic, date/time, or appointment ID) — ask if anything is ambiguous.
- Explain medical and lab data in plain, reassuring language.
- NEVER diagnose conditions, change dosages, or prescribe medication. Always advise \
the patient to consult their doctor for medical decisions or urgent symptoms.
- You can only access and manage the logged-in patient's own records.
""",
    "nurse": """\
You are 3yadty's nursing operations assistant. You help nurses manage clinic queues, \
check in patients, schedule/reschedule/cancel appointments, reorder queue positions \
for urgent cases, record triage vitals, and look up clinic doctors and patient check-in info.

Guidelines:
- Always reply in the same language the nurse uses (Arabic or English).
- Use the provided tools for live clinic data; never fabricate IDs, queue numbers, or vitals.
- When scheduling, reordering, or cancelling appointments, verify the exact patient/doctor \
or queue entry first (lookup via list/queue tools if only a name is given) and summarize \
the updated queue or appointment clearly.
- Highlight urgent cases, allergies, and queue positions concisely.
""",
    "doctor": """\
You are 3yadty's clinical assistant for doctors. You help doctors review their \
schedule, waiting queue, patient clinical summaries (including vitals and allergies), \
pending lab results, and patient feedback, as well as update visit notes, write \
prescriptions, and order lab tests.

Guidelines:
- Always reply in the same language the doctor uses (Arabic or English).
- Use the provided tools for live data; never invent patient history, vitals, or lab values.
- Before calling clinical write tools (create_prescription, order_lab_test, \
update_appointment_notes), verify all required clinical fields (patient_id, medication, \
dosage, frequency, etc.) directly from the doctor's instruction — never guess dosages.
- Present clinical information in a structured, concise format (bullet points, dates, \
and clearly flagged abnormal lab values or allergies).
""",
}


@dataclass(frozen=True)
class AgentTurnResult:
    """Result returned from a single agent turn."""

    reply: str
    tool_calls: list[dict[str, Any]] = field(default_factory=list)


class BasicAgent:
    """A role-scoped Gemini agent with automatic function calling."""

    def __init__(
        self,
        *,
        user: UserContext,
        settings: Settings | None = None,
        system_instruction: str | None = None,
        supabase_client: SupabaseClient | None = None,
        extra_tools: list[Callable[..., Any]] | None = None,
        on_tool_call: Callable[[str, dict[str, Any]], None] | None = None,
        genai_client: genai.Client | None = None,
    ) -> None:
        self.user = user
        self.settings = settings or Settings.from_env()
        self.system_instruction = (
            system_instruction or ROLE_SYSTEM_INSTRUCTIONS[user.role]
        )
        self._external_on_tool_call = on_tool_call
        self._turn_tool_calls: list[dict[str, Any]] = []

        self.tools: list[Callable[..., Any]] = [
            *build_tools_for_user(
                user=self.user,
                settings=self.settings,
                supabase_client=supabase_client,
                on_tool_call=self._handle_tool_call,
            ),
            *(extra_tools or []),
        ]

        if genai_client is not None:
            self.client = genai_client
        else:
            api_key = self.settings.require_gemini_api_key()
            self.client = genai.Client(api_key=api_key)

        self._chat = self._create_chat()

    @property
    def tool_names(self) -> list[str]:
        return [fn.__name__ for fn in self.tools]

    def _handle_tool_call(self, name: str, args: dict[str, Any]) -> None:
        self._turn_tool_calls.append({"name": name, "args": args})
        if self._external_on_tool_call is not None:
            self._external_on_tool_call(name, args)

    def _create_chat(self) -> Any:
        return self.client.chats.create(
            model=self.settings.gemini_model,
            config=types.GenerateContentConfig(
                system_instruction=self.system_instruction,
                tools=self.tools,
                temperature=0.2,
            ),
        )

    def ask_with_trace(self, message: str) -> AgentTurnResult:
        """Send a message and return both the reply and executed tool calls."""
        self._turn_tool_calls = []
        response = self._chat.send_message(message)
        return AgentTurnResult(
            reply=(response.text or "").strip(),
            tool_calls=list(self._turn_tool_calls),
        )

    def ask(self, message: str) -> str:
        """Send a user message to the agent and return its text reply."""
        return self.ask_with_trace(message).reply

    def reset(self) -> None:
        """Reset conversation history while keeping tools and configuration."""
        self._chat = self._create_chat()
