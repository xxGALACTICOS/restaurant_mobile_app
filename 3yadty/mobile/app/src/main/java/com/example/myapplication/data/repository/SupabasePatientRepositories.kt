package com.example.myapplication.data.repository

import com.example.myapplication.core.HoursDisplay
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.example.myapplication.data.remote.SupabaseRuntime
import com.example.myapplication.domain.models.*
import com.example.myapplication.domain.repository.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun periodLabel(id: String) = when (id) {
    "evening" -> "الفترة المسائية"
    "night" -> "الفترة الليلية"
    "morning" -> "الفترة الصباحية"
    else -> HoursDisplay.window(id)
}

private fun Map<String, Any?>.text(key: String) = this[key]?.toString().orEmpty()
private fun Map<String, Any?>.long(key: String) = (this[key] as? Number)?.toLong() ?: this[key]?.toString()?.toLongOrNull() ?: 0L
private fun Map<String, Any?>.double(key: String) = (this[key] as? Number)?.toDouble() ?: this[key]?.toString()?.toDoubleOrNull() ?: 0.0
private fun Map<String, Any?>.bool(key: String, default: Boolean = false) = this[key] as? Boolean ?: default

object SupabasePatientStore {
    val clinics = mutableStateListOf<ClinicSummary>()
    val bookings = mutableStateListOf<PatientBooking>()
    val favorites = mutableStateListOf<Int>()
    val reviews = mutableStateListOf<PatientReview>()
    // Local confirmation cache: the review RPC is authoritative, while direct
    // SELECT on public.reviews may be unavailable to authenticated clients.
    val reviewedReferences = mutableStateListOf<String>()
    val profileName = mutableStateOf("")
    val profilePhone = mutableStateOf("")
    val profileEmail = mutableStateOf("")
    val profileImage = mutableStateOf<String?>(null)

    fun clear() {
        clinics.clear()
        bookings.clear()
        favorites.clear()
        reviews.clear()
        reviewedReferences.clear()
        profileName.value = ""
        profilePhone.value = ""
        profileEmail.value = ""
        profileImage.value = null
    }

    private fun userId() = SupabaseRuntime.store.userId()
        ?: throw IllegalStateException("سجّل الدخول أولاً.")

