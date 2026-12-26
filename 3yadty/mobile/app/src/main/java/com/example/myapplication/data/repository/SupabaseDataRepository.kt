package com.example.myapplication.data.repository

import com.example.myapplication.data.remote.SupabaseRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.reflect.TypeToken
import retrofit2.Response

/** PostgREST access for the current schema. The signed-in JWT and RLS authorize every request. */
object SupabaseDataRepository {
    private val api get() = SupabaseRuntime.api
    private fun eq(value: String) = "eq." + value

    private fun <T> requireSuccess(response: Response<T>, operation: String): T {
        if (!response.isSuccessful) {
            val body = response.errorBody()?.string().orEmpty()
            val message = when {
                body.contains("row-level security", true) || body.contains("42501", true) ->
                    "Supabase رفض العملية بسبب سياسة RLS الحالية. لم يتم تجاوز الصلاحيات."
                response.code() == 401 -> "انتهت الجلسة أو بيانات الدخول غير صالحة. سجّل الدخول مرة أخرى."
                response.code() == 403 -> "Supabase رفض العملية بسبب صلاحيات الحساب أو الجدول."
                response.code() == 404 -> "الجدول أو المورد المطلوب غير موجود."
                response.code() == 409 -> "تعارض في البيانات؛ قد يكون السجل موجوداً بالفعل."
                response.code() == 422 -> "البيانات المرسلة لا تطابق قيود قاعدة البيانات."
                else -> "فشلت العملية (" + operation + ") برمز " + response.code() + ": " + body.take(220)
            }
            throw SupabaseDataException(response.code(), message)
        }
        @Suppress("UNCHECKED_CAST")
        return response.body() as T
    }

    suspend fun clinics(): List<Map<String, Any?>> = withContext(Dispatchers.IO) {
        SupabaseRuntime.refreshSessionIfNeeded()
        requireSuccess(api.selectRows("clinics", mapOf(
            "select" to "id,owner_id,name,doctor_name,specialty,phone,address,area,price,latitude,longitude,image_path,created_at",
            "order" to "name.asc"
        )), "قراءة العيادات").orEmpty()
    }

    suspend fun currentClinicId(): Long = withContext(Dispatchers.IO) {
        val ownerId = SupabaseRuntime.store.userId() ?: throw IllegalStateException("سجّل الدخول بحساب العيادة أولاً.")
        val row = select("clinics", mapOf("owner_id" to eq(ownerId), "select" to "id", "limit" to "1")).firstOrNull()
            ?: throw IllegalStateException("لا توجد عيادة مرتبطة بهذا الحساب.")
        (row["id"] as? Number)?.toLong() ?: row["id"]?.toString()?.toLongOrNull()
            ?: throw IllegalStateException("معرّف العيادة غير صالح.")
    }

    suspend fun clinic(clinicId: Long): Map<String, Any?>? = withContext(Dispatchers.IO) {
        SupabaseRuntime.refreshSessionIfNeeded()
        requireSuccess(api.selectRows("clinics", mapOf("id" to eq(clinicId.toString()), "select" to "*", "limit" to "1")), "قراءة العيادة").orEmpty().firstOrNull()
    }

    suspend fun profile(userId: String): Map<String, Any?>? = withContext(Dispatchers.IO) {
        SupabaseRuntime.refreshSessionIfNeeded()
        requireSuccess(api.selectRows("profiles", mapOf("id" to eq(userId), "select" to "id,role,full_name,phone,avatar_path,created_at", "limit" to "1")), "قراءة الملف الشخصي").orEmpty().firstOrNull()
    }

    suspend fun updateProfile(userId: String, fullName: String, phone: String) =
        update("profiles", mapOf("id" to eq(userId)), mapOf("full_name" to fullName.trim(), "phone" to phone.trim()))

    suspend fun appointmentsForPatient(userId: String): List<Map<String, Any?>> = select(
        "appointments", mapOf("patient_profile_id" to eq(userId), "select" to "*", "order" to "appointment_date.desc,created_at.desc")
    )

    suspend fun appointmentsForClinic(clinicId: Long): List<Map<String, Any?>> = select(
        "appointments", mapOf("clinic_id" to eq(clinicId.toString()), "select" to "*", "order" to "appointment_date.asc,queue_number.asc")
    )

    suspend fun createAppointment(values: Map<String, Any?>) = insert("appointments", values)

