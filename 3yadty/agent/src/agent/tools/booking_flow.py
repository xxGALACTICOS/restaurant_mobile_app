"""Conversation-local booking proposals. Only BasicAgent receives raw user confirmation."""
from __future__ import annotations

from datetime import date, datetime
from secrets import randbelow
from time import monotonic
from typing import Any

from agent.tools.common import find_appointment_by_id_or_ref


WEEKDAYS = ("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")


def day_label(iso: str) -> str:
    day = date.fromisoformat(iso)
    return f"{WEEKDAYS[day.weekday()]} {iso}"


def window_label(window: str) -> str:
    def show(value: str) -> str:
        t = datetime.strptime(value, "%H:%M")
        return f"{t.hour % 12 or 12}:{t.minute:02d} {'ص' if t.hour < 12 else 'م'}"
    if "-" not in window:
        return window
    start, end = window.split("-", 1)
    return f"{show(start)} – {show(end)}"


def slots(db: Any, clinic_id: int) -> list[dict]:
    data = db.rpc("patient_booking_slots_v2", {"p_clinic_id": clinic_id}).execute().data
    if not isinstance(data, list):
        raise ValueError("Missing availability")
    return [dict(row, day_label=day_label(row["visit_date"]), label=window_label(row["window_id"])) for row in data]


def rpc_row(db: Any, name: str, args: dict) -> dict:
    result = db.rpc(name, args).execute().data
    if isinstance(result, list) and len(result) == 1:
        result = result[0]
    if not isinstance(result, dict):
        raise ValueError("Missing booking result")
    return result


def alternatives(rows: list[dict]) -> str:
    options = "، ".join(f"{s['day_label']} {s['label']}" for s in rows[:3])
    return "المتاح: " + options if options else "لا توجد فترات متاحة في الأسبوع الحالي."


PATIENT_FIELDS = "reference,clinic_id,appointment_date,period_id,status,queue_number,skip_reason,checked_in_at,started_at"


def cancellation_target(ctx, db, ident):
    if ctx.user.role != "patient":
        return find_appointment_by_id_or_ref(db, ident, clinic_id=ctx.resolve_clinic_id())
    rows = (db.table("appointments").select(PATIENT_FIELDS)
            .eq("patient_profile_id", ctx.user.user_id)
            .eq("reference", ident.strip()).limit(1).execute().data)
    return rows[0] if rows else None


