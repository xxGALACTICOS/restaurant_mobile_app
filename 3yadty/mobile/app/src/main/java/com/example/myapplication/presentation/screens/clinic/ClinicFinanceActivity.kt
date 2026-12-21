package com.example.myapplication.presentation.screens.clinic

import android.content.Intent
import android.os.Bundle
import android.app.DatePickerDialog
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.ClinicFinanceMockRepository
import com.example.myapplication.data.repository.FinanceTransactionType
import com.example.myapplication.ui.theme.MyApplicationTheme

private val FinanceGreen = Color(0xFF0D9488)
private val FinanceRed = Color(0xFFDC2626)
private val FinanceBg = Color(0xFFF6F8FC)
private val FinanceMuted = Color(0xFF64748B)

class ClinicFinanceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                ClinicFinanceScreen(
                    onDashboard = {
                        startActivity(Intent(this, ClinicDashboardActivity::class.java))
                        finish()
                    },
                    onAppointments = {
                        startActivity(Intent(this, AppointmentManagementActivity::class.java))
                        finish()
                    },
                    onQueue = {
                        startActivity(Intent(this, LiveQueueManagementActivity::class.java))
                        finish()
                    },
                    onAddIncome = {
                        startActivity(Intent(this, AddFinancialTransactionActivity::class.java).putExtra("transaction_type", "INCOME"))
                    },
                    onAddExpense = {
                        startActivity(Intent(this, AddFinancialTransactionActivity::class.java).putExtra("transaction_type", "EXPENSE"))
                    },
                    onTransactions = {
                        startActivity(Intent(this, FinancialTransactionsActivity::class.java))
                    },
                    onMore = { startActivity(Intent(this, ClinicMoreActivity::class.java)); finish() }
                )
            }
        }
    }
}

