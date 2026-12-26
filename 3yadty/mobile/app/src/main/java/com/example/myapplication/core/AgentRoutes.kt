package com.example.myapplication.core

import android.net.Uri
import com.example.myapplication.BuildConfig

object AgentRoutes {
    fun patient(): String = withApiUrl("/patient-ai-assistant")

    fun clinic(): String = withApiUrl("/ai-assistant")

    private fun withApiUrl(route: String): String {
        val baseUrl = BuildConfig.AGENT_API_URL.trim()
        if (baseUrl.isBlank()) return route

        return Uri.parse(route).buildUpon()
            .appendQueryParameter("baseUrl", baseUrl)
            .build()
            .toString()
    }
}