    private suspend fun rpc(function: String, parameters: Map<String, Any?>): JsonElement? =
        withContext(Dispatchers.IO) {
            SupabaseRuntime.refreshSessionIfNeeded()
            val response = api.callRpc(function, parameters)
            if (!response.isSuccessful) {
                val body = response.errorBody()?.string().orEmpty()
                val message = when {
                    body.contains("Cancellation reason required") -> "اكتب سبب الإلغاء."
                    body.contains("Cancellation reason too long") -> "سبب الإلغاء لا يتجاوز ٣٠٠ حرف."
                    body.contains("Cancellation not permitted") -> "حالة الحجز لم تعد تسمح بالإلغاء."
                    body.contains("Queue paused") -> "العيادة مغلقة أو خارج فترة العمل."
                    body.contains("Window still open") -> "الفترة لم تنته بعد."
                    body.contains("Consultation in progress") -> "يوجد كشف جارٍ بالفعل."
                    body.contains("Invalid status transition") || body.contains("Not next in queue") ->
                        "تغيّر الدور أو حالة الحجز. راجع القائمة المحدّثة."
                    body.contains("Check patient selection", true) -> "راجع بيانات المريض واختياره قبل حفظ الموعد."
                    body.contains("Visit cannot be edited", true) -> "يمكن تعديل الحجوزات المعلقة أو المؤكدة فقط."
                    body.contains("Invalid schedule", true) -> "راجع أوقات العمل والاستراحة وحدود الحجز."
                    body.contains("Window unavailable", true) ->
                        "الفترة لم تعد متاحة. حدّث المواعيد واختر فترة جديدة."
                    body.contains("Existing booking", true) ->
                        "لديك حجز قائم يمنع إنشاء حجز آخر. راجع شاشة حجوزاتي قبل محاولة حجز موعد جديد."
                    body.contains("row-level security", true) || body.contains("42501", true) ->
                        "لا تسمح صلاحيات الحساب بتنفيذ العملية. راجع مسؤول التطبيق."
                    response.code() == 401 -> "انتهت جلسة الدخول. سجّل الدخول مرة أخرى."
                    response.code() == 403 -> "هذا الحساب غير مسموح له بتنفيذ العملية."
                    response.code() == 409 -> "يوجد تعارض مع بيانات حجز موجود بالفعل. راجع حجوزاتك."
                    response.code() == 400 -> "تعذر تنفيذ الطلب بسبب بيانات غير مقبولة أو تعارض مع حجز قائم. راجع البيانات وحجوزاتك."
                    else -> "تعذر إتمام العملية حالياً. حاول مرة أخرى، وإذا استمرت المشكلة تواصل مع الدعم."
                }
                throw SupabaseDataException(response.code(), message)
            }
            response.body()
        }

    private fun JsonElement?.asRow(): Map<String, Any?> {
        val row = when {
            this == null || this.isJsonNull -> null
            this.isJsonArray -> this.asJsonArray.firstOrNull()
            this.isJsonObject -> this
            else -> null
        } ?: throw SupabaseDataException(500, "Supabase RPC returned no row.")
        val type = object : TypeToken<Map<String, Any?>>() {}.type
        return Gson().fromJson(row, type)
    }

    suspend fun patientSlots(clinicId: Int): List<Map<String, Any?>> {
        val rows = rpc("patient_booking_slots_v2", mapOf("p_clinic_id" to clinicId))
        if (rows == null || !rows.isJsonArray) throw SupabaseDataException(500, "تعذر تحميل المواعيد")
        return rows.asJsonArray.map { it.asRow() }
    }

    suspend fun bookPatientWindow(request: com.example.myapplication.domain.models.BookingRequest) =
        rpc("book_patient_window_v2", mapOf(
            "p_clinic_id" to request.clinicId, "p_date" to request.date,
            "p_window" to request.periodId, "p_name" to request.patientName.trim(),
            "p_notes" to request.notes.trim()
        )).asRow()

    suspend fun createClinicBooking(
        clinicId: Long,
        date: String,
        period: String,
        patientName: String,
        notes: String,
        phone: String? = null,
        price: Double? = null
    ): Map<String, Any?> = rpc("create_clinic_booking", mapOf(
        "p_clinic_id" to clinicId,
        "p_date" to date,
        "p_period" to period,
        "p_name" to patientName.trim(),
        "p_notes" to notes.trim(),
        "p_phone" to phone,
        "p_price" to price
    )).asRow()

    suspend fun queueState(): List<QueueVisit> {
        val rows = rpc("queue_clinic_state", emptyMap())?.asJsonArray ?: error("تعذر تحميل الدور")
        return rows.map { item ->
            val row = item.asJsonObject
            fun field(key: String) = row.get(key)?.takeUnless { it.isJsonNull }?.asString.orEmpty()
            QueueVisit(field("reference"), field("patient_name"), field("queue_number"), field("period_id"),
                field("status"), field("late").toBoolean(), field("skip_reason"), field("needs_review").toBoolean(),
                field("visit_date"), field("ended").toBoolean(), field("eligible").toBoolean(), field("blocked"))
        }
    }

