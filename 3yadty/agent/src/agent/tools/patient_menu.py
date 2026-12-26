"""Explicit patient navigation. Choices are resolved only against this chat's latest menu."""
import re
from datetime import date, timedelta
from time import monotonic
from agent.tools.booking_flow import slots, window_label, rpc_row, PATIENT_FIELDS, day_label
from agent.tools.common import utc_today_iso

STATUS = {
    "pending": "الحجز مسجّل، لم تؤكده العيادة بعد",
    "confirmed": "أكدت العيادة الحجز",
    "checked_in": "تم تسجيل الحضور",
    "in_progress": "داخل الكشف",
    "completed": "اكتمل الكشف",
    "cancelled": "ملغي",
    "skipped": "تم تجاوز الدور، راجع الاستقبال",
    "no_show": "لم يحضر",
}


def normalize(message):
    text = message.strip().lower().translate(str.maketrans("أإآى٠١٢٣٤٥٦٧٨٩", "اااي0123456789"))
    return " ".join(re.sub(r"[\u064b-\u065fـ؟?!،.]", "", text).split())


DAY_NAMES = (
    ("الاتنين", "الاثنين", "اتنين", "اثنين", "monday"),
    ("الثلاثاء", "الثلاثا", "التلات", "التلاتاء", "التلاتا", "تلات", "tuesday"),
    ("الاربعاء", "الاربع", "الاربعا", "اربعاء", "wednesday"),
    ("الخميس", "خميس", "thursday"),
    ("الجمعة", "الجمعه", "جمعة", "جمعه", "friday"),
    ("السبت", "سبت", "saturday"),
    ("الاحد", "احد", "sunday"),
)


def requested_day(text):
    today = date.fromisoformat(utc_today_iso())
    words = set(re.findall(r"[a-zء-ي]+", text))
    targets = {today + timedelta(days=(i - today.weekday()) % 7)
               for i, names in enumerate(DAY_NAMES) if words.intersection(names)}
    for match in re.finditer(r"\b(\d{1,4})[-/](\d{1,2})[-/](\d{1,4})\b", text):
        a, m, b = map(int, match.groups())
        targets.add(date(a, m, b) if a >= 1000 else date(b, m, a))
    if re.search(r"\bبعد (?:بكره|بكرة|غدا)\b", text):
        targets.add(today + timedelta(days=2))
    elif words.intersection(("بكره", "بكرة", "غدا", "tomorrow")):
        targets.add(today + timedelta(days=1))
    elif words.intersection(("النهارده", "النهاردة", "today")):
        targets.add(today)
    if len(targets) > 1:
        raise ValueError("Conflicting dates")
    return targets.pop().isoformat() if targets else None


def can_cancel(row):
    return (not row.get("started_at") and not row.get("checked_in_at")
            and (row["status"] in ("pending", "confirmed")
                 or (row["status"] == "skipped" and row.get("skip_reason") == "absent")))


