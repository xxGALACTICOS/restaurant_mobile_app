from __future__ import annotations

import copy
import os
import tempfile
import unittest
import uuid
from datetime import datetime, timezone
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import MagicMock

from fastapi.testclient import TestClient
from google import genai
from google.genai import types

from agent.agent import BasicAgent
from agent.api.app import create_app
from agent.auth import UserContext
from agent.config import DEFAULT_GEMINI_MODEL, Settings
from agent.db.conversation_store import ConversationRepository
from agent.tools import build_tools_for_user


class FakeSupabaseQuery:
    """In-memory PostgREST query builder fake supporting select/insert/update/delete/eq/limit."""

    def __init__(self, tables: dict[str, list[dict]], table_name: str):
        self._tables = tables
        self._table_name = table_name
        self._op = "select"
        self._payload = None
        self._filters: list[tuple[str, str, object]] = []
        self._limit: int | None = None

    def select(self, columns: str = "*") -> FakeSupabaseQuery:
        self._op = "select"
        return self

    def insert(self, payload: dict | list[dict]) -> FakeSupabaseQuery:
        self._op = "insert"
        self._payload = copy.deepcopy(payload)
        return self

    def update(self, patch: dict) -> FakeSupabaseQuery:
        self._op = "update"
        self._payload = copy.deepcopy(patch)
        return self

    def delete(self) -> FakeSupabaseQuery:
        self._op = "delete"
        return self

    def eq(self, column: str, value: object) -> FakeSupabaseQuery:
        self._filters.append(("eq", column, value))
        return self

    def in_(self, column: str, values: list[object]) -> FakeSupabaseQuery:
        self._filters.append(("in", column, set(values)))
        return self

    def limit(self, count: int) -> FakeSupabaseQuery:
        self._limit = count
        return self

    def _matches(self, row: dict) -> bool:
        for op, col, val in self._filters:
            if op == "eq" and row.get(col) != val:
                return False
            if op == "in" and row.get(col) not in val:
                return False
        return True

    def execute(self) -> SimpleNamespace:
        rows = self._tables.setdefault(self._table_name, [])

        if self._op == "select":
            matched = [copy.deepcopy(r) for r in rows if self._matches(r)]
            if self._limit is not None:
                matched = matched[: self._limit]
            return SimpleNamespace(data=matched)

        if self._op == "insert":
            items = (
                self._payload
                if isinstance(self._payload, list)
                else [self._payload]
            )
            inserted = []
            for item in items:
                record = copy.deepcopy(item)
                if (
                    self._table_name
                    not in {"favorites", "clinic_settings", "working_hours"}
                    and "id" not in record
                ):
                    record["id"] = str(uuid.uuid4())
                if "created_at" not in record and self._table_name not in {
                    "clinic_settings",
                    "working_hours",
                }:
                    record["created_at"] = "2026-12-20T20:00:00+00:00"
                rows.append(record)
                inserted.append(copy.deepcopy(record))
            return SimpleNamespace(data=inserted)

        if self._op == "update":
            updated = []
            for row in rows:
                if self._matches(row):
                    row.update(copy.deepcopy(self._payload))
                    updated.append(copy.deepcopy(row))
            return SimpleNamespace(data=updated)

        if self._op == "delete":
            kept = []
            deleted = []
            for row in rows:
                if self._matches(row):
                    deleted.append(copy.deepcopy(row))
                else:
                    kept.append(row)
            self._tables[self._table_name] = kept
            return SimpleNamespace(data=deleted)

        raise ValueError(f"Unsupported op: {self._op}")


class FakeSupabaseClient:
    """In-memory Supabase fake mirroring the live 3yadty schema."""

    def __init__(self, initial_tables: dict[str, list[dict]] | None = None):
        self.tables: dict[str, list[dict]] = {
            k: copy.deepcopy(v) for k, v in (initial_tables or {}).items()
        }

    def rpc(self, name, params):
        def execute():
            if name == "patient_booking_slots_v2":
                rows = [{"visit_date": _today_iso(), "window_id": "18:30-22:00",
                         "next_number": 4, "wait_minutes": 10}] if params["p_clinic_id"] == 1 else []
                return SimpleNamespace(data=rows)
            if name == "booking_queue_info":
                return SimpleNamespace(data=dict(status="confirmed", queue_number=3, current=2, ahead=1, waiting_minutes=10))
            if name == "book_quoted_window_v1":
                if params["p_price"] != self.tables["clinics"][0]["price"]:
                    raise ValueError("Quote changed")
                row = dict(id="new-id", reference="new-ref", queue_number=4, patient_profile_id="patient-1",
                           period_id=params["p_window"], clinic_id=params["p_clinic_id"],
                           appointment_date=params["p_date"], status="pending", source="online")
                self.tables["appointments"].append(row)
                return SimpleNamespace(data=row)
            if name == "cancel_booking_v1":
                row = next(r for r in self.tables["appointments"] if r["reference"] == params["p_reference"])
                row["status"] = "cancelled"
                return SimpleNamespace(data=row)
            raise AssertionError(name)
        return SimpleNamespace(execute=execute)

    def table(self, name: str) -> FakeSupabaseQuery:
        return FakeSupabaseQuery(self.tables, name)


def _today_iso() -> str:
    from agent.tools.common import utc_today_iso

    return utc_today_iso()


