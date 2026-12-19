from __future__ import annotations

import os
import tempfile
import unittest
from collections import deque
from types import SimpleNamespace
from unittest.mock import MagicMock

from fastapi.testclient import TestClient
from google import genai
from google.genai import types

from agent.agent import BasicAgent
from agent.api.app import create_app
from agent.auth import UserContext
from agent.config import DEFAULT_GEMINI_MODEL, Settings
from agent.tools import build_tools_for_user


class FakeQueryBuilder:
    def __init__(self, table_name: str, responses: deque, log: list[tuple]):
        self.table_name = table_name
        self._responses = responses
        self._log = log
        self._ops: list[tuple] = []

    def select(self, columns, **kwargs):
        self._ops.append(("select", columns, kwargs))
        return self

    def insert(self, payload):
        self._ops.append(("insert", payload))
        return self

    def update(self, payload):
        self._ops.append(("update", payload))
        return self

    def eq(self, col, val):
        self._ops.append(("eq", col, val))
        return self

    def neq(self, col, val):
        self._ops.append(("neq", col, val))
        return self

    def gte(self, col, val):
        self._ops.append(("gte", col, val))
        return self

    def lte(self, col, val):
        self._ops.append(("lte", col, val))
        return self

    def ilike(self, col, val):
        self._ops.append(("ilike", col, val))
        return self

    def order(self, col, desc=False):
        self._ops.append(("order", col, desc))
        return self

    def limit(self, n):
        self._ops.append(("limit", n))
        return self

    def execute(self):
        self._log.append((self.table_name, list(self._ops)))
        if self._responses:
            data = self._responses.popleft()
        else:
            data = []
        return SimpleNamespace(data=data, count=len(data))


class FakeSupabaseClient:
    """Multi-call fake Supabase client supporting sequential query/insert/update responses."""

    def __init__(self, responses: list[list[dict]] | None = None):
        self._responses: deque = deque(responses or [])
        self.call_log: list[tuple[str, list[tuple]]] = []

    def table(self, name: str) -> FakeQueryBuilder:
        return FakeQueryBuilder(name, self._responses, self.call_log)


class TestConfig(unittest.TestCase):
    def test_settings_loads_env_and_dev_auth_flag(self) -> None:
        with tempfile.NamedTemporaryFile("w", suffix=".env") as tmp:
            tmp.write(
                "GEMINI_NEON_API_KEY=neon-secret\n"
                "GEMINI_MODEL=gemini-2.5-pro\n"
                "SUPABASE_URL=https://example.supabase.co\n"
                "SUPABASE_KEY=anon-key\n"
                "ALLOW_DEV_AUTH_HEADERS=true\n"
            )
            tmp.flush()

            keys = (
                "GEMINI_NEON_API_KEY",
                "GEMINI_API_KEY",
                "GEMINI_MODEL",
                "SUPABASE_URL",
                "SUPABASE_KEY",
                "ALLOW_DEV_AUTH_HEADERS",
            )
            old_env = {k: os.environ.pop(k, None) for k in keys}
            try:
                settings = Settings.from_env(env_file=tmp.name)
                self.assertEqual(settings.require_gemini_api_key(), "neon-secret")
                self.assertEqual(settings.gemini_model, "gemini-2.5-pro")
                self.assertTrue(settings.allow_dev_auth_headers)
                self.assertEqual(
                    settings.require_supabase_credentials(),
                    ("https://example.supabase.co", "anon-key"),
                )
            finally:
                for k, v in old_env.items():
                    if v is not None:
                        os.environ[k] = v
                    else:
                        os.environ.pop(k, None)


