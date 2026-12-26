package com.example.myapplication.data.repository

import com.example.myapplication.data.remote.SupabaseRuntime
import com.example.myapplication.domain.repository.AccountRole
import com.example.myapplication.domain.repository.AuthRepository
import com.example.myapplication.domain.repository.AuthSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SupabaseAuthRepository : AuthRepository {
    override suspend fun login(identifier: String, password: String): AuthSession = withContext(Dispatchers.IO) {
        val email = identifier.trim().lowercase()
        if (!com.example.myapplication.core.InputValidation.isValidEmail(email)) {
            throw IllegalArgumentException("أدخل البريد الإلكتروني المرتبط بحساب Supabase بشكل صحيح.")
        }
        val response = SupabaseRuntime.api.signIn(mapOf("email" to email, "password" to password))
        if (!response.isSuccessful) throw IllegalStateException(readableError(response.code(), response.errorBody()?.string()))
        val auth = response.body() ?: throw IllegalStateException("استجابة تسجيل الدخول غير مكتملة")
        val user = auth.user ?: throw IllegalStateException("لم يرجع الخادم بيانات المستخدم")
        val accessToken = auth.accessToken ?: throw IllegalStateException("لم يتم إنشاء جلسة دخول")
        SupabaseRuntime.store.save(accessToken, auth.refreshToken, user.id, user.email, auth.expiresIn)

        try {
            val profileResponse = SupabaseRuntime.api.getProfile("eq." + user.id)
            if (!profileResponse.isSuccessful) throw IllegalStateException(readableError(profileResponse.code(), profileResponse.errorBody()?.string()))
            var profile = profileResponse.body()?.firstOrNull()
            if (profile == null) {
                val metadata = user.userMetadata.orEmpty()
                val role = metadata["role"]?.toString()
                    ?: throw IllegalStateException("الحساب لا يحتوي على دور مستخدم في profiles")
                val fullName = metadata["full_name"]?.toString().orEmpty()
                val phone = user.phone ?: metadata["phone"]?.toString().orEmpty()
                if (fullName.isBlank() || phone.isBlank()) {
                    throw IllegalStateException("بيانات الملف الشخصي غير مكتملة. تواصل مع إدارة التطبيق.")
                }
                val create = SupabaseRuntime.api.createProfile(mapOf(
                    "id" to user.id, "role" to role, "full_name" to fullName, "phone" to phone
                ))
                if (!create.isSuccessful) throw IllegalStateException(readableError(create.code(), create.errorBody()?.string()))
                profile = SupabaseRuntime.api.getProfile("eq." + user.id).body()?.firstOrNull()
            }
            val roleValue = profile?.role ?: user.userMetadata?.get("role")?.toString()
                ?: throw IllegalStateException("الحساب لا يحتوي على دور مستخدم في profiles")
            val role = when (roleValue.lowercase()) {
                "patient" -> AccountRole.Patient
                "clinic" -> AccountRole.Clinic
                else -> throw IllegalStateException("نوع الحساب غير مدعوم: " + roleValue)
            }
            if (role == AccountRole.Clinic) ensureClinicForUser(user.id, user.userMetadata.orEmpty())
            AuthSession(role, accessToken, user.id)
        } catch (error: Exception) {
            SupabaseRuntime.store.clear()
            throw error
        }
    }

    override suspend fun registerPatient(name: String, phone: String, email: String, password: String): String =
        registerAccount(name, phone, email, password, "patient")

    override suspend fun registerClinic(
        clinicName: String,
        doctorName: String,
        specialty: String,
        phone: String,
        email: String,
        address: String,
        price: Double,
        latitude: Double?,
        longitude: Double?,
        password: String,
        imageUri: String?
    ): String = withContext(Dispatchers.IO) {
        val response = SupabaseRuntime.api.signUp(com.google.gson.Gson().toJsonTree(mapOf(
            "email" to email.trim(),
            "password" to password,
            "data" to mapOf(
                "role" to "clinic", "full_name" to doctorName.trim(), "phone" to phone.trim(),
                "clinic_name" to clinicName.trim(), "doctor_name" to doctorName.trim(),
                "specialty" to specialty.trim(), "address" to address.trim(),
                "price" to price, "latitude" to latitude, "longitude" to longitude
            )
        )))
        if (!response.isSuccessful) throw IllegalStateException(readableError(response.code(), response.errorBody()?.string()))
        val auth = response.body() ?: throw IllegalStateException("استجابة إنشاء الحساب غير مكتملة")
        val user = auth.user ?: throw IllegalStateException("لم يرجع الخادم بيانات الحساب")
        val token = auth.accessToken
        if (token.isNullOrBlank()) {
            return@withContext "تم إنشاء حساب الدخول. أكّد البريد الإلكتروني أولاً، ثم سجّل الدخول لإكمال تسجيل العيادة." +
                if (imageUri != null) " ارفع الصورة من إعدادات العيادة بعد تسجيل الدخول." else ""
        }
        SupabaseRuntime.store.save(token, auth.refreshToken, user.id, user.email, auth.expiresIn)
        try {
            ensureProfile(user.id, "clinic", doctorName, phone)
            ensureClinicForUser(user.id, mapOf(
                "clinic_name" to clinicName, "doctor_name" to doctorName, "specialty" to specialty,
                "phone" to phone, "address" to address, "price" to price,
                "latitude" to latitude, "longitude" to longitude
            ))
            val photoMessage = if (imageUri == null) "" else try {
                val id = SupabaseDataRepository.currentClinicId()
                val path = ProfilePhotos.upload(imageUri, true)
                SupabaseDataRepository.update("clinics", mapOf("id" to "eq.$id"), mapOf("image_path" to path))
                " تم حفظ الصورة."
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                " تعذر رفع الصورة، أعد اختيارها من إعدادات العيادة."
            }
            SupabaseRuntime.store.clear()
            "تم إنشاء حساب العيادة بنجاح." + photoMessage
        } catch (error: Exception) {
            SupabaseRuntime.store.clear()
            throw error
        }
    }

    private suspend fun registerAccount(
        name: String, phone: String, email: String, password: String, role: String
    ): String = withContext(Dispatchers.IO) {
        val response = SupabaseRuntime.api.signUp(com.google.gson.Gson().toJsonTree(mapOf(
            "email" to email.trim(),
            "password" to password,
            "data" to mapOf("role" to role, "full_name" to name.trim(), "phone" to phone.trim())
        )))
        if (!response.isSuccessful) throw IllegalStateException(readableError(response.code(), response.errorBody()?.string()))
        val auth = response.body() ?: throw IllegalStateException("استجابة إنشاء الحساب غير مكتملة")
        val user = auth.user ?: throw IllegalStateException("لم يرجع الخادم بيانات الحساب")
        if (auth.accessToken.isNullOrBlank()) {
            return@withContext "تم إنشاء الحساب. راجع بريدك لتأكيده، ثم سجّل الدخول."
        }
        SupabaseRuntime.store.save(auth.accessToken, auth.refreshToken, user.id, user.email, auth.expiresIn)
        try {
            ensureProfile(user.id, role, name, phone)
        } catch (error: Exception) {
            SupabaseRuntime.store.clear()
            throw error
        }
        SupabaseRuntime.store.clear()
        "تم إنشاء حساب المريض بنجاح."
    }

    private suspend fun ensureClinicForUser(userId: String, metadata: Map<String, Any?>) {
        val existing = SupabaseRuntime.api.selectRows("clinics", mapOf(
            "owner_id" to "eq." + userId, "select" to "id", "limit" to "1"
        ))
        if (!existing.isSuccessful) throw IllegalStateException(readableError(existing.code(), existing.errorBody()?.string()))
        val clinicId = existing.body()?.firstOrNull()?.get("id")
        if (clinicId != null) {
            val idValue = (clinicId as? Number)?.toLong() ?: clinicId.toString().toLongOrNull()
                ?: throw IllegalStateException("معرّف العيادة غير صالح.")
            if (SupabaseDataRepository.clinicSettings(idValue) == null) {
                val settings = SupabaseRuntime.api.insertRows("clinic_settings", listOf(mapOf(
                    "clinic_id" to idValue, "is_open" to true, "temporary_closure" to false,
                    "daily_limit" to 25, "average_visit_minutes" to 10
                )))
                if (!settings.isSuccessful) throw IllegalStateException(readableError(settings.code(), settings.errorBody()?.string()))
            }
            return
        }

        val name = metadata["clinic_name"]?.toString().orEmpty()
        val doctor = metadata["doctor_name"]?.toString().orEmpty().ifBlank { metadata["full_name"]?.toString().orEmpty() }
        val specialty = metadata["specialty"]?.toString().orEmpty()
        val phone = metadata["phone"]?.toString().orEmpty()
        val address = metadata["address"]?.toString().orEmpty()
        val price = metadata["price"]?.toString()?.toDoubleOrNull()
        if (name.isBlank() || doctor.isBlank() || specialty.isBlank() || phone.isBlank() || address.isBlank() || price == null) {
            throw IllegalStateException("بيانات العيادة غير مكتملة. أعد التسجيل أو تواصل مع الدعم.")
        }
        // clinics.id is GENERATED ALWAYS AS IDENTITY in the current Supabase schema.
        // Let PostgreSQL allocate it and use the returned id for clinic_settings.
        val created = SupabaseRuntime.api.insertRows("clinics", listOf(mapOf(
            "owner_id" to userId, "name" to name, "doctor_name" to doctor, "specialty" to specialty,
            "phone" to phone, "address" to address, "area" to "", "price" to price,
            "latitude" to metadata["latitude"], "longitude" to metadata["longitude"]
        )))
        if (!created.isSuccessful) throw IllegalStateException(readableError(created.code(), created.errorBody()?.string()))
        val createdClinic = created.body()?.firstOrNull()
            ?: throw IllegalStateException("Supabase لم يرجع بيانات العيادة بعد إنشائها.")
        val newClinicId = (createdClinic["id"] as? Number)?.toLong()
            ?: createdClinic["id"]?.toString()?.toLongOrNull()
            ?: throw IllegalStateException("Supabase لم يرجع رقم العيادة بعد إنشائها.")
        val settings = SupabaseRuntime.api.insertRows("clinic_settings", listOf(mapOf(
            "clinic_id" to newClinicId, "is_open" to true, "temporary_closure" to false,
            "daily_limit" to 25, "average_visit_minutes" to 10
        )))
        if (!settings.isSuccessful) throw IllegalStateException(readableError(settings.code(), settings.errorBody()?.string()))

    }

    private suspend fun ensureProfile(userId: String, role: String, name: String, phone: String) {
        val existing = SupabaseRuntime.api.getProfile("eq." + userId)
        if (!existing.isSuccessful) throw IllegalStateException(readableError(existing.code(), existing.errorBody()?.string()))
        if (existing.body().isNullOrEmpty()) {
            val create = SupabaseRuntime.api.createProfile(mapOf(
                "id" to userId, "role" to role, "full_name" to name.trim(), "phone" to phone.trim()
            ))
            if (!create.isSuccessful) throw IllegalStateException(readableError(create.code(), create.errorBody()?.string()))
        }
    }

    suspend fun restoreSession(): AuthSession? = withContext(Dispatchers.IO) {
        if (SupabaseRuntime.store.accessToken().isNullOrBlank()) return@withContext null
        try {
            SupabaseRuntime.refreshSessionIfNeeded()
            val userId = SupabaseRuntime.store.userId() ?: return@withContext null
            val response = SupabaseRuntime.api.getProfile("eq." + userId)
            if (response.code() in listOf(401, 403)) {
                clearLocalSession()
                return@withContext null
            }
            if (!response.isSuccessful) {
                // Transient server error — keep saved session rather than forcing logout.
                return@withContext null
            }
            val profile = response.body()?.firstOrNull() ?: run {
                clearLocalSession()
                return@withContext null
            }
            val role = when (profile.role.lowercase()) {
                "patient" -> AccountRole.Patient
                "clinic" -> AccountRole.Clinic
                else -> {
                    clearLocalSession()
                    return@withContext null
                }
            }
            AuthSession(role, SupabaseRuntime.store.accessToken(), userId)
        } catch (_: java.io.IOException) {
            // Network/offline failure — preserve saved tokens for when connectivity returns.
            null
        } catch (_: Exception) {
            clearLocalSession()
            null
        }
    }

    override suspend fun sendPasswordRecovery(email: String) = withContext(Dispatchers.IO) {
        val response = SupabaseRuntime.api.recover(mapOf("email" to email.trim()))
        if (!response.isSuccessful) throw IllegalStateException(readableError(response.code(), response.errorBody()?.string()))
    }

    fun clearLocalSession() {
        runCatching { SupabaseRuntime.store.clear() }
        SupabasePatientStore.clear()
        ClinicAppointmentsMockRepository.clear()
        ClinicFinanceMockRepository.clear()
        ClinicPatientsMockRepository.clear()
    }

    suspend fun signOut() = withContext(Dispatchers.IO) { clearLocalSession() }

    private fun readableError(code: Int, body: String?): String {
        val details = body.orEmpty()
        return when {
            details.contains("Email not confirmed", true) -> "يجب تأكيد البريد الإلكتروني أولاً"
            details.contains("row-level security", true) || details.contains("42501", true) ->
                "العملية مرفوضة بواسطة سياسات RLS الحالية في Supabase."
            details.contains("null value in column", true) ->
                "قاعدة البيانات تطلب قيمة إلزامية لا يتم توليدها تلقائياً. راجع إعداد العمود."
            details.contains("Invalid login", true) -> "البريد أو كلمة المرور غير صحيحة"
            code == 401 || code == 403 -> "الطلب مرفوض. تحقق من صلاحيات الحساب وسياسات RLS."
            code == 409 || code == 422 -> "الحساب أو البيانات مسجلة بالفعل أو غير مقبولة"
            code == 400 -> "Supabase رفض البيانات المرسلة: " + details.take(200)
            else -> "فشل الاتصال بـ Supabase (" + code + "): " + details.take(240)
        }
    }
}