def _sample_supabase() -> FakeSupabaseClient:
    today = _today_iso()
    return FakeSupabaseClient(
        {
            "profiles": [
                {
                    "id": "patient-1",
                    "role": "patient",
                    "full_name": "Bassam sherif",
                    "phone": "01013671031",
                    "avatar_path": None,
                    "created_at": "2026-12-20T14:24:04+00:00",
                },
                {
                    "id": "owner-1",
                    "role": "clinic",
                    "full_name": "احمد علي",
                    "phone": "01007803652",
                    "avatar_path": None,
                    "created_at": "2026-12-20T15:45:49+00:00",
                },
                {
                    "id": "owner-2",
                    "role": "clinic",
                    "full_name": "احمد خالس",
                    "phone": "01286941822",
                    "avatar_path": None,
                    "created_at": "2026-12-20T18:39:14+00:00",
                },
            ],
            "clinics": [
                {
                    "id": 1,
                    "owner_id": "owner-1",
                    "name": "عيادة الاخلاص",
                    "doctor_name": "احمد علي",
                    "specialty": "الباطنة",
                    "phone": "01007803652",
                    "address": "6 شارع قصر النيل، القاهرة",
                    "area": "قصر النيل",
                    "price": 350.0,
                    "latitude": 30.047,
                    "longitude": 31.236,
                    "image_path": None,
                    "created_at": "2026-12-20T15:45:50+00:00",
                },
                {
                    "id": 2,
                    "owner_id": "owner-2",
                    "name": "عياد الامل",
                    "doctor_name": "احمد خالس",
                    "specialty": "طب الأطفال",
                    "phone": "01286941822",
                    "address": "شبرا الخيمة، القليوبية",
                    "area": "شبرا الخيمة",
                    "price": 50.0,
                    "latitude": 30.149,
                    "longitude": 31.278,
                    "image_path": None,
                    "created_at": "2026-12-20T18:39:15+00:00",
                },
            ],
            "clinic_settings": [
                {
                    "clinic_id": 1,
                    "is_open": True,
                    "temporary_closure": False,
                    "daily_limit": 25,
                    "average_visit_minutes": 10,
                    "break_start": "18:00:00",
                    "break_end": "18:30:00",
                },
                {
                    "clinic_id": 2,
                    "is_open": False,
                    "temporary_closure": True,
                    "daily_limit": 20,
                    "average_visit_minutes": 15,
                    "break_start": None,
                    "break_end": None,
                },
            ],
            "working_hours": [
                {
                    "clinic_id": 1,
                    "weekday": 0,
                    "enabled": True,
                    "start_time": "13:00:00",
                    "end_time": "22:00:00",
                },
                {
                    "clinic_id": 1,
                    "weekday": 1,
                    "enabled": True,
                    "start_time": "13:00:00",
                    "end_time": "22:00:00",
                },
            ],
            "clinic_patients": [
                {
                    "id": "cp-1",
                    "clinic_id": 1,
                    "patient_profile_id": "patient-1",
                    "full_name": "Bassam sherif",
                    "phone": "01013671031",
                    "email": "bassam@example.com",
                    "created_at": "2026-12-20T15:50:33+00:00",
                },
                {
                    "id": "cp-2",
                    "clinic_id": 1,
                    "patient_profile_id": None,
                    "full_name": "محمد صلاح",
                    "phone": "01101780575",
                    "email": None,
                    "created_at": "2026-12-20T18:26:45+00:00",
                },
                {
                    "id": "cp-other",
                    "clinic_id": 2,
                    "patient_profile_id": None,
                    "full_name": "عمر",
                    "phone": "01999999999",
                    "email": None,
                    "created_at": "2026-12-20T19:00:00+00:00",
                },
            ],
            "appointments": [
                {
                    "id": "appt-1",
                    "reference": "ref-1",
                    "clinic_id": 1,
                    "patient_profile_id": "patient-1",
                    "clinic_patient_id": "cp-1",
                    "patient_name": "Bassam sherif",
                    "phone": "01013671031",
                    "appointment_date": today,
                    "period_id": "evening",
                    "scheduled_time": "14:00:00",
                    "queue_number": 1,
                    "source": "online",
                    "status": "completed",
                    "category": "consultation",
                    "notes": "متابعة ضغط",
                    "created_at": "2026-12-20T15:50:33+00:00",
                    "started_at": "2026-12-20T16:00:00+00:00",
                    "completed_at": "2026-12-20T16:15:00+00:00",
                    "visit_price": 350.0,
                },
                {
                    "id": "appt-2",
                    "reference": "ref-2",
                    "clinic_id": 1,
                    "patient_profile_id": None,
                    "clinic_patient_id": "cp-2",
                    "patient_name": "محمد صلاح",
                    "phone": "01101780575",
                    "appointment_date": today,
                    "period_id": "night",
                    "scheduled_time": "18:30:00",
                    "queue_number": 2,
                    "source": "manual",
                    "status": "in_progress",
                    "category": "consultation",
                    "notes": "",
                    "created_at": "2026-12-20T18:26:45+00:00",
                    "started_at": "2026-12-20T18:35:00+00:00",
                    "completed_at": None,
                    "visit_price": 350.0,
                },
                {
                    "id": "appt-3",
                    "reference": "ref-3",
                    "clinic_id": 1,
                    "patient_profile_id": "patient-1",
                    "clinic_patient_id": "cp-1",
                    "patient_name": "Bassam sherif",
                    "phone": "01013671031",
                    "appointment_date": today,
                    "period_id": "night",
                    "scheduled_time": "18:30:00",
                    "queue_number": 3,
                    "source": "online",
                    "status": "confirmed",
                    "category": "follow_up",
                    "notes": "",
                    "created_at": "2026-12-20T18:30:00+00:00",
                    "started_at": None,
                    "completed_at": None,
                    "visit_price": 350.0,
                },
                {
                    "id": "appt-other",
                    "reference": "ref-other",
                    "clinic_id": 2,
                    "patient_profile_id": "patient-2",
                    "clinic_patient_id": "cp-other",
                    "patient_name": "عمر",
                    "phone": "01999999999",
                    "appointment_date": today,
                    "period_id": "evening",
                    "scheduled_time": "14:00:00",
                    "queue_number": 1,
                    "source": "online",
                    "status": "pending",
                    "category": "consultation",
                    "notes": "",
                    "created_at": "2026-12-20T19:00:00+00:00",
                    "started_at": None,
                    "completed_at": None,
                    "visit_price": 50.0,
                },
            ],
            "favorites": [],
            "reviews": [
                {
                    "id": "rev-existing",
                    "appointment_id": "appt-old",
                    "clinic_id": 1,
                    "patient_id": "patient-2",
                    "rating": 5,
                    "comment": "ممتاز جدا",
                    "created_at": "2026-12-19T12:00:00+00:00",
                }
            ],
            "account_notifications": [
                {
                    "id": "notif-1",
                    "recipient_id": "patient-1",
                    "kind": "confirmed",
                    "title": "تم تأكيد الحجز",
                    "message": "رقم الدور: 3 - 2026-12-20",
                    "is_read": False,
                    "created_at": "2026-12-20T18:31:00+00:00",
                },
                {
                    "id": "notif-2",
                    "recipient_id": "owner-1",
                    "kind": "queue",
                    "title": "طلب حجز جديد",
                    "message": "رقم الدور: 3 - 2026-12-20",
                    "is_read": False,
                    "created_at": "2026-12-20T18:31:00+00:00",
                },
            ],
            "financial_transactions": [
                {
                    "id": "tx-1",
                    "clinic_id": 1,
                    "appointment_id": "appt-1",
                    "type": "income",
                    "amount": 350.0,
                    "category": "consultation",
                    "transaction_date": today,
                    "payment_method": "cash",
                    "description": "كشف باطنة",
                    "notes": "",
                    "created_at": "2026-12-20T16:15:00+00:00",
                }
            ],
        }
    )