    suspend fun refreshClinics() = withContext(Dispatchers.IO) {
        val rows = SupabaseDataRepository.clinics()
        suspend fun optionalRows(block: suspend () -> List<Map<String, Any?>>): List<Map<String, Any?>> =
            try {
                block()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
        val settings = optionalRows { SupabaseDataRepository.select("clinic_settings", mapOf("select" to "clinic_id,is_open,temporary_closure,holidays")) }
            .associateBy { it.long("clinic_id") }
        val hours = optionalRows { SupabaseDataRepository.select("working_hours", mapOf("select" to "clinic_id,weekday,enabled,start_time,end_time,pause_start,pause_end")) }
            .groupBy { it.long("clinic_id") }
        val reviewRows = optionalRows { SupabaseDataRepository.select("reviews", mapOf("select" to "clinic_id,rating")) }
        val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Africa/Cairo"))
        val isoToday = String.format(Locale.US, "%tF", calendar)
        val clock = String.format(Locale.US, "%tH:%tM", calendar, calendar)
        val weekday = calendar.get(java.util.Calendar.DAY_OF_WEEK) % 7
        val ratings = reviewRows.groupBy { it.long("clinic_id") }.mapValues { (_, values) ->
            values.map { it.long("rating").toDouble() }.average()
        }
        val mapped = rows.mapNotNull { row ->
            val idLong = row.long("id")
            if (idLong !in 1..Int.MAX_VALUE.toLong()) return@mapNotNull null
            val setting = settings[idLong]
            val todayHours = hours[idLong]?.firstOrNull { it.long("weekday").toInt() == weekday }
            val start = todayHours?.text("start_time")?.take(5).orEmpty()
            val end = todayHours?.text("end_time")?.take(5).orEmpty()
            val from = todayHours?.text("pause_start")?.take(5).orEmpty()
            val until = todayHours?.text("pause_end")?.take(5).orEmpty()
            val holiday = (setting?.get("holidays") as? List<*>)?.contains(isoToday) == true
            val availableToday = setting?.bool("is_open") == true && !setting.bool("temporary_closure") &&
                todayHours?.bool("enabled") == true && !holiday && clock < end &&
                !(until == end && from.isNotEmpty() && clock >= from)
            val openNow = availableToday && clock >= start &&
                !(from.isNotEmpty() && clock >= from && clock < until)


            ClinicSummary(
                id = idLong.toInt(),
                name = row.text("name"),
                doctor = row.text("doctor_name"),
                imagePath = (row["image_path"] as? String)?.takeUnless { it.contains(':') },
                specialty = row.text("specialty"),
                area = row.text("area").ifBlank { row.text("address") },
                price = row.double("price").toInt(),
                waitingMinutes = -1,
                distance = Double.NaN,
                rating = ratings[idLong] ?: 0.0,
                waitingPatients = -1,
                openNow = openNow,
                availableToday = availableToday,
                latitude = row["latitude"]?.toString()?.toDoubleOrNull(),
                longitude = row["longitude"]?.toString()?.toDoubleOrNull()
            )
        }
        clinics.clear()
        clinics.addAll(mapped)
    }

    suspend fun refreshBookings() = withContext(Dispatchers.IO) {
        val rows = SupabaseDataRepository.appointmentsForPatient(userId())
        val mapped = rows.map { row ->
            val status = when (row.text("status").lowercase()) {
                "completed", "complete" -> "Completed"
                "cancelled", "canceled" -> "Cancelled"
                "no_show" -> "NoShow"
                else -> "Upcoming"
            }
            val date = row.text("appointment_date")
            val prettyDate = try {
                val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)
                if (parsed != null) SimpleDateFormat("EEEE dd MMMM", Locale.forLanguageTag("ar-EG")).format(parsed) else date
            } catch (_: Exception) { date }
            PatientBooking(
                reference = row.text("reference"),
                clinicId = row.long("clinic_id").toInt(),
                date = prettyDate,
                period = periodLabel(row.text("period_id")),
                patientName = row.text("patient_name"),
                notes = row.text("notes"),
                queueNumber = row.long("queue_number").toInt(),
                waitingMinutes = -1,
                status = status,
                appointmentId = row.text("id"),
                canCancel = row["checked_in_at"] == null && row["started_at"] == null &&
                    (row.text("status") in listOf("pending", "confirmed") ||
                    (row.text("status") == "skipped" && row.text("skip_reason") == "absent")),
                cancellation = row.cancellationDetails(),
                databaseStatus = row.text("status")
            )
        }
        bookings.clear()
        bookings.addAll(mapped)
    }

    suspend fun refreshFavorites() = withContext(Dispatchers.IO) {
        val rows = SupabaseDataRepository.favorites(userId())
        favorites.clear()
        favorites.addAll(rows.map { it.long("clinic_id").toInt() })
    }

    suspend fun refreshReviews() = withContext(Dispatchers.IO) {
        // Read only columns granted to authenticated; appointment_id is not
        // selectable in the current Supabase schema.
        val rows = SupabaseDataRepository.select(
            "reviews",
            mapOf("select" to "id,clinic_id,rating,comment", "order" to "created_at.desc")
        )
        val mapped = rows.map { row ->
            PatientReview(row.text("id"), row.long("clinic_id").toInt(),
                row.long("rating").toInt(), row.text("comment"))
        }
        reviews.clear()
        reviews.addAll(mapped)
    }

    suspend fun refreshReviewedReferences() = withContext(Dispatchers.IO) {
        val references = SupabaseDataRepository.myReviewedBookings()
        reviewedReferences.clear()
        reviewedReferences.addAll(references)
    }

    suspend fun refreshProfile() = withContext(Dispatchers.IO) {
        val id = userId()
        val row = SupabaseDataRepository.profile(id)
            ?: throw IllegalStateException("لم يتم العثور على ملف المستخدم في profiles.")
        profileName.value = row.text("full_name")
        profilePhone.value = row.text("phone")
        profileImage.value = (row["avatar_path"] as? String)?.takeUnless { it.contains(':') }
        profileEmail.value = SupabaseRuntime.store.email().orEmpty()
    }