class TestDirectoryAndPatientTools(unittest.TestCase):
    def setUp(self) -> None:
        self.settings = Settings(
            gemini_api_key="dummy-key",
            gemini_model=DEFAULT_GEMINI_MODEL,
            supabase_url="https://example.supabase.co",
            supabase_key="dummy-supabase-key",
        )
        self.patient = UserContext(user_id="patient-123", role="patient")

    def _patient_tools(self, client: FakeSupabaseClient) -> dict:
        return {
            fn.__name__: fn
            for fn in build_tools_for_user(
                user=self.patient,
                settings=self.settings,
                supabase_client=client,  # type: ignore[arg-type]
            )
        }

    def test_list_doctors_and_get_doctor_feedbacks(self) -> None:
        client = FakeSupabaseClient(
            responses=[
                [{"id": "doc-1", "full_name": "Dr. Nadia", "specialty": "Cardiology", "is_available": True}],
                [
                    {"id": "fb-1", "doctor_id": "doc-1", "rating": 5, "comment": "Very attentive"},
                    {"id": "fb-2", "doctor_id": "doc-1", "rating": 4, "comment": "Helpful"},
                ],
            ]
        )
        tools = self._patient_tools(client)

        docs = tools["list_doctors"](specialty="Cardio", available_only=True)
        self.assertTrue(docs["ok"])
        self.assertEqual(docs["count"], 1)
        self.assertIn(("ilike", "specialty", "%Cardio%"), client.call_log[0][1])
        self.assertIn(("eq", "is_available", True), client.call_log[0][1])

        fb = tools["get_doctor_feedbacks"](doctor_id="doc-1")
        self.assertTrue(fb["ok"])
        self.assertEqual(fb["review_count"], 2)
        self.assertEqual(fb["average_rating"], 4.5)

    def test_get_doctor_available_slots_excludes_booked(self) -> None:
        client = FakeSupabaseClient(
            responses=[
                [{"scheduled_at": "2026-12-20T09:30:00Z", "status": "scheduled"}],
            ]
        )
        tools = self._patient_tools(client)
        res = tools["get_doctor_available_slots"](doctor_id="doc-1", date="2026-12-20", slot_minutes=30)
        self.assertTrue(res["ok"])
        self.assertIn("2026-12-20T09:00:00Z", res["available_slots"])
        self.assertNotIn("2026-12-20T09:30:00Z", res["available_slots"])

    def test_patient_book_cancel_and_feedback_lock_patient_id(self) -> None:
        client = FakeSupabaseClient(
            responses=[
                [{"id": "appt-1", "patient_id": "patient-123", "status": "scheduled"}],
                [{"id": "appt-1", "patient_id": "patient-123", "status": "cancelled"}],
                [{"id": "fb-9", "doctor_id": "doc-1", "rating": 5}],
            ]
        )
        tools = self._patient_tools(client)

        booked = tools["book_my_appointment"](
            doctor_id="doc-1",
            clinic_id="clinic-1",
            scheduled_at="2026-12-20T10:00:00Z",
            reason="Follow-up",
        )
        self.assertTrue(booked["ok"])
        insert_op = client.call_log[0][1][0]
        self.assertEqual(insert_op[0], "insert")
        self.assertEqual(insert_op[1]["patient_id"], "patient-123")

        cancelled = tools["cancel_my_appointment"](appointment_id="appt-1", reason="Rescheduling")
        self.assertTrue(cancelled["ok"])
        self.assertIn(("eq", "patient_id", "patient-123"), client.call_log[1][1])

        bad_fb = tools["submit_doctor_feedback"](doctor_id="doc-1", rating=7)
        self.assertFalse(bad_fb["ok"])

        good_fb = tools["submit_doctor_feedback"](doctor_id="doc-1", rating=5, comment="Great")
        self.assertTrue(good_fb["ok"])
        self.assertEqual(client.call_log[2][1][0][1]["patient_id"], "patient-123")