class TestConfig(unittest.TestCase):
    def test_settings_loads_supabase_and_gemini_env(self) -> None:
        with tempfile.NamedTemporaryFile("w", suffix=".env") as env_file:
            env_file.write(
                "GEMINI_NEON_API_KEY=neon-secret\n"
                "GEMINI_MODEL=gemini-2.5-pro\n"
                "SUPABASE_URL=https://example.supabase.co\n"
                "SUPABASE_KEY=sb_test_key\n"
                "ALLOW_DEV_AUTH_HEADERS=true\n"
            )
            env_file.flush()

            keys = (
                "GEMINI_NEON_API_KEY",
                "GEMINI_API_KEY",
                "GEMINI_MODEL",
                "SUPABASE_URL",
                "SUPABASE_KEY",
                "SUPABASE_SERVICE_ROLE_KEY",
                "SUPABASE_ANON_KEY",
                "ALLOW_DEV_AUTH_HEADERS",
            )
            old_env = {k: os.environ.pop(k, None) for k in keys}
            try:
                settings = Settings.from_env(env_file=env_file.name)
                self.assertEqual(settings.require_gemini_api_key(), "neon-secret")
                self.assertEqual(settings.gemini_model, "gemini-2.5-pro")
                self.assertTrue(settings.allow_dev_auth_headers)
                self.assertEqual(
                    settings.require_supabase_config(),
                    ("https://example.supabase.co", "sb_test_key"),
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
            supabase_key="dummy-sb-key",
        )
        from agent.tools.booking_flow import BookingFlow
        self.flow = BookingFlow()
        self.patient = UserContext(user_id="patient-1", role="patient")

    def _patient_tools(self, db: FakeSupabaseClient) -> dict:
        return {
            fn.__name__: fn
            for fn in build_tools_for_user(
                user=self.patient,
                settings=self.settings,
                supabase_client=db,
                booking_flow=self.flow,
            )
        }

    def test_confirmation_is_bound_to_the_chat_and_price(self):
        db = _sample_supabase()
        bot = BasicAgent(user=self.patient, settings=self.settings, supabase_client=db, genai_client=MagicMock())
        book = next(t for t in bot.tools if t.__name__ == "create_my_appointment")
        count = len(db.tables["appointments"])
        def propose(_):
            book(1, _today_iso(), "18:30-22:00")
            return SimpleNamespace(text="تم الحجز")
        bot._chat.send_message.side_effect = propose
        reply = bot.ask("احجز في العيادة الأولى في الفترة المسائية")
        code = "تأكيد " + bot.booking_flow.pending[3]
        self.assertIn(code, reply)
        self.assertNotIn("تم الحجز", reply)
        self.assertIn("غير صالح", self.flow.receive(code))
        db.tables["clinics"][0]["price"] += 1
        self.assertIn("السعر", list(bot.stream_events(code))[-1]["data"]["reply"])
        self.assertEqual(count, len(db.tables["appointments"]))
        self.assertIn("غير صالح", bot.ask(code))

    def test_pending_is_a_saved_visit_not_a_wait_for_system(self):
        db = _sample_supabase()
        bot = BasicAgent(user=self.patient, settings=self.settings, supabase_client=db, genai_client=MagicMock())
        bot._chat.send_message.return_value = SimpleNamespace(text="الحجز منتظر تأكيد النظام")
        self.assertIn("ref-3", bot.ask("حصل إيه في الموعد؟"))
        self.assertNotIn("تأكيد النظام", bot.ask("حصل إيه في الموعد؟"))

    def test_cairo_weekdays_and_patient_date_selection(self):
        from unittest.mock import patch
        from datetime import date, timedelta
        from agent.tools.booking_flow import day_label
        from agent.tools.patient_menu import requested_day, normalize
        db = _sample_supabase()
        bot = BasicAgent(user=self.patient, settings=self.settings, supabase_client=db, genai_client=MagicMock())
        def send(message):
            return list(bot.stream_events(message))[-1]["data"]
        self.assertEqual(day_label("2026-12-29"), "الثلاثاء 2026-12-29")
        self.assertEqual(day_label("2027-01-01"), "الجمعة 2027-01-01")
        with patch("agent.tools.patient_menu.utc_today_iso", return_value="2026-12-26"), patch(
                __name__ + "._today_iso", return_value="2026-12-29") as slot_day:
            for i, name in enumerate(("السبت","الأحد","الاتنين","التلات","الأربعاء","الخميس","الجمعة")):
                self.assertEqual(requested_day(normalize(name)), (date(2026,12,26) + timedelta(days=i)).isoformat())
            send("حجز جديد")
            self.assertIn("الثلاثاء 2026-12-29", send("1")["reply"])
            missing = send("عايز احجز الاتنين اول فتره")
            self.assertIn("الاثنين 2026-12-28", missing["reply"])
            self.assertFalse(missing["actions"])
            self.assertIn("غير متطابقين", send("احجز الاثنين ٢٩-١٢-٢٠٢٦")["reply"])
            slot_day.return_value = "2026-12-28"
            self.assertIn("الاثنين 2026-12-28", send("احجز يوم الاتنين")["reply"])
            proposal = send("1")
            self.assertIn("الاثنين 2026-12-28", proposal["reply"])
            old = proposal["actions"]["تأكيد الحجز"]
            send("احجز التلات")
            self.assertIn("غير صالح", send(old)["reply"])
            send("احجز الاثنين")
            code = send("1")["actions"]["تأكيد الحجز"]
            self.assertIn("الاثنين 2026-12-28", send(code)["reply"])
            self.assertEqual(db.tables["appointments"][-1]["appointment_date"], "2026-12-28")
        bot._chat.send_message_stream.assert_not_called()

    def test_patient_cancel_followup_with_restricted_columns(self):
        from unittest.mock import patch
        db = _sample_supabase()
        bot = BasicAgent(user=self.patient, settings=self.settings, supabase_client=db, genai_client=MagicMock())
        original = FakeSupabaseQuery.select
        def restricted(query, columns="*"):
            if query._table_name == "appointments" and columns == "*":
                raise PermissionError("restricted columns")
            return original(query, columns)
        def send(message):
            return list(bot.stream_events(message))[-1]["data"]
        with patch.object(FakeSupabaseQuery, "select", restricted):
            self.assertIn("ref-3", send("حجوزاتي")["reply"])
            change = send("طيب عايز الغي الحجز ده واحجز نفس اليوم الفترة الي بعدها")
            self.assertIn("تأكيد منفصل", change["reply"])
            for phrase in ("جرب تلغي الحجز", "جرب الغي الحجز", "عايز الغيه"):
                proposal = send(phrase)
                self.assertIn("ref-3", proposal["reply"])
                code = proposal["actions"]["تأكيد الإلغاء"]
                self.assertIn("ref-3", send("متلغاش")["reply"])
                self.assertIn("غير صالح", send(code)["reply"])
            code = send("عايز ألغيه")["actions"]["تأكيد الإلغاء"]
            self.assertIn("تم إلغاء", send(code)["reply"])
        bot._chat.send_message_stream.assert_not_called()

    def test_patient_menu_round_trip_without_model(self):
        db = _sample_supabase()
        bot = BasicAgent(user=self.patient, settings=self.settings, supabase_client=db, genai_client=MagicMock())
        def send(message):
            event = list(bot.stream_events(message))[-1]
            self.assertEqual(event["event"], "done", event)
            return event["data"]
        self.assertIn("ref-3", send("حجوزاتي")["reply"])
        self.assertIn("قبلك: 1", send("متابعة الدور")["reply"])
        cancel = send("الغى الحجز")["actions"]["تأكيد الإلغاء"]
        self.assertIn("تم إلغاء", send(cancel)["reply"])
        send("حجز جديد")
        self.assertIn("6:30", send("اختيار ١")["reply"])
        proposal = send("اختيار 1")
        code = proposal["actions"]["تأكيد الحجز"]
        self.assertIn("تأكيد الحجز", send("تاكيد")["actions"])
        self.assertIn("تأكيد الحجز", send("تأكيد 0000")["actions"])
        self.assertFalse(any(r["reference"] == "new-ref" for r in db.tables["appointments"]))
        receipt = send(code)["reply"]
        self.assertIn("new-ref", receipt)
        self.assertIn("مسجّل", receipt)
        self.assertIn("new-ref", send("عايز أشوف مواعيدي")["reply"])
        send("إلغاء حجز")
        send("تراجع")
        self.assertEqual(db.tables["appointments"][-1]["status"], "pending")
        bot._chat.send_message_stream.assert_not_called()

    def test_directory_list_details_reviews_and_availability(self) -> None:
        db = _sample_supabase()
        tools = self._patient_tools(db)

        all_clinics = tools["list_clinics"]()
        self.assertTrue(all_clinics["ok"])
        self.assertEqual(all_clinics["count"], 2)
        # Highest rated clinic comes first
        self.assertEqual(all_clinics["clinics"][0]["id"], 1)
        self.assertEqual(all_clinics["clinics"][0]["average_rating"], 5.0)

        open_only = tools["list_clinics"](open_only=True, max_price=400)
        self.assertEqual(open_only["count"], 1)
        self.assertEqual(open_only["clinics"][0]["id"], 1)

        details = tools["get_clinic_details"](clinic_id=1)
        self.assertTrue(details["ok"])
        self.assertEqual(details["settings"]["daily_limit"], 25)
        self.assertEqual(len(details["working_hours"]), 2)
        self.assertEqual(details["rating_summary"]["review_count"], 1)

        revs = tools["get_clinic_reviews"](clinic_id=1)
        self.assertTrue(revs["ok"])
        self.assertEqual(revs["count"], 1)

        avail = tools["get_clinic_availability"](clinic_id=1, date=_today_iso())
        self.assertTrue(avail["ok"])
        self.assertEqual(avail["windows"][0]["next_number"], 4)
        self.assertFalse(tools["get_clinic_availability"](1, "2099-01-01")["accepting_bookings"])

    def test_patient_profile_favorites_queue_booking_cancel_reviews_and_notifications(self) -> None:
        db = _sample_supabase()
        tools = self._patient_tools(db)

        # Profile read & update
        prof = tools["get_my_profile"]()
        self.assertTrue(prof["ok"])
        self.assertEqual(prof["profile"]["full_name"], "Bassam sherif")
        self.assertEqual(prof["summary"]["unread_notifications_count"], 1)

        upd_prof = tools["update_my_profile"](phone="01099998888")
        self.assertTrue(upd_prof["ok"])
        self.assertEqual(upd_prof["profile"]["phone"], "01099998888")

        # Favorites add/list/remove
        add_fav = tools["add_favorite_clinic"](clinic_id=1)
        self.assertTrue(add_fav["ok"])
        self.assertFalse(add_fav["already_favorited"])
        favs = tools["get_my_favorites"]()
        self.assertEqual(favs["count"], 1)
        self.assertEqual(favs["favorites"][0]["clinic"]["name"], "عيادة الاخلاص")
        rem_fav = tools["remove_favorite_clinic"](clinic_id=1)
        self.assertTrue(rem_fav["removed"])
        self.assertEqual(tools["get_my_favorites"]()["count"], 0)

        # Appointments & live queue status
        mine = tools["get_my_appointments"]()
        self.assertTrue(mine["ok"])
        self.assertEqual(mine["count"], 2)

        q_status = tools["get_my_queue_status"](appointment_id_or_ref="ref-3")
        self.assertTrue(q_status["ok"])
        self.assertEqual(q_status["queue_number"], 3)
        self.assertEqual(q_status["current_in_progress_queue"], 2)
        self.assertEqual(q_status["patients_ahead"], 1)
        self.assertEqual(q_status["estimated_wait_minutes"], 10)

        # Cannot book closed clinic
        closed = tools["create_my_appointment"](
            clinic_id=2, date="2026-12-21", period_id="evening"
        )
        self.assertFalse(closed["ok"])
        self.assertFalse(tools["create_my_appointment"](1, _today_iso(), "night")["ok"])
        count = len(db.tables["appointments"])
        proposed = tools["create_my_appointment"](1, _today_iso(), "18:30-22:00")
        self.assertTrue(proposed["requires_confirmation"])
        self.assertEqual(count, len(db.tables["appointments"]))
        self.assertIn("new-ref", self.flow.receive("تأكيد " + self.flow.pending[3]))
        appt = db.tables["appointments"][-1]
        self.assertEqual(appt["period_id"], "18:30-22:00")
        self.assertEqual(appt["queue_number"], 4)
        self.assertEqual(appt["patient_profile_id"], "patient-1")
        self.assertEqual(appt["source"], "online")

        # Cannot cancel another patient's appointment
        denied = tools["cancel_my_appointment"](appointment_id_or_ref="ref-other")
        self.assertFalse(denied["ok"])

        # Cannot cancel completed appointment
        comp_deny = tools["cancel_my_appointment"](appointment_id_or_ref="appt-1")
        self.assertFalse(comp_deny["ok"])

        # Can cancel own newly created appointment
        cancelled = tools["cancel_my_appointment"](
            appointment_id_or_ref=appt["reference"], reason="ظرف طارئ"
        )
        self.assertTrue(cancelled["ok"])
        self.assertTrue(cancelled["requires_confirmation"])
        self.assertEqual(appt["status"], "pending")
        self.assertIn("تم إلغاء", self.flow.receive("تأكيد " + self.flow.pending[3]))
        self.assertEqual(appt["status"], "cancelled")

        # Review completed appointment (appt-1) and prevent duplicates
        rev = tools["submit_clinic_review"](
            appointment_id_or_ref="ref-1", rating=5, comment="دكتور ممتاز"
        )
        self.assertTrue(rev["ok"])
        dup_rev = tools["submit_clinic_review"](
            appointment_id_or_ref="ref-1", rating=4, comment="مكرر"
        )
        self.assertFalse(dup_rev["ok"])
        my_revs = tools["get_my_reviews"]()
        self.assertEqual(my_revs["count"], 1)

        # Notifications read & mark read
        notifs = tools["get_my_notifications"](unread_only=True)
        self.assertTrue(notifs["ok"])
        self.assertGreaterEqual(notifs["unread_count"], 1)
        marked = tools["mark_notifications_read"]()
        self.assertTrue(marked["ok"])
        self.assertEqual(
            tools["get_my_notifications"](unread_only=True)["unread_count"], 0
        )


