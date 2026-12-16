package com.example.myapplication.data.repository

import androidx.compose.runtime.mutableStateListOf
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
    val createdAt: Long = System.currentTimeMillis()
)

object ClinicFinanceMockRepository {
    private val sampleDate = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    val transactions = mutableStateListOf(
        ClinicFinancialTransaction(
            type = FinanceTransactionType.INCOME, amount = 3300.0,
            category = "كشف طبي", date = sampleDate,
            paymentMethod = "نقداً", description = "كشوفات اليوم (11 مريض)"
        ),
        ClinicFinancialTransaction(
            type = FinanceTransactionType.EXPENSE, amount = 450.0,
            category = "مستلزمات طبية", date = sampleDate,
            paymentMethod = "نقداً", description = "مستلزمات طبية ومعقمات"
        )
    )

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