    suspend fun advanceQueue(expected: String?): String {
        val result = rpc("queue_next", if (expected == null) emptyMap() else mapOf("p_expected" to expected)).asRow()
        return when (result["reason"]) {
            "busy", "stale" -> "تم تحديث الدور بالفعل من جهاز آخر"
            "closed", "break" -> "الدور متوقف حاليًا"
            "nobody_present" -> "في انتظار حضور مريض في الفترة الحالية"
            "review" -> "راجع الحاضرين من الفترة السابقة"
            else -> "بدأ الكشف • عدد الغائبين الذين تم تجاوزهم: " + (result["skipped"] as? Number)?.toInt()
        }
    }

    suspend fun closeWindow(date: String, period: String): String {
        val count = rpc("queue_close_window", mapOf("p_date" to date, "p_period" to period))?.asInt
        return "تم تسجيل عدم حضور " + count + " من المرضى"
    }

    suspend fun cancelBooking(reference: String, reason: String?) {
        val result = rpc("cancel_booking_v1", mapOf("p_reference" to reference,
            "p_reason" to reason?.trim().orEmpty())).asRow()
        check(result["status"] == "cancelled" && result["reference"] == reference) {
            "تعذر تأكيد إلغاء الحجز"
        }
    }

    suspend fun changeBookingStatus(reference: String, action: String) {
        rpc("change_booking_status", mapOf("p_reference" to reference, "p_action" to action))
    }

    suspend fun saveClinicSchedule(
        hours: List<Map<String, Any?>>, closed: Boolean, limit: Int, minutes: Int,
        holidays: List<String>, confirm: Boolean
    ): Int {
        val result = rpc("save_week_v3", mapOf(
            "p_hours" to hours, "p_closed" to closed, "p_limit" to limit,
            "p_minutes" to minutes, "p_holidays" to holidays, "p_confirm" to confirm
        )).asRow()
        if (result["saved"] == true) return 0
        return (result["affected"] as? Number)?.toInt()?.takeIf { it > 0 }
            ?: throw SupabaseDataException(500, "تعذر التأكد من حفظ الجدول")
    }

    suspend fun clinicWindows(editId: String?): Map<String, List<String>> {
        val args = mutableMapOf<String, Any?>("p_clinic_id" to currentClinicId())
        if (editId != null) args["p_edit"] = editId
        val rows = rpc("booking_windows_v3", args)
        if (rows == null || !rows.isJsonArray) throw SupabaseDataException(500, "تعذر تحميل المواعيد")
        return rows.asJsonArray.groupBy({ it.asJsonObject["visit_date"].asString },
            { it.asJsonObject["window_id"].asString })
    }

    suspend fun saveClinicVisit(
        editId: String?, name: String, phone: String, date: String, window: String, price: String, notes: String,
        selectedId: String?
    ) {
        val args = mutableMapOf<String, Any?>(
            "p_date" to date, "p_window" to window, "p_name" to name,
            "p_phone" to phone, "p_price" to price.toBigDecimal(), "p_notes" to notes
        )
        if (editId != null) args["p_edit"] = editId
        if (selectedId != null) args["p_patient"] = selectedId
        rpc("save_clinic_visit_v3", args).asRow()
    }

    suspend fun submitClinicReview(reference: String, rating: Int, comment: String): Boolean {
        val result = rpc("submit_clinic_review", mapOf(
            "p_reference" to reference,
            "p_rating" to rating,
            "p_comment" to comment.trim()
        ))
        return result?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
    }

    suspend fun myReviewedBookings(): List<String> {
        val result = rpc("my_reviewed_bookings", emptyMap())
        if (result == null || !result.isJsonArray) return emptyList()
        return result.asJsonArray.mapNotNull { item ->
            if (item.isJsonPrimitive && item.asJsonPrimitive.isString) item.asString else null
        }
    }

    suspend fun bookingQueueInfo(reference: String): Map<String, Any?> =
        rpc("booking_queue_info", mapOf("p_reference" to reference)).asRow()
    suspend fun updateAppointment(id: String, values: Map<String, Any?>) = update("appointments", mapOf("id" to eq(id)), values)

    suspend fun clinicPatients(clinicId: Long): List<Map<String, Any?>> = select(
        "clinic_patients", mapOf("clinic_id" to eq(clinicId.toString()), "select" to "*", "order" to "full_name.asc")
    )

    suspend fun clinicSettings(clinicId: Long): Map<String, Any?>? = select(
        "clinic_settings", mapOf("clinic_id" to eq(clinicId.toString()), "select" to "*", "limit" to "1")
    ).firstOrNull()