class TestDoctorClinicAndNurseTools(unittest.TestCase):
    def setUp(self) -> None:
        self.settings = Settings(
            gemini_api_key="dummy-key",
            gemini_model=DEFAULT_GEMINI_MODEL,
            supabase_url="https://example.supabase.co",
            supabase_key="dummy-sb-key",
        )
        # Note: clinic_id is intentionally omitted to verify auto-resolution via clinics.owner_id!
        self.doctor_user = UserContext(user_id="owner-1", role="doctor", clinic_id=None)

    def _doctor_tools(self, db: FakeSupabaseClient) -> dict:
        return {
            fn.__name__: fn
            for fn in build_tools_for_user(
                user=self.doctor_user,
                settings=self.settings,
                supabase_client=db,
            )
        }

    def test_doctor_clinic_overview_settings_working_hours_and_profile(self) -> None:
        db = _sample_supabase()
        tools = self._doctor_tools(db)

        overview = tools["get_my_clinic_overview"]()
        self.assertTrue(overview["ok"])
        self.assertEqual(overview["clinic"]["id"], 1)
        self.assertEqual(overview["total_patients"], 2)
        self.assertEqual(overview["today_summary"]["total_appointments"], 3)

        upd_prof = tools["update_clinic_profile"](price=400.0, area="وسط البلد")
        self.assertTrue(upd_prof["ok"])
        self.assertEqual(upd_prof["clinic"]["price"], 400.0)
        self.assertEqual(upd_prof["clinic"]["area"], "وسط البلد")

        upd_cfg = tools["update_clinic_settings"](
            daily_limit=30, average_visit_minutes=12, break_start="17:30", break_end="18:00"
        )
        self.assertTrue(upd_cfg["ok"])
        self.assertEqual(upd_cfg["settings"]["daily_limit"], 30)
        self.assertEqual(upd_cfg["settings"]["break_start"], "17:30:00")

        upd_wh = tools["update_working_hours"](
            weekday=2, enabled=True, start_time="14:00", end_time="21:00"
        )
        self.assertTrue(upd_wh["ok"])
        self.assertEqual(upd_wh["working_day"]["weekday"], 2)
        self.assertTrue(upd_wh["working_day"]["enabled"])

        closed = tools["update_clinic_closure"](temporary_closure=True)
        self.assertTrue(closed["ok"])
        self.assertTrue(closed["settings"]["temporary_closure"])
        self.assertFalse(closed["settings"]["is_open"])

    def test_manual_booking_queue_reorder_status_notes_reschedule_and_isolation(self) -> None:
        db = _sample_supabase()
        tools = self._doctor_tools(db)

        # Create a manual walk-in booking
        created = tools["create_manual_appointment"](
            patient_name="سارة علي",
            phone="01001234567",
            date=_today_iso(),
            period_id="night",
            notes="حالة عاجلة",
        )
        self.assertTrue(created["ok"])
        new_id = created["appointment"]["id"]
        self.assertEqual(created["appointment"]["queue_number"], 4)
        self.assertEqual(created["appointment"]["source"], "manual")
        self.assertIsNotNone(created["clinic_patient"])

        # Reorder new booking to position 1 among active appointments (appt-2, appt-3, new_id)
        # without colliding with completed appt-1 at queue_number 1.
        reordered = tools["reorder_queue_appointment"](
            appointment_id_or_ref=new_id, new_queue_number=1
        )
        self.assertTrue(reordered["ok"])
        self.assertEqual(
            [a["id"] for a in reordered["queue"]], [new_id, "appt-2", "appt-3"]
        )
        self.assertEqual([a["queue_number"] for a in reordered["queue"]], [2, 3, 4])
        self.assertEqual(reordered["new_queue_number"], 2)

        # Status progression sets started_at & completed_at
        in_prog = tools["update_appointment_status"](
            appointment_id_or_ref=new_id, status="in_progress"
        )
        self.assertTrue(in_prog["ok"])
        self.assertIsNotNone(in_prog["appointment"]["started_at"])

        notes_upd = tools["update_appointment_notes"](
            appointment_id_or_ref=new_id, notes="ضغط طبيعي", append=True
        )
        self.assertTrue(notes_upd["ok"])
        self.assertIn("حالة عاجلة", notes_upd["appointment"]["notes"])
        self.assertIn("ضغط طبيعي", notes_upd["appointment"]["notes"])

        comp = tools["update_appointment_status"](
            appointment_id_or_ref=new_id, status="completed"
        )
        self.assertTrue(comp["ok"])
        self.assertIsNotNone(comp["appointment"]["completed_at"])

        # Cross-tenant isolation: cannot touch clinic 2's appointment
        cross = tools["update_appointment_status"](
            appointment_id_or_ref="appt-other", status="cancelled"
        )
        self.assertFalse(cross["ok"])

        # Reschedule appt-3 to new date -> queue_number becomes 1
        resched = tools["reschedule_appointment"](
            appointment_id_or_ref="ref-3",
            new_date="2026-12-25",
            new_period_id="evening",
            reason="طلب المريض",
        )
        self.assertTrue(resched["ok"])
        self.assertEqual(resched["appointment"]["appointment_date"], "2026-12-25")
        self.assertEqual(resched["appointment"]["queue_number"], 1)
        self.assertEqual(resched["appointment"]["period_id"], "evening")

    def test_patients_roster_history_finances_analytics_and_reviews(self) -> None:
        db = _sample_supabase()
        tools = self._doctor_tools(db)

        roster = tools["list_clinic_patients"]()
        self.assertTrue(roster["ok"])
        self.assertEqual(roster["count"], 2)  # Clinic 2's patient is never leaked

        hist = tools["get_patient_history"](query="01013671031")
        self.assertTrue(hist["ok"])
        self.assertEqual(len(hist["matched_patients"]), 1)
        self.assertEqual(hist["summary"]["total_appointments"], 2)
        self.assertEqual(hist["summary"]["completed_visits"], 1)
        self.assertEqual(hist["summary"]["total_spend"], 350.0)

        added = tools["add_or_update_clinic_patient"](
            full_name="خالد حسن", phone="01234567890", email="khaled@example.com"
        )
        self.assertTrue(added["ok"])
        self.assertEqual(added["action"], "created")

        # Financial transactions
        tx_rec = tools["record_financial_transaction"](
            transaction_type="expense",
            amount=100.0,
            category="supplies",
            payment_method="cash",
            transaction_date=_today_iso(),
            description="مستلزمات طبية",
        )
        self.assertTrue(tx_rec["ok"])

        txs = tools["get_financial_transactions"]()
        self.assertTrue(txs["ok"])
        self.assertEqual(txs["totals"]["total_income"], 350.0)
        self.assertEqual(txs["totals"]["total_expense"], 100.0)
        self.assertEqual(txs["totals"]["net_balance"], 250.0)

        # Analytics report
        analytics = tools["get_clinic_analytics"]()
        self.assertTrue(analytics["ok"])
        self.assertEqual(analytics["appointments_summary"]["total"], 3)
        self.assertEqual(
            analytics["appointments_summary"]["average_actual_visit_minutes"], 15.0
        )
        self.assertEqual(
            analytics["financial_summary"]["completed_appointments_revenue"], 350.0
        )
        self.assertEqual(analytics["financial_summary"]["recorded_net_balance"], 250.0)
        self.assertEqual(analytics["rating_summary"]["average_rating"], 5.0)

        # Reviews
        revs = tools["get_my_clinic_reviews"]()
        self.assertTrue(revs["ok"])
        self.assertEqual(revs["count"], 1)

    def test_all_roles_produce_valid_gemini_json_schemas_and_strict_isolation(self) -> None:
        genai_client = genai.Client(api_key="dummy-key")
        role_tool_sets: dict[str, set[str]] = {}

        for role in ("patient", "clinic", "nurse", "doctor"):
            user = UserContext(user_id=f"{role}-1", role=role, clinic_id=1)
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

        # Patient tools are strictly isolated from clinic/doctor management tools
        self.assertIn("list_clinics", role_tool_sets["patient"])
        self.assertIn("create_my_appointment", role_tool_sets["patient"])
        self.assertIn("get_my_queue_status", role_tool_sets["patient"])
        self.assertIn("submit_clinic_review", role_tool_sets["patient"])
        self.assertIn("get_my_notifications", role_tool_sets["patient"])
        self.assertNotIn("create_manual_appointment", role_tool_sets["patient"])
        self.assertNotIn("get_clinic_analytics", role_tool_sets["patient"])
        self.assertNotIn("record_financial_transaction", role_tool_sets["patient"])

        # Doctor & clinic get full management + analytics + finance + reviews suite
        for staff_role in ("doctor", "clinic"):
            self.assertIn("get_my_clinic_overview", role_tool_sets[staff_role])
            self.assertIn("get_clinic_analytics", role_tool_sets[staff_role])
            self.assertIn("record_financial_transaction", role_tool_sets[staff_role])
            self.assertIn("get_patient_history", role_tool_sets[staff_role])
            self.assertIn("update_working_hours", role_tool_sets[staff_role])
            self.assertNotIn("create_my_appointment", role_tool_sets[staff_role])

        # Nurse gets queue/booking/roster tools but NOT finance or clinic profile/closure edits
        self.assertIn("reorder_queue_appointment", role_tool_sets["nurse"])
        self.assertIn("list_clinic_patients", role_tool_sets["nurse"])
        self.assertNotIn("record_financial_transaction", role_tool_sets["nurse"])
        self.assertNotIn("update_clinic_closure", role_tool_sets["nurse"])
        self.assertNotIn("update_clinic_profile", role_tool_sets["nurse"])