@Composable
private fun ClinicFinanceScreen(
    onDashboard: () -> Unit,
    onAppointments: () -> Unit,
    onQueue: () -> Unit,
    onAddIncome: () -> Unit,
    onAddExpense: () -> Unit,
    onTransactions: () -> Unit,
    onMore: () -> Unit
) {
    var loadError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        try {
            ClinicFinanceMockRepository.refreshFromSupabase()
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            loadError = error.message ?: "تعذر تحميل البيانات المالية."
        } finally {
            loading = false
        }
    }
    var selectedPeriod by remember { mutableStateOf("الشهر") }
    var customStart by remember { mutableStateOf(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Calendar.getInstance().apply { set(java.util.Calendar.DAY_OF_MONTH, 1) }.time)) }
    var customEnd by remember { mutableStateOf(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    val periods = listOf("اليوم", "الأسبوع", "الشهر", "مخصص")
    val monthLabel = java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale("ar", "EG")).format(java.util.Date())
    fun pickDate(initial: String, onSelected: (String) -> Unit) {
        val parts = initial.split("-")
        val now = java.util.Calendar.getInstance()
        val year = parts.getOrNull(0)?.toIntOrNull() ?: now.get(java.util.Calendar.YEAR)
        val month = (parts.getOrNull(1)?.toIntOrNull() ?: (now.get(java.util.Calendar.MONTH) + 1)) - 1
        val day = parts.getOrNull(2)?.toIntOrNull() ?: now.get(java.util.Calendar.DAY_OF_MONTH)
        DatePickerDialog(context, { _, y, m, d -> onSelected(String.format(java.util.Locale.US, "%04d-%02d-%02d", y, m + 1, d)) }, year, month, day).show()
    }
    val startDate = when (selectedPeriod) {
        "اليوم" -> today
        "الأسبوع" -> java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -6) }.time)
        "الشهر" -> java.text.SimpleDateFormat("yyyy-MM-01", java.util.Locale.US).format(java.util.Date())
        else -> customStart
    }
    val endDate = if (selectedPeriod == "مخصص") customEnd else today
    val financeTransactions = ClinicFinanceMockRepository.transactions
    val filteredTransactions = financeTransactions.filter { it.date >= startDate && it.date <= endDate }
    val income = filteredTransactions.filter { it.type == FinanceTransactionType.INCOME }.sumOf { it.amount }
    val expenses = filteredTransactions.filter { it.type == FinanceTransactionType.EXPENSE }.sumOf { it.amount }
    val moneyFormat = java.text.NumberFormat.getNumberInstance(java.util.Locale("ar", "EG"))
    val values = Triple(moneyFormat.format(income), moneyFormat.format(expenses), moneyFormat.format(income - expenses))
    val weeklyRevenue = (0..3).map { week -> filteredTransactions.filter { it.type == FinanceTransactionType.INCOME && (((it.date.takeLast(2).toIntOrNull() ?: 1) - 1) / 7).coerceIn(0, 3) == week }.sumOf { it.amount } }
    val weeklyExpenses = (0..3).map { week -> filteredTransactions.filter { it.type == FinanceTransactionType.EXPENSE && (((it.date.takeLast(2).toIntOrNull() ?: 1) - 1) / 7).coerceIn(0, 3) == week }.sumOf { it.amount } }
    val chartMax = (weeklyRevenue + weeklyExpenses).maxOrNull()?.coerceAtLeast(1.0) ?: 1.0

    Scaffold(
        containerColor = FinanceBg,
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(selected = false, onClick = onDashboard, icon = { Text("▦") }, label = { Text("الرئيسية") })
                NavigationBarItem(selected = false, onClick = onAppointments, icon = { Text("▤") }, label = { Text("الحجوزات") })
                NavigationBarItem(selected = false, onClick = onQueue, icon = { Text("♟") }, label = { Text("الانتظار") })
                NavigationBarItem(selected = true, onClick = {}, icon = { Text("▣") }, label = { Text("المالية") })
                NavigationBarItem(selected = false, onClick = onMore, icon = { Text("☰") }, label = { Text("المزيد") })
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).background(FinanceBg)
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("الإدارة المالية", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(monthLabel, color = FinanceGreen, style = MaterialTheme.typography.labelMedium)
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            loadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Row(
                Modifier.fillMaxWidth().background(Color(0xFFF1F5F9), RoundedCornerShape(12.dp)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                periods.forEach { period ->
                    val selected = selectedPeriod == period
                    Surface(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            selectedPeriod = period
                            if (period == "مخصص") {
                                pickDate(customStart) { customStart = it
                                    pickDate(customEnd) { customEnd = it }
                                }
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) Color.White else Color.Transparent,
                        shadowElevation = if (selected) 1.dp else 0.dp
                    ) {
                        Text(period, modifier = Modifier.padding(vertical = 9.dp), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) Color(0xFF0F172A) else FinanceMuted)
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FinanceSummaryCard("الإيرادات", values.first, Color(0xFF166534), Modifier.weight(1f))
                FinanceSummaryCard("المصروفات", values.second, Color(0xFF991B1B), Modifier.weight(1f))
                FinanceSummaryCard("صافي الربح", values.third, Color(0xFF0F766E), Modifier.weight(1f), true)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FinanceAction("＋", "إضافة إيراد", Color(0xFFDCFCE7), Color(0xFF166534), Modifier.weight(1f), onAddIncome)
                FinanceAction("－", "إضافة مصروف", Color(0xFFFEE2E2), Color(0xFF991B1B), Modifier.weight(1f), onAddExpense)
                FinanceAction("▤", "المعاملات", Color.White, Color(0xFF0F172A), Modifier.weight(1f), onTransactions, true)
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("الإيرادات مقابل المصروفات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        FinanceLegend(FinanceGreen, "إيراد")
                        FinanceLegend(FinanceRed, "مصروف")
                    }
                    val revenueBars = weeklyRevenue.map { (it / chartMax * 100).toInt() }
                    val expenseBars = weeklyExpenses.map { (it / chartMax * 100).toInt() }
                    Row(Modifier.fillMaxWidth().height(126.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                        revenueBars.indices.forEach { index ->
                            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                                    Box(Modifier.width(13.dp).height((revenueBars[index] * 1.05f).dp).background(FinanceGreen, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                                    Spacer(Modifier.width(4.dp))
                                    Box(Modifier.width(13.dp).height((expenseBars[index] * 1.05f).dp).background(FinanceRed, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        listOf("أسبوع 1", "أسبوع 2", "أسبوع 3", "أسبوع 4").forEach {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = FinanceMuted)
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("أحدث المعاملات المالية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (filteredTransactions.isEmpty()) {
                        Text("لا توجد معاملات خلال الفترة المحددة", color = FinanceMuted, style = MaterialTheme.typography.bodySmall)
                    } else {
                        filteredTransactions.take(3).forEachIndexed { index, transaction ->
                            if (index > 0) HorizontalDivider(color = Color(0xFFE2E8F0))
                            val isIncome = transaction.type == FinanceTransactionType.INCOME
                            val dateLabel = transaction.date.split("-").reversed().joinToString("/") + " • " + transaction.paymentMethod
                            val sign = if (isIncome) "+" else "-"
                            FinanceTransactionRow(
                                transaction.description.ifBlank { transaction.category }, dateLabel,
                                "$sign${moneyFormat.format(transaction.amount)} ج.م",
                                if (isIncome) Color(0xFF166534) else Color(0xFF991B1B)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinanceSummaryCard(title: String, amount: String, amountColor: Color, modifier: Modifier, highlighted: Boolean = false) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = if (highlighted) Color(0xFFCCFBF1) else Color.White),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (highlighted) FinanceGreen else Color(0xFFE2E8F0))
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 13.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, color = if (highlighted) Color(0xFF0F766E) else Color(0xFF0F172A))
            Text(amount, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = amountColor, textAlign = TextAlign.Center, maxLines = 1)
            Text("ج.م", style = MaterialTheme.typography.labelSmall, color = FinanceMuted)
        }
    }
}

@Composable
private fun FinanceAction(symbol: String, title: String, background: Color, foreground: Color, modifier: Modifier, onClick: () -> Unit, outlined: Boolean = false) {
    Surface(
        modifier = modifier.height(58.dp),
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = background,
        border = if (outlined) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFCBD5E1)) else null
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(symbol, color = foreground, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(4.dp))
            Text(title, color = foreground, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

@Composable
private fun FinanceLegend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(8.dp).background(color, RoundedCornerShape(50)))
        Text(label, style = MaterialTheme.typography.labelSmall, color = FinanceMuted)
    }
}

@Composable
private fun FinanceTransactionRow(title: String, subtitle: String, amount: String, amountColor: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = FinanceMuted)
        }
        Text(amount, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = amountColor)
    }
}
