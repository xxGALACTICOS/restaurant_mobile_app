package com.example.myapplication

import android.app.Application
import com.example.myapplication.data.remote.SupabaseRuntime

class ClinicCareApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SupabaseRuntime.initialize(this)
    }
}
