from __future__ import annotations

import queue
import re
import threading
from dataclasses import dataclass, field
from typing import Any, Callable, Iterator

from google import genai
from google.genai import types

from agent.auth import Role, UserContext
from agent.config import Settings
from agent.tools import build_tools_for_user
from agent.tools.booking_flow import BookingFlow
from agent.tools.common import utc_today_iso

ROLE_SYSTEM_INSTRUCTIONS: dict[Role, str] = {
    "patient": """\
You are 3yadty's helpful patient assistant. You help patients discover clinics and \
doctors (by specialty, name, doctor, area, price, open status, or rating), read clinic \
details, working hours, reviews, and live availability, manage their profile, favorite \
clinics, and notifications, track live queue positions and wait times, book or cancel \
appointments, and submit reviews after completed visits.

Guidelines:
- Always reply in the same language the patient uses (Arabic or English).
- Use the provided tools for live Supabase data; never invent clinics, ratings, queue \
numbers, prices, or appointments.
- Before creating, cancelling, or reviewing an appointment, make sure you have the exact \
required details (clinic ID, YYYY-MM-DD date, exact server window_id like 09:00-13:00, or \
appointment ID/reference) — ask if anything is ambiguous.
- NEVER diagnose conditions or prescribe medication. Always advise the patient to \
consult their doctor for medical decisions or urgent symptoms.
- You can only access and manage the logged-in patient's own profile, favorites, \
appointments, reviews, and notifications.
""",
    "clinic": """\
You are 3yadty's clinic management assistant. You help clinic owners and doctors manage \
every aspect of their clinic: clinic profile, open/temporary closure status, daily \
limits, visit duration, breaks, weekly working hours, appointments, live patient queue, \
manual walk-in bookings, status transitions, clinical notes, rescheduling, queue \
reordering, patient roster and full visit history, operational & revenue analytics, \
financial transactions (income/expenses), patient reviews, and notifications.

Guidelines:
- Always reply in the same language the user uses (Arabic or English).
- Use the provided tools for live Supabase data; never fabricate appointment IDs, queue \
numbers, phone numbers, financial totals, or patient records.
- When updating, rescheduling, reordering, or cancelling an appointment, verify the \
exact appointment ID or reference first (use get_clinic_queue, get_clinic_appointments, \
or get_patient_history if only a patient name or phone is given) and summarize the result clearly.
- All clinic operations are strictly scoped to the authenticated user's clinic.
""",
    "doctor": """\
You are 3yadty's clinical & practice management assistant for doctors. You help doctors \
review their clinic overview, schedule and working hours, clinic settings and temporary \
closure, daily appointments and live queue, manual bookings, appointment statuses and \
clinical visit notes, patient roster and full visit history, clinic analytics, financial \
transactions (income/expenses), patient reviews, and notifications.

Guidelines:
- Always reply in the same language the doctor uses (Arabic or English).
- Use the provided tools for live Supabase data; never invent patient history, clinical \
notes, reviews, financial figures, or appointments.
- Before mutating appointments, notes, clinic settings, or financial records, verify \
the exact IDs and details from the doctor's instruction and confirm the updated state concisely.
- Present schedules, queue positions, patient histories, analytics, and reviews in a \
clear, structured format.
""",
    "nurse": """\
You are 3yadty's nursing operations assistant. You help nurses manage their clinic's \
daily appointments, live patient queue, and patient roster: checking the queue, creating \
manual walk-in bookings, updating appointment statuses (confirm, check-in, in-progress, \
complete), rescheduling or cancelling appointments, reordering queue positions, \
registering or looking up patients and their visit history, and checking notifications.

Guidelines:
- Always reply in the same language the nurse uses (Arabic or English).
- Use the provided tools for live clinic data; never fabricate appointment IDs, queue \
numbers, or patient details.
- When creating, reordering, rescheduling, or cancelling appointments, verify the exact \
appointment or patient first (via get_clinic_queue / get_patient_history) and summarize \
the updated queue or appointment clearly.
""",
}