class TestFastAPIServer(unittest.TestCase):
    def _build_client(
        self,
        *,
        allow_dev_auth: bool = True,
        fake_db: FakeSupabaseClient | None = None,
        captured_histories: list | None = None,
    ) -> TestClient:
        settings = Settings(
            gemini_api_key="dummy-key",
            gemini_model=DEFAULT_GEMINI_MODEL,
            supabase_url="https://example.supabase.co",
            supabase_key="dummy-sb-key",
            allow_dev_auth_headers=allow_dev_auth,
        )
        db = fake_db if fake_db is not None else _sample_supabase()
        repo = ConversationRepository(settings, supabase_client=db)

        def fake_agent_factory(user: UserContext, *, history=None) -> BasicAgent:
            if captured_histories is not None:
                captured_histories.append(list(history or []))
            mock_chat = MagicMock()
            mock_chat.send_message.side_effect = lambda msg: SimpleNamespace(
                text=f"[{user.role}:{user.user_id}] Echo: {msg}"
            )

            def fake_stream(msg: str):
                yield SimpleNamespace(text="Hello ")
                yield SimpleNamespace(text=f"{user.role}: ")
                yield SimpleNamespace(text=msg)

            mock_chat.send_message_stream.side_effect = fake_stream
            mock_genai = MagicMock()
            mock_genai.chats.create.return_value = mock_chat
            return BasicAgent(
                user=user,
                settings=settings,
                history=history,
                supabase_client=db,
                genai_client=mock_genai,
            )

        app = create_app(
            settings=settings,
            agent_factory=fake_agent_factory,
            conversation_repository=repo,
        )
        return TestClient(app)

    def test_health_and_role_tools_endpoints(self) -> None:
        client = self._build_client()
        health = client.get("/health")
        self.assertEqual(health.status_code, 200)
        self.assertEqual(health.json()["conversation_storage"], "supabase")

        doc_resp = client.get(
            "/me/tools",
            headers={
                "X-Dev-User-Id": "owner-1",
                "X-Dev-Role": "doctor",
                "X-Dev-Clinic-Id": "1",
            },
        )
        self.assertEqual(doc_resp.status_code, 200)
        body = doc_resp.json()
        self.assertEqual(body["clinic_id"], 1)
        self.assertIn("get_clinic_analytics", body["tools"])
        self.assertIn("get_patient_history", body["tools"])
        self.assertIn("list_clinics", body["tools"])

    def test_auth_blocked_when_dev_headers_disabled(self) -> None:
        client = self._build_client(allow_dev_auth=False)
        resp = client.get(
            "/me/tools",
            headers={"X-Dev-User-Id": "p1", "X-Dev-Role": "patient"},
        )
        self.assertEqual(resp.status_code, 401)

    def test_chat_persists_to_db_isolates_users_and_rehydrates_after_restart(self) -> None:
        db = _sample_supabase()
        histories_run1: list = []
        client1 = self._build_client(fake_db=db, captured_histories=histories_run1)
        p1 = {"X-Dev-User-Id": "patient-1", "X-Dev-Role": "patient"}
        p2 = {"X-Dev-User-Id": "patient-2", "X-Dev-Role": "patient"}

        r1 = client1.post("/chat", json={"message": "اعرض العيادات"}, headers=p1)
        self.assertEqual(r1.status_code, 200)
        sid = r1.json()["session_id"]

        # Verify saved in DB & retrievable via GET /sessions and GET /sessions/{id}/messages
        sessions_resp = client1.get("/sessions", headers=p1)
        self.assertEqual(sessions_resp.status_code, 200)
        sessions = sessions_resp.json()["sessions"]
        self.assertEqual(len(sessions), 1)
        self.assertEqual(sessions[0]["session_id"], sid)
        self.assertEqual(sessions[0]["title"], "اعرض العيادات")
        self.assertEqual(sessions[0]["message_count"], 2)

        msgs_resp = client1.get(f"/sessions/{sid}/messages", headers=p1)
        self.assertEqual(msgs_resp.status_code, 200)
        msgs = msgs_resp.json()["messages"]
        self.assertEqual(len(msgs), 2)
        self.assertEqual(msgs[0]["sender"], "user")
        self.assertEqual(msgs[0]["content"], "اعرض العيادات")
        self.assertEqual(msgs[1]["sender"], "assistant")

        # User p2 cannot read or delete p1's conversation
        self.assertEqual(client1.get(f"/sessions/{sid}/messages", headers=p2).status_code, 404)
        self.assertFalse(client1.delete(f"/sessions/{sid}", headers=p2).json()["deleted"])

        # Simulate server restart (new FastAPI app sharing same DB) -> resumes & rehydrates history!
        histories_run2: list = []
        client2 = self._build_client(fake_db=db, captured_histories=histories_run2)
        r2 = client2.post(
            "/chat",
            json={"session_id": sid, "message": "احجز في العيادة الأولى"},
            headers=p1,
        )
        self.assertEqual(r2.status_code, 200)
        self.assertEqual(r2.json()["session_id"], sid)
        self.assertEqual(len(histories_run2), 1)
        self.assertEqual(len(histories_run2[0]), 2)  # Previous user + assistant turn restored!

        # Delete removes from DB as well
        self.assertTrue(client2.delete(f"/sessions/{sid}", headers=p1).json()["deleted"])
        self.assertEqual(client2.get(f"/sessions/{sid}/messages", headers=p1).status_code, 404)

    def test_chat_stream_emits_sse_and_saves_messages_to_db(self) -> None:
        db = _sample_supabase()
        client = self._build_client(fake_db=db)
        headers = {"X-Dev-User-Id": "owner-1", "X-Dev-Role": "doctor", "X-Dev-Clinic-Id": "1"}

        with client.stream(
            "POST",
            "/chat/stream",
            json={"message": "ملخص العيادة اليوم"},
            headers=headers,
        ) as resp:
            self.assertEqual(resp.status_code, 200)
            self.assertIn("text/event-stream", resp.headers["content-type"])
            raw_body = "".join(resp.iter_text())

        self.assertIn("event: session", raw_body)
        self.assertIn("event: delta", raw_body)
        self.assertIn('"text": "Hello "', raw_body)
        self.assertIn('"text": "doctor: "', raw_body)
        self.assertIn('"text": "ملخص العيادة اليوم"', raw_body)
        self.assertIn("event: done", raw_body)
        self.assertIn('"reply": "Hello doctor: ملخص العيادة اليوم"', raw_body)

        # Verify streamed conversation was saved in the DB!
        sessions = client.get("/sessions", headers=headers).json()["sessions"]
        self.assertEqual(len(sessions), 1)
        self.assertEqual(sessions[0]["message_count"], 2)
        self.assertEqual(sessions[0]["clinic_id"], 1)

    def test_sqlite_fallback_persists_conversations_when_supabase_tables_missing(self) -> None:
        class MissingTableSupabase:
            def table(self, name: str):
                raise RuntimeError("PGRST205: Could not find the table 'public.agent_conversations'")

        with tempfile.TemporaryDirectory() as tmpdir:
            settings = Settings(
                gemini_api_key="dummy-key",
                gemini_model=DEFAULT_GEMINI_MODEL,
                supabase_url="https://example.supabase.co",
                supabase_key="dummy-key",
            )
            repo = ConversationRepository(
                settings,
                supabase_client=MissingTableSupabase(),
                sqlite_path=Path(tmpdir) / "conv.db",
            )
            user = UserContext(user_id="patient-1", role="patient")
            sid = repo.ensure_conversation(user)
            self.assertEqual(repo.storage_backend, "sqlite_fallback")
            repo.append_message(user, sid, "user", "مرحبا")
            repo.append_message(user, sid, "assistant", "أهلاً بك!", tool_calls=[{"name": "list_clinics"}])

            convs = repo.list_conversations(user, role="patient")
            self.assertEqual(len(convs), 1)
            self.assertEqual(convs[0]["title"], "مرحبا")
            self.assertEqual(convs[0]["message_count"], 2)

            msgs = repo.get_messages(user, sid)
            self.assertIsNotNone(msgs)
            self.assertEqual(len(msgs), 2)
            self.assertEqual(msgs[1]["tool_calls"], [{"name": "list_clinics"}])
            self.assertTrue(repo.delete_conversation(user, sid))
            self.assertIsNone(repo.get_messages(user, sid))

    def test_privileged_supabase_key_preserves_server_postgrest_auth(self) -> None:
        from unittest.mock import patch
        from agent.db.supabase_client import (
            get_supabase_client,
            is_privileged_supabase_key,
        )

        self.assertTrue(is_privileged_supabase_key("sb_secret_abc123"))
        self.assertFalse(is_privileged_supabase_key("sb_publishable_abc123"))

        fake_client = MagicMock()
        secret_settings = Settings(
            gemini_api_key="dummy",
            supabase_url="https://example.supabase.co",
            supabase_key="sb_secret_abc123",
        )
        with patch("agent.db.supabase_client.create_client", return_value=fake_client):
            get_supabase_client(secret_settings, access_token="user-jwt")
        fake_client.postgrest.auth.assert_not_called()

        pub_settings = Settings(
            gemini_api_key="dummy",
            supabase_url="https://example.supabase.co",
            supabase_key="sb_publishable_abc123",
        )
        with patch("agent.db.supabase_client.create_client", return_value=fake_client):
            get_supabase_client(pub_settings, access_token="user-jwt")
        fake_client.postgrest.auth.assert_called_once_with("user-jwt")

    def test_verify_supabase_token_ignores_user_metadata_clinic_and_role_spoofing(self) -> None:
        from unittest.mock import patch
        from fastapi import HTTPException
        from agent.auth import verify_supabase_token

        db = _sample_supabase()
        settings = Settings(
            gemini_api_key="dummy",
            supabase_url="https://example.supabase.co",
            supabase_key="sb_secret_abc123",
        )
        spoofed_claims = {
            "id": "owner-1",
            "user_metadata": {"role": "doctor", "clinic_id": 2},
            "app_metadata": {},
        }
        with (
            patch("agent.auth.verify_supabase_access_token", return_value=spoofed_claims),
            patch("agent.auth.get_supabase_client", return_value=db),
        ):
            ctx = verify_supabase_token("valid-jwt", settings)
        # Must resolve clinic 1 from clinics.owner_id, NOT spoofed user_metadata.clinic_id=2
        self.assertEqual(ctx.clinic_id, 1)
        self.assertEqual(ctx.role, "clinic")

        # Patient trying to spoof clinic role via user_metadata stays patient
        patient_spoof = {
            "id": "patient-1",
            "user_metadata": {"role": "clinic", "clinic_id": 1},
            "app_metadata": {},
        }
        with (
            patch("agent.auth.verify_supabase_access_token", return_value=patient_spoof),
            patch("agent.auth.get_supabase_client", return_value=db),
        ):
            p_ctx = verify_supabase_token("valid-jwt", settings, requested_role="doctor")
        self.assertEqual(p_ctx.role, "patient")
        self.assertIsNone(p_ctx.clinic_id)

        # DB failure during profile/clinic lookup must fail closed (503), never fall back to user_metadata
        class BrokenDb:
            def table(self, name: str):
                raise RuntimeError("transient connection reset")

        with (
            patch("agent.auth.verify_supabase_access_token", return_value=patient_spoof),
            patch("agent.auth.get_supabase_client", return_value=BrokenDb()),
        ):
            with self.assertRaises(HTTPException) as ctx_err:
                verify_supabase_token("valid-jwt", settings)
            self.assertEqual(ctx_err.exception.status_code, 503)

    def test_conversation_store_invalid_uuid_and_transient_error_do_not_latch_sqlite(self) -> None:
        db = _sample_supabase()
        settings = Settings(
            gemini_api_key="dummy-key",
            gemini_model=DEFAULT_GEMINI_MODEL,
            supabase_url="https://example.supabase.co",
            supabase_key="dummy-key",
        )
        with tempfile.TemporaryDirectory() as tmpdir:
            repo = ConversationRepository(
                settings,
                supabase_client=db,
                sqlite_path=Path(tmpdir) / "conv.db",
            )
            user = UserContext(user_id="patient-1", role="patient")
            self.assertIsNone(repo.get_messages(user, "not-a-uuid"))
            self.assertFalse(repo.delete_conversation(user, "not-a-uuid"))
            self.assertEqual(repo.storage_backend, "supabase")

            class TransientErrorSupabase:
                def table(self, name: str):
                    raise RuntimeError("connection timeout")

            err_repo = ConversationRepository(
                settings,
                supabase_client=TransientErrorSupabase(),
                sqlite_path=Path(tmpdir) / "conv2.db",
            )
            with self.assertRaises(RuntimeError):
                err_repo.list_conversations(user)
            self.assertEqual(err_repo.storage_backend, "supabase")

    def test_normalize_period_id_rejects_false_substring_matches(self) -> None:
        from agent.tools.common import normalize_period_id

        self.assertEqual(normalize_period_id("am"), "morning")
        self.assertEqual(normalize_period_id("الفترة الصباحية"), "morning")
        self.assertEqual(normalize_period_id("night"), "night")
        with self.assertRaises(ValueError):
            normalize_period_id("ramadan")
        with self.assertRaises(ValueError):
            normalize_period_id("exam")

    def test_financial_summary_validates_dates_and_blocks_nurse(self) -> None:
        from unittest.mock import patch

        db = _sample_supabase()
        settings = Settings(
            gemini_api_key="dummy-key",
            gemini_model=DEFAULT_GEMINI_MODEL,
            supabase_url="https://example.supabase.co",
            supabase_key="dummy-key",
            allow_dev_auth_headers=True,
        )
        with tempfile.TemporaryDirectory() as tmpdir:
            repo = ConversationRepository(
                settings,
                supabase_client=db,
                sqlite_path=Path(tmpdir) / "conv.db",
            )
            app = create_app(
                settings=settings,
                conversation_repository=repo,
                agent_factory=lambda user, history: MagicMock(),
            )
            client = TestClient(app)

            nurse_resp = client.get(
                "/financial-summary",
                headers={
                    "X-Dev-User-Id": "nurse-1",
                    "X-Dev-Role": "nurse",
                    "X-Dev-Clinic-Id": "1",
                },
            )
            self.assertEqual(nurse_resp.status_code, 403)

            clinic_headers = {
                "X-Dev-User-Id": "owner-1",
                "X-Dev-Role": "clinic",
                "X-Dev-Clinic-Id": "1",
            }
            bad_fmt = client.get(
                "/financial-summary?date_from=not-a-date&date_to=2026-12-20",
                headers=clinic_headers,
            )
            self.assertEqual(bad_fmt.status_code, 400)

            inverted = client.get(
                "/financial-summary?date_from=2026-12-20&date_to=2026-12-10",
                headers=clinic_headers,
            )
            self.assertEqual(inverted.status_code, 400)

            today = _today_iso()
            with patch("agent.tools.common.get_supabase_client", return_value=db):
                ok_resp = client.get(
                    f"/financial-summary?date_from={today}&date_to={today}",
                    headers=clinic_headers,
                )
            self.assertEqual(ok_resp.status_code, 200)
            payload = ok_resp.json()
            self.assertTrue(payload["ok"])
            self.assertEqual(payload["totals"]["total_income"], 350.0)


if __name__ == "__main__":
    unittest.main()
