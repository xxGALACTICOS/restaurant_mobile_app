package com.example.myapplication.data.repository

import android.content.Context

object ClinicStatusMockRepository {
    fun isOpen(context: Context): Boolean {
        val settings = context.getSharedPreferences("clinic_settings_mock", Context.MODE_PRIVATE)
        val workingHours = context.getSharedPreferences("clinic_working_hours_mock", Context.MODE_PRIVATE)
        return settings.getBoolean("is_open", true) &&
            !workingHours.getBoolean("temporary_closure", false)
    }
}