    suspend fun refreshAll() {
        val failures = mutableListOf<String>()
        suspend fun refresh(label: String, block: suspend () -> Unit) {
            try {
                block()
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                failures += label + ": " + (error.message ?: "تعذر التحميل")
            }
        }
        refresh("العيادات", ::refreshClinics)
        refresh("الحجوزات", ::refreshBookings)
        refresh("المفضلة", ::refreshFavorites)
        // Reviews are an optional section: some Supabase RLS configurations
        // intentionally restrict direct reads. Keep the rest of the patient
        // dashboard usable when that policy denies the reviews query.
        try {
            refreshReviews()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            reviews.clear()
        }
        try {
            refreshReviewedReferences()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Review submission remains protected by the authoritative RPC.
        }
        refresh("الملف الشخصي", ::refreshProfile)
        if (failures.isNotEmpty()) {
            throw IllegalStateException(failures.joinToString("\n"))
        }
    }
}

object SupabaseClinicRepository : ClinicRepository {
    override val items: List<ClinicSummary> get() = SupabasePatientStore.clinics
}
object SupabaseBookingRepository : BookingRepository {
    override val items: List<PatientBooking> get() = SupabasePatientStore.bookings
    override suspend fun slots(clinicId: Int): List<BookingSlot> {
        val rows = SupabaseDataRepository.patientSlots(clinicId)
        val week = HoursDisplay.patientWeek()
        return rows.filter { it.text("visit_date") in week }.map { row ->
            BookingSlot(row.text("visit_date"), row.text("window_id"),
                row.long("next_number").toInt(), row.long("wait_minutes").toInt())
        }
    }
    override suspend fun create(request: BookingRequest): PatientBooking {
        if (!com.example.myapplication.core.InputValidation.isValidName(request.patientName, 3, 150)) {
            throw IllegalArgumentException("أدخل اسم المريض بشكل صحيح (3 إلى 150 حرفاً).")
        }
        if (!com.example.myapplication.core.InputValidation.isValidIsoDate(request.date)) {
            throw IllegalArgumentException("تاريخ الحجز غير صحيح.")
        }
        if (request.notes.trim().length > 1000) throw IllegalArgumentException("الملاحظات يجب ألا تتجاوز 1000 حرف.")
        val row = SupabaseDataRepository.bookPatientWindow(request)
        val reference = row.text("reference")
        val queue = runCatching { SupabaseDataRepository.bookingQueueInfo(reference) }.getOrNull()
        val booking = PatientBooking(
            reference = reference,
            clinicId = row.long("clinic_id").toInt(),
            date = row.text("appointment_date"),
            period = periodLabel(row.text("period_id")),
            patientName = row.text("patient_name"),
            notes = row.text("notes"),
            queueNumber = row.long("queue_number").toInt(),
            waitingMinutes = (queue?.get("waiting_minutes") as? Number)?.toInt() ?: queue?.get("waiting_minutes")?.toString()?.toIntOrNull() ?: -1,
            status = "Upcoming",
            appointmentId = row.text("id"),
                databaseStatus = row.text("status")
        )
        SupabasePatientStore.bookings.add(0, booking)
        return booking
    }
    override suspend fun cancel(reference: String, reason: String?) {
        SupabaseDataRepository.cancelBooking(reference, reason)
        try {
            SupabasePatientStore.refreshBookings()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { error("تم إلغاء الحجز، حدّث القائمة") }
    }
}
object SupabaseFavoritesRepository : FavoritesRepository {
    override fun contains(id: Int) = id in SupabasePatientStore.favorites
    override suspend fun toggle(id: Int) {
        val userId = SupabaseRuntime.store.userId() ?: throw IllegalStateException("سجّل الدخول أولاً.")
        if (contains(id)) remove(id) else {
            SupabaseDataRepository.addFavorite(userId, id.toLong())
            SupabasePatientStore.favorites.add(id)
        }
    }
    override suspend fun remove(id: Int) {
        val userId = SupabaseRuntime.store.userId() ?: throw IllegalStateException("سجّل الدخول أولاً.")
        SupabaseDataRepository.removeFavorite(userId, id.toLong())
        SupabasePatientStore.favorites.remove(id)
    }
}
object SupabaseReviewsRepository : ReviewsRepository {
    override fun hasReview(reference: String) =
        reference in SupabasePatientStore.reviewedReferences ||
            SupabasePatientStore.reviews.any { it.reference == reference }

