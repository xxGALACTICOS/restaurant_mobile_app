package com.example.myapplication.presentation.navigation

import android.content.Context
import android.net.Uri
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.myapplication.BuildConfig
import com.example.myapplication.data.remote.SupabaseRuntime
import io.flutter.embedding.android.FlutterActivity
import kotlinx.coroutines.launch

/**
 * Builds authenticated Flutter route intents for the AI assistant screens,
 * forwarding the signed-in Supabase JWT, user ID, clinic ID, and Agent API URL.
 */
object AgentFlutterLauncher {
    private fun buildRoute(
        path: String,
        role: String,
        clinicId: Long? = null,
    ): String {
        val builder = Uri.Builder()
            .path(path)
            .appendQueryParameter("role", role)

        val baseUrl = BuildConfig.AGENT_API_URL.trim()
        if (baseUrl.isNotEmpty()) {
            builder.appendQueryParameter("baseUrl", baseUrl)
        }

        val store = runCatching { SupabaseRuntime.store }.getOrNull()
        val userId = store?.userId()?.trim()
        if (!userId.isNullOrEmpty()) {
            builder.appendQueryParameter("userId", userId)
        }

        val token = store?.accessToken()?.trim()
        if (!token.isNullOrEmpty()) {
            builder.appendQueryParameter("token", token)
        }

        if (clinicId != null && clinicId > 0L) {
            builder.appendQueryParameter("clinicId", clinicId.toString())
        }

        return builder.build().toString()
    }

    private fun startPatientAssistant(context: Context) {
        val route = buildRoute(path = "/patient-ai-assistant", role = "patient")
        context.startActivity(
            FlutterActivity.withNewEngine()
                .initialRoute(route)
                .build(context)
        )
    }

    fun launchPatientAssistant(context: Context) {
        if (context is LifecycleOwner) {
            context.lifecycleScope.launch {
                runCatching { SupabaseRuntime.refreshSessionIfNeeded() }
                startPatientAssistant(context)
            }
        } else {
            startPatientAssistant(context)
        }
    }

    fun launchClinicAssistant(context: Context, clinicId: Long? = null, role: String = "clinic") {
        val route = buildRoute(path = "/ai-assistant", role = role, clinicId = clinicId)
        context.startActivity(
            FlutterActivity.withNewEngine()
                .initialRoute(route)
                .build(context)
        )
    }
}
