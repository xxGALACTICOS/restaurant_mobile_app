package com.example.myapplication.data.repository
import com.example.myapplication.domain.repository.*

import com.example.myapplication.domain.models.ClinicSummary

object MockClinics : ClinicRepository {
    override val items = listOf(
        ClinicSummary(1, "عيادة النور", "د. أحمد محمد", "أمراض جلدية", "المعادي", 300, 25, 1.2, 4.8, 4, true, true),
        ClinicSummary(2, "عيادة دجلة", "د. سارة حسن", "أمراض جلدية", "دجلة", 250, 15, 2.0, 4.9, 2, true, true),
        ClinicSummary(3, "عيادة الشفاء", "د. خالد منصور", "أمراض جلدية", "مدينة نصر", 350, 45, 4.5, 4.7, 7, true, true),
        ClinicSummary(4, "عيادة الابتسامة", "د. سارة علي", "طب الأسنان", "مدينة نصر", 250, 30, 5.0, 4.5, 3, true, true),
        ClinicSummary(5, "عيادة الأطفال", "د. محمد حسن", "طب الأطفال", "مصر الجديدة", 350, 10, 6.0, 4.6, 1, false, true),
        ClinicSummary(6, "عيادة القلب", "د. علي محمود", "أمراض القلب", "المعادي", 500, 60, 3.0, 4.2, 8, false, false),
        ClinicSummary(7, "عيادة الحياة", "د. منى أحمد", "الباطنة", "المعادي", 200, 15, 2.5, 4.4, 2, true, true)
    )
}