    override fun forClinic(id: Int) = SupabasePatientStore.reviews.filter { it.clinicId == id }

    override suspend fun add(reference: String, rating: Int, comment: String): Boolean {
        if (rating !in 1..5 || comment.length > 500) return false
        if (hasReview(reference)) return false

        // The RPC is authoritative. A false result means the appointment
        // already has a review (ON CONFLICT DO NOTHING), not a failed request.
        val inserted = SupabaseDataRepository.submitClinicReview(reference, rating, comment)
        if (reference !in SupabasePatientStore.reviewedReferences) {
            SupabasePatientStore.reviewedReferences.add(reference)
        }
        if (inserted) {
            val booking = SupabasePatientStore.bookings.firstOrNull { it.reference == reference }
            if (booking != null && SupabasePatientStore.reviews.none { it.reference == reference }) {
                SupabasePatientStore.reviews.add(
                    PatientReview(reference, booking.clinicId, rating, comment.trim())
                )
            }
        }
        return true
    }
}
object SupabaseProfileRepository : ProfileRepository {
    override var name: String
        get() = SupabasePatientStore.profileName.value
        set(value) { SupabasePatientStore.profileName.value = value }
    override var phone: String
        get() = SupabasePatientStore.profilePhone.value
        set(value) { SupabasePatientStore.profilePhone.value = value }
    override var email: String
        get() = SupabasePatientStore.profileEmail.value
        set(value) { SupabasePatientStore.profileEmail.value = value }
    override var imageUri: String?
        get() = SupabasePatientStore.profileImage.value
        set(value) { SupabasePatientStore.profileImage.value = value }

    override suspend fun update(name: String, phone: String, email: String, imageUri: String?) {
        val userId = SupabaseRuntime.store.userId() ?: throw IllegalStateException("سجّل الدخول أولاً.")
        if (email.trim() != this.email.trim()) {
            throw IllegalStateException("تغيير البريد الإلكتروني يحتاج مسار تأكيد منفصل من Supabase، ولم يتم تغيير البريد.")
        }
        val old = this.imageUri
        if (imageUri != null && imageUri != old) {
            val path = ProfilePhotos.upload(imageUri, false)
            SupabaseDataRepository.update("profiles", mapOf("id" to "eq.$userId"),
                mapOf("full_name" to name, "phone" to phone, "avatar_path" to path))
            this.imageUri = path
            ProfilePhotos.removeOld(old, false)
        } else SupabaseDataRepository.updateProfile(userId, name, phone)
        this.name = name
        this.phone = phone
    }
}

object SupabaseNotificationRepository : NotificationRepository {
    override suspend fun getNotifications(): List<PatientNotification> {
        val userId = SupabaseRuntime.store.userId() ?: throw IllegalStateException("سجّل الدخول أولاً.")
        return SupabaseDataRepository.notifications(userId).map { row ->
            val kind = when (row.text("kind").lowercase()) {
                "turn_approaching" -> NotificationType.TurnApproaching
                "queue_changed" -> NotificationType.QueueChanged
                "confirmed" -> NotificationType.Confirmed
                "delayed" -> NotificationType.Delayed
                "cancelled", "canceled" -> NotificationType.Cancelled
                else -> NotificationType.Reminder
            }
            PatientNotification(row.text("id"), kind, row.text("title"), row.text("message"),
                row.text("created_at"), row.bool("is_read"))
        }
    }
    override suspend fun markRead(id: String) { SupabaseDataRepository.markNotificationRead(id) }
    override suspend fun markAllRead() {
        val userId = SupabaseRuntime.store.userId() ?: throw IllegalStateException("سجّل الدخول أولاً.")
        SupabaseDataRepository.update("account_notifications", mapOf("recipient_id" to "eq." + userId), mapOf("is_read" to true))
    }
}
