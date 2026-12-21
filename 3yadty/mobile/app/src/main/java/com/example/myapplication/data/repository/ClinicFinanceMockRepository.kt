package com.example.myapplication.data.repository

import androidx.compose.runtime.mutableStateListOf
import com.example.myapplication.domain.repository.ClinicRemoteDataSource
import com.example.myapplication.domain.repository.SupabaseClinicRemoteDataSource
import java.util.UUID

enum class FinanceTransactionType(val label: String) {
    INCOME("إيراد"), EXPENSE("مصروف")
}

data class ClinicFinancialTransaction(
    val transactionId: String = UUID.randomUUID().toString(),
    val type: FinanceTransactionType,
    val amount: Double,
    val category: String,
    val date: String,
    val paymentMethod: String,
    val description: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val appointmentId: String? = null
)

object ClinicFinanceMockRepository {
    val transactions = mutableStateListOf<ClinicFinancialTransaction>()

    fun clear() {
        transactions.clear()
    }

    suspend fun refreshFromSupabase(source: ClinicRemoteDataSource = SupabaseClinicRemoteDataSource) {
        val clinicId = source.currentClinicId()
        val rows = source.transactions(clinicId)
        val appointmentRows = source.appointmentsForClinic(clinicId)
        val mapped = rows.map { row ->
            val kind = row["type"]?.toString().orEmpty().lowercase()
            ClinicFinancialTransaction(
                transactionId = row["id"]?.toString() ?: UUID.randomUUID().toString(),
                type = if (kind == "income" || kind == "إيراد") FinanceTransactionType.INCOME else FinanceTransactionType.EXPENSE,
                amount = (row["amount"] as? Number)?.toDouble() ?: row["amount"]?.toString()?.toDoubleOrNull() ?: 0.0,
                category = row["category"]?.toString().orEmpty(),
                date = row["transaction_date"]?.toString().orEmpty(),
                paymentMethod = row["payment_method"]?.toString().orEmpty(),
                description = row["description"]?.toString().orEmpty(),
                notes = row["notes"]?.toString().orEmpty(),
                appointmentId = row["appointment_id"]?.toString()
            )
        }

        // Completed appointments contribute their recorded visit price unless a
        // financial transaction is already linked to that appointment.
        val alreadyRecordedAppointmentIds = mapped.mapNotNull { it.appointmentId }.toSet()
        val completedVisitIncome = appointmentRows.mapNotNull { appointment ->
            val appointmentId = appointment["id"]?.toString() ?: return@mapNotNull null
            if (appointmentId in alreadyRecordedAppointmentIds ||
                appointment["status"]?.toString()?.equals("completed", ignoreCase = true) != true
            ) return@mapNotNull null

            val amount = (appointment["visit_price"] as? Number)?.toDouble()
                ?: appointment["visit_price"]?.toString()?.toDoubleOrNull()
                ?: 0.0
            if (amount <= 0.0) return@mapNotNull null

            ClinicFinancialTransaction(
                transactionId = "appointment-$appointmentId",
                type = FinanceTransactionType.INCOME,
                amount = amount,
                category = "كشف",
                date = appointment["appointment_date"]?.toString().orEmpty(),
                paymentMethod = "غير محدد",
                description = "إيراد كشف - " + appointment["patient_name"]?.toString().orEmpty(),
                appointmentId = appointmentId
            )
        }

        transactions.clear()
        transactions.addAll((mapped + completedVisitIncome).sortedByDescending { it.date })
    }

    suspend fun addTransactionRemote(transaction: ClinicFinancialTransaction) {
        val clinicId = SupabaseDataRepository.currentClinicId()
        SupabaseDataRepository.addTransaction(mapOf(
            "clinic_id" to clinicId,
            "type" to if (transaction.type == FinanceTransactionType.INCOME) "income" else "expense",
            "amount" to transaction.amount,
            "category" to transaction.category,
            "transaction_date" to transaction.date,
            "payment_method" to transaction.paymentMethod,
            "description" to transaction.description,
            "notes" to transaction.notes
        ))
        transactions.add(0, transaction)
    }

    fun addTransaction(transaction: ClinicFinancialTransaction) {
        transactions.add(0, transaction)
    }

    fun total(type: FinanceTransactionType): Double =
        transactions.filter { it.type == type }.sumOf { it.amount }

    fun netProfit(): Double =
        total(FinanceTransactionType.INCOME) - total(FinanceTransactionType.EXPENSE)

    fun totalForDate(type: FinanceTransactionType, date: String): Double =
        transactions.filter { it.type == type && it.date == date }.sumOf { it.amount }

    fun totalBetween(type: FinanceTransactionType, startDate: String, endDate: String): Double =
        transactions.filter { it.type == type && it.date >= startDate && it.date <= endDate }.sumOf { it.amount }
}