    suspend fun updateClinicSettings(clinicId: Long, values: Map<String, Any?>) =
        update("clinic_settings", mapOf("clinic_id" to eq(clinicId.toString())), values)

    suspend fun workingHours(clinicId: Long): List<Map<String, Any?>> = select(
        "working_hours", mapOf("clinic_id" to eq(clinicId.toString()), "select" to "*", "order" to "weekday.asc")
    )

    suspend fun saveWorkingHours(clinicId: Long, weekday: Int, values: Map<String, Any?>) =
        update("working_hours", mapOf("clinic_id" to eq(clinicId.toString()), "weekday" to eq(weekday.toString())), values)

    suspend fun favorites(patientId: String): List<Map<String, Any?>> = select(
        "favorites", mapOf("patient_id" to eq(patientId), "select" to "patient_id,clinic_id,created_at")
    )

    suspend fun addFavorite(patientId: String, clinicId: Long) =
        insert("favorites", mapOf("patient_id" to patientId, "clinic_id" to clinicId))

    suspend fun removeFavorite(patientId: String, clinicId: Long) =
        delete("favorites", mapOf("patient_id" to eq(patientId), "clinic_id" to eq(clinicId.toString())))

    suspend fun notifications(userId: String): List<Map<String, Any?>> = select(
        "account_notifications", mapOf("recipient_id" to eq(userId), "select" to "*", "order" to "created_at.desc")
    )

    suspend fun markNotificationRead(notificationId: String) =
        update("account_notifications", mapOf("id" to eq(notificationId)), mapOf("is_read" to true))

    suspend fun transactions(clinicId: Long): List<Map<String, Any?>> = select(
        "financial_transactions", mapOf("clinic_id" to eq(clinicId.toString()), "select" to "*", "order" to "transaction_date.desc,created_at.desc")
    )

    suspend fun addTransaction(values: Map<String, Any?>) = insert("financial_transactions", values)

    suspend fun reviews(clinicId: Long): List<Map<String, Any?>> = select(
        "reviews", mapOf(
            "clinic_id" to eq(clinicId.toString()),
            // appointment_id is intentionally excluded: authenticated has no
            // column-level SELECT privilege for it in the current schema.
            "select" to "id,clinic_id,rating,comment,created_at",
            "order" to "created_at.desc"
        )
    )

    suspend fun addReview(values: Map<String, Any?>) = insert("reviews", values)

    suspend fun select(table: String, filters: Map<String, String>): List<Map<String, Any?>> =
        withContext(Dispatchers.IO) { SupabaseRuntime.refreshSessionIfNeeded(); requireSuccess(api.selectRows(table, filters), "قراءة " + table).orEmpty() }

    suspend fun insert(table: String, values: Map<String, Any?>): List<Map<String, Any?>> =
        withContext(Dispatchers.IO) {
            SupabaseRuntime.refreshSessionIfNeeded()
            val rows = requireSuccess(api.insertRows(table, listOf(values)), "إضافة " + table).orEmpty()
            if (rows.isEmpty()) throw SupabaseDataException(403, "لم يرجع Supabase السجل بعد الإضافة؛ تحقق من سياسات RLS.")
            rows
        }

    suspend fun update(table: String, filters: Map<String, String>, values: Map<String, Any?>): List<Map<String, Any?>> =
        withContext(Dispatchers.IO) {
            SupabaseRuntime.refreshSessionIfNeeded()
            val rows = requireSuccess(api.updateRows(table, filters, values), "تحديث " + table).orEmpty()
            if (rows.isEmpty()) throw SupabaseDataException(403, "لم يتم تعديل أي سجل؛ قد تمنع سياسة RLS العملية أو لا يطابق السجل شروط البحث.")
            rows
        }

    suspend fun delete(table: String, filters: Map<String, String>): List<Map<String, Any?>> =
        withContext(Dispatchers.IO) {
            SupabaseRuntime.refreshSessionIfNeeded()
            val rows = requireSuccess(api.deleteRows(table, filters), "حذف " + table).orEmpty()
            if (rows.isEmpty()) throw SupabaseDataException(403, "لم يتم حذف أي سجل؛ تحقق من سياسة RLS وشروط البحث.")
            rows
        }
}

data class QueueVisit(
    val reference: String, val name: String, val number: String, val period: String,
    val status: String, val late: Boolean, val skipReason: String, val review: Boolean,
    val date: String, val ended: Boolean, val eligible: Boolean, val blocked: String
)

class SupabaseDataException(val statusCode: Int, message: String) : Exception(message)
