package com.example.myapplication.fixtures

import com.example.myapplication.domain.models.ClinicSummary
import com.example.myapplication.domain.models.PatientBooking


val demoClinics: List<ClinicSummary> = listOf(
    ClinicSummary(1, "عيادة النور", "د. أحمد محمد", "أمراض جلدية", "المعادي", 300, 25, 1.2, 4.8, 4, true, true, 29.960, 31.255),
    ClinicSummary(2, "عيادة دجلة", "د. سارة حسن", "أمراض جلدية", "دجلة", 250, 15, 2.0, 4.9, 2, true, true, 29.966, 31.275),
    ClinicSummary(3, "عيادة الشفاء", "د. خالد منصور", "أمراض جلدية", "مدينة نصر", 350, 45, 4.5, 4.7, 7, true, true, 30.055, 31.340),
    ClinicSummary(4, "عيادة الابتسامة", "د. سارة علي", "طب الأسنان", "مدينة نصر", 250, 30, 5.0, 4.5, 3, true, true, 30.065, 31.350),
    ClinicSummary(5, "عيادة الأطفال", "د. محمد حسن", "طب الأطفال", "مصر الجديدة", 350, 10, 6.0, 4.6, 1, false, true, 30.090, 31.325),
    ClinicSummary(6, "عيادة القلب", "د. علي محمود", "أمراض القلب", "المعادي", 500, 60, 3.0, 4.2, 8, false, false, 29.975, 31.260),
    ClinicSummary(7, "عيادة الحياة", "د. منى أحمد", "الباطنة", "المعادي", 200, 15, 2.5, 4.4, 2, true, true, 29.955, 31.265)
)

val demoBooking = PatientBooking(
    reference = "DEMO-COMPLETED",
    clinicId = 3,
    date = "زيارة تجريبية سابقة",
    period = "الفترة المسائية",
    patientName = "مريض تجريبي",
    notes = "",
    queueNumber = 1,
    waitingMinutes = 0,
    status = "Completed"
)