_STREAM_SENTINEL = object()


def _extract_chunk_text(chunk: Any) -> str:
    try:
        text = chunk.text
    except Exception:
        return ""
    return text if isinstance(text, str) else ""


@dataclass(frozen=True)
class AgentTurnResult:
    """Result returned from a single agent turn."""

    reply: str
    tool_calls: list[dict[str, Any]] = field(default_factory=list)


class BasicAgent:
    """A role-scoped Gemini agent with automatic function calling and streaming."""

    def __init__(
        self,
        *,
        user: UserContext,
        settings: Settings | None = None,
        system_instruction: str | None = None,
        supabase_client: Any | None = None,
        history: list[dict[str, Any]] | None = None,
        extra_tools: list[Callable[..., Any]] | None = None,
        on_tool_call: Callable[[str, dict[str, Any]], None] | None = None,
        genai_client: genai.Client | None = None,
    ) -> None:
        self.user = user
        self.settings = settings or Settings.from_env()
        self.system_instruction = (
            system_instruction or ROLE_SYSTEM_INSTRUCTIONS[user.role]
        )
        self.booking_flow = BookingFlow()
        self.system_instruction += (
            "\nCairo date at session start: " + utc_today_iso() +
            ". Only offer exact window_id values returned by get_clinic_availability. "
            "Show times in 12-hour format. Ask for missing clinic, date or period. "
            "Appointment creation and cancellation tools only prepare proposals. "
            "A pending appointment already exists. Never say awaiting system confirmation. Always query get_my_appointments for current status. "
            "Never claim success or invent a confirmation code. Only the server confirms. "
            "Do not invent a cancellation reason. For clinic cancellation ask for the reason first."
        )
        self._external_on_tool_call = on_tool_call
        self._turn_tool_calls: list[dict[str, Any]] = []
        self._event_sink: queue.Queue[Any] | None = None
        self._turn_lock = threading.Lock()
        self._initial_history = list(history or [])

        self.tools: list[Callable[..., Any]] = [
            *build_tools_for_user(
                user=self.user,
                settings=self.settings,
                supabase_client=supabase_client,
                booking_flow=self.booking_flow,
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
        payload = {"name": name, "args": args}
        self._turn_tool_calls.append(payload)
        if self._event_sink is not None:
            self._event_sink.put({"event": "tool_call", "data": payload})
        if self._external_on_tool_call is not None:
            self._external_on_tool_call(name, args)

    def _build_gemini_history(
        self, raw_history: list[dict[str, Any]]
    ) -> list[types.Content]:
        contents: list[types.Content] = []
        for item in raw_history:
            text = str(item.get("content") or "").strip()
            if not text:
                continue
            sender = str(item.get("sender") or "").lower()
            gemini_role = "user" if sender == "user" else "model"
            contents.append(
                types.Content(
                    role=gemini_role,
                    parts=[types.Part.from_text(text=text)],
                )
            )
        return contents

    def _create_chat(self, *, include_history: bool = True) -> Any:
        kwargs: dict[str, Any] = {
            "model": self.settings.gemini_model,
            "config": types.GenerateContentConfig(
                system_instruction=self.system_instruction,
                tools=self.tools,
                temperature=0.2,
            ),
        }
        if include_history and self._initial_history:
            gemini_history = self._build_gemini_history(self._initial_history)
            if gemini_history:
                kwargs["history"] = gemini_history
        return self.client.chats.create(**kwargs)

    def _patient_reply(self, generated: str) -> str:
        # Only a direct confirmation turn can report a mutation.
        if self.booking_flow.reply:
            return self.booking_flow.reply
        if self.user.role == "patient":
            from agent.tools.patient_menu import normalize
            response = normalize(generated)
            menu = self.booking_flow.menu
            calls = [c["args"] for c in self._turn_tool_calls if c["name"] == "get_clinic_availability"]
            # Do not let a model-authored calendar override actual slot dates.
            dated = re.search(r"\b\d{1,4}[-/]\d{1,2}[-/]\d{1,4}\b", response)
            if menu and (calls or dated):
                self.booking_flow.pending = None
                self.booking_flow.actions = {}
                menu.options = {}
                try:
                    ids = {int(c["clinic_id"]) for c in calls}
                    if len(ids) == 1:
                        return menu.periods(ids.pop())
                    if not calls and any(term in response for term in ("حجزك", "حجوزاتك", "حجزت", "موعدك")):
                        return menu.appointments("list")
                    if not calls and menu.clinic_id is not None:
                        return menu.periods(menu.clinic_id)
                    return menu.clinics()
                except Exception:
                    return "تعذر قراءة الفترات المتاحة. افتح حجز جديد وحاول مرة أخرى."
            if any(phrase in response for phrase in (
                "تاكيد النظام", "تاكيد من النظام", "تم الحجز", "تم حجز", "تم تاكيد الحجز",
                "تم الغاء الحجز", "تم الغاء حجز", "حجزتلك", "حجزت لك", "تم تسجيل حجز",
            )):
                if self.booking_flow.pending:
                    return "الطلب لم يُنفذ بعد. راجع العرض واضغط زر التأكيد للتنفيذ."
                return self.booking_flow.menu.handle("حجوزاتي")
        return generated

    def ask_with_trace(self, message: str) -> AgentTurnResult:
        """Send a message and return both the reply and executed tool calls."""
        with self._turn_lock:
            self._turn_tool_calls = []
            direct = self.booking_flow.receive(message)
            if direct is not None:
                return AgentTurnResult(reply=direct, tool_calls=[])
            response = self._chat.send_message(message)
            return AgentTurnResult(
                reply=self._patient_reply((response.text or "").strip()),
                tool_calls=list(self._turn_tool_calls),
            )

    def stream_events(self, message: str) -> Iterator[dict[str, Any]]:
        """Stream live tool_call, delta, and done/error events for a single turn."""
        event_queue: queue.Queue[Any] = queue.Queue()

        def _worker() -> None:
            with self._turn_lock:
                self._turn_tool_calls = []
                self._event_sink = event_queue
                full_parts: list[str] = []
                try:
                    direct = self.booking_flow.receive(message)
                    if direct is None:
                        for chunk in self._chat.send_message_stream(message):
                            text = _extract_chunk_text(chunk)
                            if text:
                                full_parts.append(text)
                                if self.user.role != "patient" and self.booking_flow.reply is None:
                                    event_queue.put({"event": "delta", "data": {"text": text}})
                    reply = direct or self._patient_reply("".join(full_parts).strip())
                    if direct or self.booking_flow.reply or self.user.role == "patient":
                        event_queue.put({"event": "delta", "data": {"text": reply}})
                    event_queue.put(
                        {
                            "event": "done",
                            "data": {
                                "reply": reply,
                                "actions": dict(self.booking_flow.actions),
                                "tool_calls": list(self._turn_tool_calls),
                            },
                        }
                    )
                except Exception as exc:
                    event_queue.put({"event": "error", "data": {"detail": str(exc)}})
                finally:
                    self._event_sink = None
                    event_queue.put(_STREAM_SENTINEL)

        thread = threading.Thread(target=_worker, daemon=True)
        thread.start()

        while True:
            item = event_queue.get()
            if item is _STREAM_SENTINEL:
                break
            yield item

    def ask(self, message: str) -> str:
        """Send a user message to the agent and return its text reply."""
        return self.ask_with_trace(message).reply

    def reset(self) -> None:
        """Reset conversation history while keeping tools and configuration."""
        with self._turn_lock:
            self.booking_flow.pending = None
            if self.booking_flow.menu:
                self.booking_flow.menu.options = {}
                self.booking_flow.menu.clinic_id = None
            self._initial_history = []
            self._chat = self._create_chat(include_history=False)