class BookingFlow:
    def __init__(self):
        self.pending = None
        self.reply = None
        self.actions = {}
        self.menu = None

    def confirmation_actions(self):
        if self.pending:
            _, action, _, code, _ = self.pending
            self.actions = {"تأكيد الإلغاء" if action == "cancel" else "تأكيد الحجز": f"تأكيد {code}",
                            "تراجع": "تراجع"}

    def reject(self, text):
        self.pending = None
        self.actions = {}
        self.reply = text
        return {"ok": False, "error": text}

    def propose(self, ctx, action, details, params):
        code = str(1000 + randbelow(9000))
        self.pending = (ctx, action, params, code, monotonic() + 300)
        if self.menu:
            self.menu.options = {}
        self.confirmation_actions()
        self.reply = f"{details}\nللتنفيذ خلال ٥ دقائق اكتب «تأكيد {code}». للتراجع اكتب «تراجع»."
        return {"ok": True, "requires_confirmation": True, "summary": details}

    def book(self, ctx, cid, day, window, notes):
        db = ctx.booking_db()
        available = slots(db, cid)
        selected = next((r for r in available if r["visit_date"] == day and r["window_id"] == window), None)
        if not selected:
            return self.reject("الفترة غير متاحة. " + alternatives(available))
        clinic = db.table("clinics").select("name,doctor_name,price").eq("id", cid).limit(1).execute().data[0]
        name = db.table("profiles").select("full_name").eq("id", ctx.user.user_id).limit(1).execute().data[0]["full_name"]
        if len(notes) > 1000 or not 3 <= len(name.strip()) <= 150:
            return self.reject("راجع اسمك في الملف الشخصي وطول الملاحظات.")
        summary = (f"طلب حجز باسم {name} لدى {clinic['doctor_name']} • {clinic['name']}\n"
                   f"{day_label(day)} • {selected['label']} • {clinic['price']} ج.م\n"
                   f"الدور المتوقع {selected['next_number']} • الانتظار التقريبي {selected['wait_minutes']} دقيقة")
        if notes:
            summary += "\nملاحظات: " + notes
        return self.propose(ctx, "book", summary, dict(p_clinic_id=cid, p_date=day,
            p_window=window, p_name=name, p_notes=notes, p_price=clinic["price"]))

    def cancel(self, ctx, ident, reason):
        db = ctx.booking_db()
        patient = ctx.user.role == "patient"
        try:
            row = cancellation_target(ctx, db, ident)
        except Exception:
            return self.reject("تعذر التحقق من الحجز. افتح حجوزاتي وحاول مرة أخرى.")
        if not row and patient and self.menu:
            self.pending = None
            self.reply = "لم أجد الحجز بهذا المرجع. اختر إلغاء حجز من القائمة.\n" + self.menu.appointments("list")
            return {"ok": False, "error": self.reply}
        if not row:
            return self.reject("راجع مرجع الحجز.")
        status, skip = row["status"], row.get("skip_reason")
        present = bool(row.get("checked_in_at"))
        absent = status in ("pending", "confirmed") or (status == "skipped" and skip == "absent")
        waiting = status == "checked_in" or (status == "skipped" and skip == "manual")
        if row.get("started_at") or not ((absent and not present) or (waiting and present and not patient)):
            return self.reject("حالة الحجز لا تسمح بالإلغاء.")
        if len(reason) > 300 or (not patient and not reason):
            return self.reject("اكتب سبب الإلغاء في حدود ٣٠٠ حرف. السبب يظهر للطرف الآخر.")
        clinic = db.table("clinics").select("name,doctor_name").eq("id", row["clinic_id"]).limit(1).execute().data[0]
        summary = (f"طلب إلغاء لدى {clinic['doctor_name']} • {clinic['name']}\n"
                   f"{day_label(row['appointment_date'])} • {window_label(row['period_id'])}\nالمرجع: {row['reference']}")
        if reason:
            summary += "\nالسبب الظاهر للطرف الآخر: " + reason
        return self.propose(ctx, "cancel", summary, dict(p_reference=row["reference"], p_reason=reason,
            snapshot=(row["clinic_id"], row["appointment_date"], row["period_id"])))

    def receive(self, message: str):
        """Called before Gemini, never registered as a model tool."""
        self.reply = None
        from agent.tools.patient_menu import normalize
        import re
        self.actions = {}
        text = normalize(message)
        pending = self.pending
        if pending and text in ("تراجع", "رجوع", "لا"):
            self.pending = None
            return "تم التراجع عن الطلب دون تغيير الحجز."
        match = re.fullmatch(r"(?:تاكيد(?: الحجز| الالغاء)?|اكد)(?:\s*[:#-]?\s*(\d{4}))?", text)
        if pending and monotonic() > pending[4]:
            pending = self.pending = None
        if not match:
            direct = self.menu.handle(message) if self.menu else None
            if direct is not None:
                return direct
            if pending and (text in ("نعم", "ايوه", "اه", "تمام", "اوك", "موافق", "اكد الحجز", "اكد الالغاء")
                            or text.isdigit() or "تاكيد النظام" in text):
                self.confirmation_actions()
                return f"لم يتم التنفيذ بعد. اضغط على زر التأكيد أو اكتب «تأكيد {pending[3]}»."
            if pending:
                self.confirmation_actions()
            return None
        if not pending:
            return "التأكيد غير صالح أو انتهت صلاحيته. راجع حجوزاتك أو اطلب عرضًا جديدًا."
        ctx, action, params, _, _ = pending
        if match[1] != pending[3] or ("الالغاء" in text and action != "cancel") or ("الحجز" in text and action != "book"):
            self.confirmation_actions()
            return "لم يتم التنفيذ. راجع العرض واضغط زر التأكيد الصحيح."
        self.pending = None
        params = params.copy()
        try:
            db = ctx.booking_db()
            if action == "cancel":
                ident = params["p_reference"]
                row = cancellation_target(ctx, db, ident)
                if not row or (row["clinic_id"], row["appointment_date"], row["period_id"]) != params.pop("snapshot"):
                    return "تغيّر الموعد. راجع الحجز واطلب الإلغاء من جديد."
                result = rpc_row(db, "cancel_booking_v1", params)
                if result.get("status") == "cancelled" and result.get("reference") == ident:
                    return f"تم إلغاء الحجز. المرجع: {ident}"
            else:
                result = rpc_row(db, "book_quoted_window_v1", params)
                if result.get("reference") and result.get("queue_number") and result.get("status") in ("pending", "confirmed"):
                    status = "أكدت العيادة الحجز." if result["status"] == "confirmed" else "الحجز مسجّل ولم تؤكده العيادة بعد."
                    return (f"تم الحجز. {day_label(params['p_date'])} • {window_label(params['p_window'])}\n"
                            f"{status} رقم الدور {result['queue_number']}\nالمرجع: {result['reference']}")
        except Exception as exc:
            if "Quote changed" in str(exc):
                return "تغيّر السعر. اطلب عرضًا جديدًا قبل التأكيد."
            if action == "book" and any(t in str(exc) for t in ("Window unavailable", "Existing booking")):
                try:
                    return "لم يعد الحجز متاحًا. " + alternatives(slots(db, params["p_clinic_id"]))
                except Exception:
                    return "تعذر قراءة البدائل. راجع حجوزاتك."
            if "Cancellation not permitted" in str(exc):
                return "حالة الحجز لم تعد تسمح بالإلغاء."
        return "تعذر تأكيد النتيجة. راجع حجوزاتك."
