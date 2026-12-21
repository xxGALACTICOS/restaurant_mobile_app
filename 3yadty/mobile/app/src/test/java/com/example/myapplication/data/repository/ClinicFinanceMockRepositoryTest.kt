package com.example.myapplication.data.repository

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class ClinicFinanceMockRepositoryTest {

    @Before
    fun setUp() {
        ClinicFinanceMockRepository.transactions.clear()
    }

    @After
    fun tearDown() {
        ClinicFinanceMockRepository.transactions.clear()
    }

    @Test
    fun addTransaction_addsTransactionToRepository() {
        val transaction = transaction(
            type = FinanceTransactionType.INCOME,
            amount = 500.0
        )

        ClinicFinanceMockRepository.addTransaction(transaction)

        assertEquals(1, ClinicFinanceMockRepository.transactions.size)
        assertEquals(transaction, ClinicFinanceMockRepository.transactions.first())
    }

    @Test
    fun total_returnsSumOfTransactionsOfRequestedType() {
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.INCOME, 500.0)
        )
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.INCOME, 250.0)
        )
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.EXPENSE, 100.0)
        )

        assertEquals(
            750.0,
            ClinicFinanceMockRepository.total(FinanceTransactionType.INCOME),
            0.001
        )
        assertEquals(
            100.0,
            ClinicFinanceMockRepository.total(FinanceTransactionType.EXPENSE),
            0.001
        )
    }

    @Test
    fun netProfit_returnsIncomeMinusExpenses() {
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.INCOME, 1000.0)
        )
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.EXPENSE, 350.0)
        )

        assertEquals(650.0, ClinicFinanceMockRepository.netProfit(), 0.001)
    }

    @Test
    fun totalForDate_onlyIncludesTransactionsOnRequestedDateAndType() {
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.INCOME, 300.0, date = "2026-12-20")
        )
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.INCOME, 200.0, date = "2026-12-20")
        )
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.INCOME, 900.0, date = "2026-12-21")
        )
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.EXPENSE, 50.0, date = "2026-12-20")
        )

        assertEquals(
            500.0,
            ClinicFinanceMockRepository.totalForDate(
                FinanceTransactionType.INCOME,
                "2026-12-20"
            ),
            0.001
        )
    }

    @Test
    fun totalBetween_includesTransactionsOnBothBoundaryDates() {
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.INCOME, 100.0, date = "2026-12-01")
        )
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.INCOME, 200.0, date = "2026-12-10")
        )
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.INCOME, 300.0, date = "2026-12-20")
        )
        ClinicFinanceMockRepository.addTransaction(
            transaction(FinanceTransactionType.INCOME, 400.0, date = "2026-12-21")
        )

        assertEquals(
            600.0,
            ClinicFinanceMockRepository.totalBetween(
                FinanceTransactionType.INCOME,
                "2026-12-01",
                "2026-12-20"
            ),
            0.001
        )
    }

    @Test
    fun total_returnsZeroWhenRepositoryIsEmpty() {
        assertEquals(
            0.0,
            ClinicFinanceMockRepository.total(FinanceTransactionType.INCOME),
            0.001
        )
        assertEquals(0.0, ClinicFinanceMockRepository.netProfit(), 0.001)
    }

    private fun transaction(
        type: FinanceTransactionType,
        amount: Double,
        date: String = "2026-12-20"
    ) = ClinicFinancialTransaction(
        type = type,
        amount = amount,
        category = "Test",
        date = date,
        paymentMethod = "Cash"
    )
}
