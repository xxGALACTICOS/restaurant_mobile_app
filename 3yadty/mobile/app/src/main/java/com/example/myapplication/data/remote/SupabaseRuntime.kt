package com.example.myapplication.data.remote

import android.content.Context
import com.example.myapplication.BuildConfig
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

object SupabaseRuntime {
    @Volatile private var initialized = false
    private val refreshMutex = Mutex()
    lateinit var api: SupabaseApi
        private set
    lateinit var store: SessionStore
        private set

    @Synchronized
    fun initialize(context: Context) {
        if (initialized) return
        require(BuildConfig.SUPABASE_URL.startsWith("https://")) {
            "Supabase URL is missing. Add supabase.url to mobile/app/local.properties."
        }
        require(BuildConfig.SUPABASE_PUBLISHABLE_KEY.isNotBlank()) {
            "Supabase publishable key is missing. Add supabase.publishableKey to mobile/app/local.properties."
        }
        com.example.myapplication.data.repository.ProfilePhotos.resolver = context.applicationContext.contentResolver
        store = SessionStore(context.applicationContext)
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val original = chain.request()
            val path = original.url.encodedPath
            val isUnauthEndpoint = path.endsWith("/auth/v1/token") ||
                path.endsWith("/auth/v1/signup") ||
                path.endsWith("/auth/v1/recover")
            val request = original.newBuilder()
                .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                .header("Accept", if (path.startsWith("/storage/")) "*/*" else "application/json")
            if (!isUnauthEndpoint) {
                store.accessToken()?.takeIf { it.isNotBlank() }?.let {
                    request.header("Authorization", "Bearer $it")
                }
            }
            chain.proceed(request.build())
        }).build()
        api = Retrofit.Builder()
            .baseUrl(BuildConfig.SUPABASE_URL.trimEnd('/') + "/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build().create(SupabaseApi::class.java)
        initialized = true
    }

    suspend fun refreshSessionIfNeeded() {
        if (!::store.isInitialized || !store.isExpired()) return
        refreshMutex.withLock {
            if (!store.isExpired()) return
            val refreshToken = store.refreshToken()
            if (refreshToken.isNullOrBlank()) {
                store.clear()
                return
            }
            val response = api.refresh(mapOf("refresh_token" to refreshToken))
            if (!response.isSuccessful) {
                store.clear()
                throw IllegalStateException("انتهت جلسة الدخول. سجّل الدخول مرة أخرى.")
            }
            val auth = response.body() ?: run {
                store.clear()
                throw IllegalStateException("تعذر تجديد جلسة الدخول.")
            }
            val token = auth.accessToken ?: run {
                store.clear()
                throw IllegalStateException("تعذر تجديد جلسة الدخول.")
            }
            store.save(
                token,
                auth.refreshToken ?: refreshToken,
                auth.user?.id ?: store.userId(),
                auth.user?.email ?: store.email(),
                auth.expiresIn
            )
        }
    }
}
class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("supabase_session", Context.MODE_PRIVATE)
    fun accessToken(): String? = prefs.getString("access_token", null)
    fun refreshToken(): String? = prefs.getString("refresh_token", null)
    fun userId(): String? = prefs.getString("user_id", null)
    fun email(): String? = prefs.getString("email", null)
    fun isExpired(): Boolean {
        val expiresAt = prefs.getLong("expires_at", 0L)
        return expiresAt > 0L && expiresAt <= System.currentTimeMillis() + 60_000L
    }
    fun save(accessToken: String?, refreshToken: String?, userId: String? = null, email: String? = null, expiresIn: Long? = null) {
        prefs.edit()
            .putString("access_token", accessToken)
            .putString("refresh_token", refreshToken)
            .apply {
                if (userId != null) putString("user_id", userId)
                if (email != null) putString("email", email)
                if (expiresIn != null) {
                    putLong("expires_at", System.currentTimeMillis() + expiresIn * 1000L)
                } else {
                    remove("expires_at")
                }
            }
            .apply()
    }
    fun clear() { prefs.edit().clear().apply() }
}