class PatientMenu:
    def __init__(self, ctx):
        self.ctx = ctx
        self.flow = ctx.flow
        self.options = {}
        self.expires = 0
        self.clinic_id = None

    def show(self, title, options):
        self.options = {}
        self.expires = monotonic() + 300
        lines = [title]
        for i, (label, choice) in enumerate(options, 1):
            self.options[str(i)] = choice
            lines.append(f"{i}. {label}")
        if options:
            lines.append("اكتب رقم الاختيار أو اضغط عليه.")
        self.flow.actions = {f"اختيار {i}": f"اختيار {i}" for i in list(self.options)[:16]}
        return "\n\n".join(lines)

    def clinics(self, day=None):
        rows = self.ctx.booking_db().table("clinics").select("id,name,doctor_name,specialty").execute().data
        self.clinic_id = None
        title = f"اختر العيادة لعرض فترات {day_label(day)}" if day else "اختر العيادة لعرض الفترات المتاحة:"
        return self.show(title if rows else "لا توجد عيادات.",
            [(f"{r['doctor_name']} • {r['name']} • {r['specialty']}", ("clinic", r["id"], day)) for r in rows])

    def periods(self, cid, day=None):
        self.clinic_id = cid
        available = slots(self.ctx.booking_db(), cid)
        if day:
            available = [w for w in available if w["visit_date"] == day]
            if not available:
                return self.show(f"لا توجد فترة متاحة لك يوم {day_label(day)} ضمن أسبوع الحجز. لم يتم حجز يوم آخر.", [])
        available.sort(key=lambda w: (w["visit_date"], w["window_id"]))
        return self.show("اختر فترة بتوقيت القاهرة:" if available else "لا توجد فترات متاحة لك في هذه العيادة خلال الأسبوع الحالي.",
            [(f"{w['day_label']} • {w['label']}", ("book", cid, w["visit_date"], w["window_id"]))
             for w in available])

    def appointments(self, intent):
        db = self.ctx.booking_db()
        rows = (db.table("appointments")
                .select(PATIENT_FIELDS)
                .eq("patient_profile_id", self.ctx.user.user_id).execute().data)
        if not rows:
            return "لا توجد حجوزات مسجلة على حسابك."
        clinics = {r["id"]: r for r in db.table("clinics").select("id,name,doctor_name").execute().data}
        today = utc_today_iso()
        active = [r for r in rows if r["appointment_date"] >= today and r["status"] not in ("cancelled","completed","no_show")]
        active.sort(key=lambda r: (r["appointment_date"], r["period_id"]))
        if intent == "cancel":
            eligible = [r for r in active if can_cancel(r)]
            if not eligible:
                return "لا يوجد حجز متاح للإلغاء قبل تسجيل الحضور."
            if len(eligible) == 1:
                return self.select(("cancel", eligible[0]["reference"]))
            active = eligible
        if intent == "queue":
            if not active:
                return "لا يوجد حجز قادم لمتابعته."
            if len(active) == 1:
                return self.select(("queue", active[0]["reference"]))
        def describe(r):
            clinic = clinics.get(r["clinic_id"], {})
            return (f"{clinic.get('doctor_name', '')} • {clinic.get('name', '')}\n"
                    f"{day_label(r['appointment_date'])} • {window_label(r['period_id'])}\n"
                    f"{STATUS.get(r['status'], r['status'])} • رقم الدور {r['queue_number']}\n"
                    f"المرجع: {r['reference']}")
        title = {"cancel":"اختر الحجز المطلوب إلغاؤه", "queue":"اختر الحجز لمتابعة الدور",
                 "list":"حجوزاتك الحالية" if active else "لا توجد حجوزات قادمة"}[intent]
        reply = self.show(title, [(describe(r), ("cancel" if intent == "cancel" else "queue", r["reference"])) for r in active])
        if intent == "list":
            past = sorted((r for r in rows if r not in active), key=lambda r: r["appointment_date"], reverse=True)
            if past:
                reply += "\n\nآخر الحجوزات السابقة والملغاة\n" + "\n\n".join(map(describe, past[:5]))
        return reply

    def select(self, choice):
        action, *args = choice
        if action == "clinic":
            return self.periods(*args)
        if action == "book":
            self.flow.book(self.ctx, *args, "")
            return self.flow.reply
        if action == "cancel":
            self.flow.cancel(self.ctx, args[0], "")
            return self.flow.reply
        state = rpc_row(self.ctx.booking_db(), "booking_queue_info", {"p_reference": args[0]})
        reply = f"{STATUS.get(state['status'], state['status'])}\nرقم دورك {state['queue_number']} • المرجع: {args[0]}"
        if state["status"] in ("confirmed", "pending", "checked_in"):
            wait = state.get("waiting_minutes")
            minutes = f"حوالي {wait} دقيقة" if wait is not None and wait >= 0 else "غير متاح"
            reply += f"\nداخل الكشف: {state.get('current') or '—'} • قبلك: {state['ahead']}\nالانتظار: {minutes}"
        return reply

    def handle(self, message):
        text = normalize(message)
        intent = None
        if re.search(r"(?:^| )(?:الغي|الغي[هة]|الغيها|تلغي|تلغي[هة]|تلغيها|الغاء|كنسل|كنسله|الغيلي|الغلي)(?: |$)", text) and re.search(r"(?:احجز|تحجز|بدلها|بدله|بعدها|بعده|مكانه|مكانها)", text):
            intent = "change"
        elif re.fullmatch(r"(?:(?:طيب|طب|جرب|عايز|ممكن|انا|عاوز|لو سمحت|بص|تجرب|انك|دلوقتي) )*(?:الغي|الغي[هة]|الغيها|تلغي|تلغي[هة]|تلغيها|الغاء|الغ|كنسل|كنسله|الغيلي|الغلي)(?: (?:لي|حجز|الحجز|حجزي|الموعد|ميعادي|ده|دا|دة|بتاعي|دلوقتي|بس|بقا|بقي|لو سمحت))*", text):
            intent = "cancel"
        elif text in ("متلغاش", "متلغيش", "متلغاش ليه", "ماتلغاش ليه", "متلغاش بردو", "متلغاش برضو", "متلغيش الحجز لسه", "ما اتلغاش", "ماتلغاش", "ملغاش", "ملغيتش", "ملغاش الحجز", "الحجز متلغاش", "الحجز اتلغي", "اتلغي", "مش اتلغي"):
            intent = "list"
        elif text in ("حجز جديد","احجز","عايز احجز","احجزلي","احجز لي","احجز موعد","عايز احجز موعد"):
            intent = "new"
        elif re.fullmatch(r"(?:(?:عايز|ممكن|لو سمحت|انا|عاوز|اشوف|اعرض|عرض|شوف|هات|وريني|اعرف|لي|عندي|ايه|كل|تابع|متابعه|متابعة|اي) )*(?:حجوزاتي|مواعيدي|حجزي|حجوزات|حاله الحجز|حالة الحجز|حجز)(?: (?:ايه|الحاليه|الحالية|القادمه|القادمة|اتسجل|اتحجز|اتأكد|فين|عندي|ولا لا))*", text):
            intent = "list"
        elif text in ("متابعة الدور","متابعه الدور","دوري","دوري كام","تابع دوري","الدور","فاضل كام علي دوري","دوري فين"):
            intent = "queue"
        elif ("تاكيد النظام" in text or re.search(r"(?:الحجز|حجزي) (?:اتأكد|اتاكد|اتسجل|تم|مؤكد|معلق|اتحجز)", text)):
            intent = "list"
        number = re.fullmatch(r"(?:اختيار )?(\d+)", text)
        try:
            if not intent and not number and not re.search(r"الغاء|الغي|كنسل|حجزي|حجوزاتي|دوري", text):
                try:
                    day = requested_day(text)
                except ValueError:
                    self.options = {}
                    self.flow.pending = None
                    return "اليوم والتاريخ غير متطابقين أو فيه أكتر من موعد. اكتب يوم واحد أو تاريخ صحيح."
                if day or re.search(r"فترات|فتره بعد|فترة بعد|مواعيد متاح|مواعيد تاني", text):
                    self.options = {}
                    self.flow.pending = None
                    if self.clinic_id is None or re.search(r"عيادة|عياده|دكتور|دكتورة|دكتوره", text):
                        return self.clinics(day)
                    return self.periods(self.clinic_id, day)
            if intent:
                self.options = {}
                self.flow.pending = None
                if intent == "change":
                    return ("تغيير الموعد مش متاح مباشرة. مفيش حجز اتلغى أو اتعمل بالطلب ده. "
                            "راجع الفترات المتاحة من «حجز جديد» قبل ما تقرر تلغي حجزك. الإلغاء والحجز كل واحد محتاج تأكيد منفصل.\n\n"
                            + self.appointments("list"))
                return self.clinics() if intent == "new" else self.appointments(intent)
            if number and (self.options or text.startswith("اختيار ")):
                choice = self.options.get(number[1])
                if not choice or monotonic() > self.expires:
                    return "الاختيار غير متاح. افتح القائمة من جديد."
                self.options = {}
                return self.select(choice)
            if text in ("تراجع","رجوع"):
                self.options = {}
                return "تم الرجوع دون تغيير أي حجز."
        except Exception:
            return "تعذر قراءة بيانات حجزك الآن. تأكد من تسجيل الدخول ثم افتح حجوزاتي."
        return None
