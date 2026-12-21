package com.example.myapplication.data.repository

import com.example.myapplication.domain.repository.ClinicRemoteDataSource
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.`when`
import org.mockito.junit.MockitoJUnitRunner

@RunWith(MockitoJUnitRunner::class)
class ClinicFinanceMockRepositoryTest {

    @Mock
    private lateinit var source: ClinicRemoteDataSource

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

    @Test
    // MAPS TRANSACTIONS AND VISITS
    fun refresh_mapsRowsAndAddsCompletedVisitIncome() = runTest {
        `when`(source.currentClinicId()).thenReturn(1L)
        `when`(source.transactions(1L)).thenReturn(
            listOf(
                mapOf(
                    "id" to "t1", "type" to "income", "amount" to 200, "category" to "كشف",
                    "transaction_date" to "2026-12-20", "payment_method" to "نقدي",
                    "description" to "desc", "notes" to "n", "appointment_id" to "a-linked"
                ),
                mapOf(
                    "id" to "t2", "type" to "expense", "amount" to "50.5", "category" to "مستلزمات",
                    "transaction_date" to "2026-12-21", "payment_method" to "كارت"
                )
            )
        )
        `when`(source.appointmentsForClinic(1L)).thenReturn(
            listOf(
                mapOf(
                    "id" to "a-linked", "status" to "completed", "visit_price" to 200,
                    "appointment_date" to "2026-12-20", "patient_name" to "أحمد"
                ),
                mapOf(
                    "id" to "a-new", "status" to "completed", "visit_price" to 120,
                    "appointment_date" to "2026-12-21", "patient_name" to "محمود"
                ),
                mapOf(
                    "id" to "a-pending", "status" to "pending", "visit_price" to 100,
                    "appointment_date" to "2026-12-21", "patient_name" to "سارة"
                ),
                mapOf(
                    "id" to "a-zero", "status" to "completed", "visit_price" to 0,
                    "appointment_date" to "2026-12-21", "patient_name" to "خالد"
                )
            )
        )

        ClinicFinanceMockRepository.refreshFromSupabase(source)

        val transactions = ClinicFinanceMockRepository.transactions
        assertEquals(3, transactions.size)
        assertEquals("2026-12-21", transactions.first().date)
        assertEquals("2026-12-20", transactions.last().date)

        val t1 = transactions.first { it.transactionId == "t1" }
        assertEquals(FinanceTransactionType.INCOME, t1.type)
        assertEquals(200.0, t1.amount, 0.0)
        assertEquals("كشف", t1.category)
        assertEquals("a-linked", t1.appointmentId)

        val t2 = transactions.first { it.transactionId == "t2" }
        assertEquals(FinanceTransactionType.EXPENSE, t2.type)
        assertEquals(50.5, t2.amount, 0.0)

        val visitIncome = transactions.first { it.transactionId == "appointment-a-new" }
        assertEquals(FinanceTransactionType.INCOME, visitIncome.type)
        assertEquals(120.0, visitIncome.amount, 0.0)
        assertEquals("كشف", visitIncome.category)
        assertEquals("غير محدد", visitIncome.paymentMethod)
        assertEquals("إيراد كشف - محمود", visitIncome.description)
        assertEquals("a-new", visitIncome.appointmentId)

        assertNull(transactions.firstOrNull { it.transactionId == "appointment-a-pending" })
        assertNull(transactions.firstOrNull { it.transactionId == "appointment-a-zero" })
    }

    @Test
    // CLEARS OLD DATA
    fun refresh_emptyRows_clearsExistingTransactions() = runTest {
        ClinicFinanceMockRepository.transactions.add(
            ClinicFinancialTransaction(
                type = FinanceTransactionType.INCOME, amount = 100.0, category = "قديم",
                date = "2026-12-20", paymentMethod = "نقدي"
            )
        )
        `when`(source.currentClinicId()).thenReturn(1L)
        `when`(source.transactions(1L)).thenReturn(emptyList())
        `when`(source.appointmentsForClinic(1L)).thenReturn(emptyList())

        ClinicFinanceMockRepository.refreshFromSupabase(source)

        assertTrue(ClinicFinanceMockRepository.transactions.isEmpty())
    }
}