class TestNurseTools(unittest.TestCase):
    def setUp(self) -> None:
        self.settings = Settings(
            gemini_api_key="dummy-key",
            gemini_model=DEFAULT_GEMINI_MODEL,
            supabase_url="https://example.supabase.co",
            supabase_key="dummy-supabase-key",
        )
        self.nurse = UserContext(user_id="nurse-1", role="nurse", clinic_id="clinic-9")

    def _nurse_tools(self, client: FakeSupabaseClient) -> dict:
        return {
            fn.__name__: fn
            for fn in build_tools_for_user(
                user=self.nurse,
                settings=self.settings,
                supabase_client=client,  # type: ignore[arg-type]
            )
        }

    def test_schedule_appointment_success_and_conflict(self) -> None:
        # Call 1: conflict check returns empty -> Call 2: insert returns appointment
        # Call 3: conflict check returns existing appointment -> rejected
        client = FakeSupabaseClient(
            responses=[
                [],
                [{"id": "appt-new", "clinic_id": "clinic-9", "patient_id": "p1", "doctor_id": "d1"}],
                [{"id": "appt-new"}],
            ]
        )
        tools = self._nurse_tools(client)

        created = tools["schedule_appointment"](
            patient_id="p1",
            doctor_id="d1",
            scheduled_at="2026-12-20T14:00:00Z",
            reason="Checkup",
        )
        self.assertTrue(created["ok"])
        self.assertEqual(client.call_log[1][1][0][1]["clinic_id"], "clinic-9")

        conflict = tools["schedule_appointment"](
            patient_id="p2",
            doctor_id="d1",
            scheduled_at="2026-12-20T14:00:00Z",
        )
        self.assertFalse(conflict["ok"])
        self.assertIn("already has", conflict["error"])

    def test_reorder_appointment_shifts_queue_numbers_and_priority(self) -> None:
        client = FakeSupabaseClient(
            responses=[
                [
                    {"id": "q1", "patient_id": "p1", "queue_number": 1, "status": "waiting", "priority": "normal"},
                    {"id": "q2", "patient_id": "p2", "queue_number": 2, "status": "waiting", "priority": "normal"},
                    {"id": "q3", "patient_id": "p3", "queue_number": 3, "status": "waiting", "priority": "normal"},
                ],
                [{"id": "q3", "queue_number": 1, "priority": "urgent"}],
                [{"id": "q1", "queue_number": 2}],
                [{"id": "q2", "queue_number": 3}],
            ]
        )
        tools = self._nurse_tools(client)

        res = tools["reorder_appointment"](
            queue_entry_id="q3",
            new_queue_number=1,
            priority="urgent",
        )
        self.assertTrue(res["ok"])
        self.assertEqual(res["moved_entry_id"], "q3")
        self.assertEqual(res["new_queue_number"], 1)
        self.assertEqual([item["id"] for item in res["queue"]], ["q3", "q1", "q2"])
        self.assertEqual([item["queue_number"] for item in res["queue"]], [1, 2, 3])
        self.assertEqual(res["queue"][0]["priority"], "urgent")

    def test_check_in_reschedule_and_vitals(self) -> None:
        client = FakeSupabaseClient(
            responses=[
                [{"id": "a1", "clinic_id": "clinic-9", "patient_id": "p1", "doctor_id": "d1", "status": "scheduled"}],
                [{"id": "a1", "status": "checked_in"}],
                [{"queue_number": 4}],
                [{"id": "q5", "queue_number": 5, "priority": "urgent"}],
                [{"id": "a1", "scheduled_at": "2026-12-21T11:00:00Z", "status": "scheduled"}],
                [{"id": "v1", "patient_id": "p1", "blood_pressure": "120/80"}],
            ]
        )
        tools = self._nurse_tools(client)

        ci = tools["check_in_patient"](appointment_id="a1", priority="urgent")
        self.assertTrue(ci["ok"])
        self.assertEqual(ci["queue_entry"]["queue_number"], 5)

        rs = tools["reschedule_appointment"](
            appointment_id="a1",
            new_scheduled_at="2026-12-21T11:00:00Z",
            reason="Doctor delayed",
        )
        self.assertTrue(rs["ok"])

        vt = tools["record_patient_vitals"](
            patient_id="p1",
            blood_pressure="120/80",
            heart_rate=74,
            temperature_c=36.8,
        )
        self.assertTrue(vt["ok"])
        self.assertEqual(client.call_log[-1][1][0][1]["recorded_by"], "nurse-1")


class TestDoctorToolsAndSchemas(unittest.TestCase):
    def setUp(self) -> None:
        self.settings = Settings(
            gemini_api_key="dummy-key",
            gemini_model=DEFAULT_GEMINI_MODEL,
            supabase_url="https://example.supabase.co",
            supabase_key="dummy-supabase-key",
        )
        self.doctor = UserContext(user_id="doc-77", role="doctor", clinic_id="clinic-9")

    def test_doctor_clinical_writes_lock_doctor_id(self) -> None:
        client = FakeSupabaseClient(
            responses=[
                [{"id": "a1", "notes": "Cleared for discharge", "status": "completed"}],
                [{"id": "rx1", "medication_name": "Amoxicillin"}],
                [{"id": "lab1", "test_name": "CBC", "status": "pending"}],
                [{"id": "fb1", "rating": 5, "comment": "Excellent"}],
            ]
        )
        tools = {
            fn.__name__: fn
            for fn in build_tools_for_user(
                user=self.doctor,
                settings=self.settings,
                supabase_client=client,  # type: ignore[arg-type]
            )
        }

        upd = tools["update_appointment_notes"](
            appointment_id="a1",
            notes="Cleared for discharge",
            status="completed",
        )
        self.assertTrue(upd["ok"])
        self.assertIn(("eq", "doctor_id", "doc-77"), client.call_log[0][1])

        rx = tools["create_prescription"](
            patient_id="p1",
            medication_name="Amoxicillin",
            dosage="500mg",
            frequency="Every 8 hours",
            duration="7 days",
        )
        self.assertTrue(rx["ok"])
        self.assertEqual(client.call_log[1][1][0][1]["doctor_id"], "doc-77")

        lab = tools["order_lab_test"](patient_id="p1", test_name="CBC")
        self.assertTrue(lab["ok"])
        self.assertEqual(client.call_log[2][1][0][1]["doctor_id"], "doc-77")

        fb = tools["get_my_feedbacks"]()
        self.assertTrue(fb["ok"])
        self.assertEqual(fb["average_rating"], 5.0)

    def test_all_roles_produce_valid_gemini_json_schemas_and_strict_isolation(self) -> None:
        genai_client = genai.Client(api_key="dummy-key")
        role_tool_sets: dict[str, set[str]] = {}

        for role in ("patient", "nurse", "doctor"):
            user = UserContext(user_id=f"{role}-1", role=role, clinic_id="clinic-1")
            fns = build_tools_for_user(user=user, settings=self.settings)
            role_tool_sets[role] = {fn.__name__ for fn in fns}
            for fn in fns:
                decl = types.FunctionDeclaration.from_callable(
                    client=genai_client._api_client,
                    callable=fn,
                    use_json_schema=True,
                )
                self.assertEqual(decl.name, fn.__name__)
                self.assertTrue(decl.description)

        # Verify requested tools exist in the right roles and never leak across roles
        self.assertIn("list_doctors", role_tool_sets["patient"])
        self.assertIn("get_doctor_feedbacks", role_tool_sets["patient"])
        self.assertNotIn("schedule_appointment", role_tool_sets["patient"])
        self.assertNotIn("reorder_appointment", role_tool_sets["patient"])
        self.assertNotIn("create_prescription", role_tool_sets["patient"])

        self.assertIn("schedule_appointment", role_tool_sets["nurse"])
        self.assertIn("reorder_appointment", role_tool_sets["nurse"])
        self.assertNotIn("create_prescription", role_tool_sets["nurse"])

        self.assertIn("create_prescription", role_tool_sets["doctor"])
        self.assertIn("get_my_feedbacks", role_tool_sets["doctor"])
        self.assertNotIn("reorder_appointment", role_tool_sets["doctor"])


class TestFastAPIServer(unittest.TestCase):
    def _build_client(self, *, allow_dev_auth: bool = True) -> TestClient:
        settings = Settings(
            gemini_api_key="dummy-key",
            gemini_model=DEFAULT_GEMINI_MODEL,
            supabase_url="https://example.supabase.co",
            supabase_key="dummy-supabase-key",
            allow_dev_auth_headers=allow_dev_auth,
        )

        def fake_agent_factory(user: UserContext) -> BasicAgent:
            mock_chat = MagicMock()
            mock_chat.send_message.side_effect = lambda msg: SimpleNamespace(
                text=f"[{user.role}:{user.user_id}] Echo: {msg}"
            )
            mock_genai = MagicMock()
            mock_genai.chats.create.return_value = mock_chat
            return BasicAgent(user=user, settings=settings, genai_client=mock_genai)

        app = create_app(settings=settings, agent_factory=fake_agent_factory)
        return TestClient(app)

    def test_health_and_role_tools_endpoints(self) -> None:
        client = self._build_client()
        self.assertEqual(client.get("/health").status_code, 200)

        nurse_tools = client.get(
            "/me/tools",
            headers={
                "X-Dev-User-Id": "n1",
                "X-Dev-Role": "nurse",
                "X-Dev-Clinic-Id": "c1",
            },
        ).json()["tools"]
        self.assertIn("schedule_appointment", nurse_tools)
        self.assertIn("reorder_appointment", nurse_tools)
        self.assertIn("list_doctors", nurse_tools)
        self.assertIn("get_doctor_feedbacks", nurse_tools)

    def test_auth_blocked_when_dev_headers_disabled(self) -> None:
        client = self._build_client(allow_dev_auth=False)
        resp = client.get(
            "/me/tools",
            headers={"X-Dev-User-Id": "p1", "X-Dev-Role": "patient"},
        )
        self.assertEqual(resp.status_code, 401)

    def test_chat_and_session_isolation(self) -> None:
        client = self._build_client()
        p1 = {"X-Dev-User-Id": "p1", "X-Dev-Role": "patient"}
        p2 = {"X-Dev-User-Id": "p2", "X-Dev-Role": "patient"}

        r1 = client.post("/chat", json={"message": "List doctors"}, headers=p1)
        self.assertEqual(r1.status_code, 200)
        sid = r1.json()["session_id"]

        self.assertFalse(client.delete(f"/sessions/{sid}", headers=p2).json()["deleted"])
        self.assertTrue(client.delete(f"/sessions/{sid}", headers=p1).json()["deleted"])


if __name__ == "__main__":
    unittest.main()
