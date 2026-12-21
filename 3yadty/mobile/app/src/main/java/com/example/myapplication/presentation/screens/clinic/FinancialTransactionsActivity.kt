package com.example.myapplication.presentation.screens.clinic

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.ClinicFinanceMockRepository
import com.example.myapplication.data.repository.ClinicFinancialTransaction
import com.example.myapplication.data.repository.FinanceTransactionType
import com.example.myapplication.ui.theme.MyApplicationTheme

private val TransactionsGreen = Color(0xFF0D9488)
private val TransactionsRed = Color(0xFFDC2626)
private val TransactionsBg = Color(0xFFF6F8FC)
private val TransactionsMuted = Color(0xFF64748B)

class FinancialTransactionsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                FinancialTransactionsScreen(onBack = { finish() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinancialTransactionsScreen(onBack: () -> Unit) {
    var loadError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        try {
            ClinicFinanceMockRepository.refreshFromSupabase()
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            loadError = error.message ?: "تعذر تحميل المعاملات المالية."
        } finally {
            loading = false
        }
    }
    var selectedFilter by remember { mutableStateOf("الكل") }
    var searchQuery by remember { mutableStateOf("") }
    val allTransactions = ClinicFinanceMockRepository.transactions
    val filteredTransactions = allTransactions.filter { transaction ->
        val matchesType = when (selectedFilter) {
            "إيرادات" -> transaction.type == FinanceTransactionType.INCOME
            "مصروفات" -> transaction.type == FinanceTransactionType.EXPENSE
            else -> true
        }
        val query = searchQuery.trim()
        val matchesSearch = query.isEmpty() ||
            transaction.description.contains(query, ignoreCase = true) ||
            transaction.category.contains(query, ignoreCase = true) ||
            transaction.paymentMethod.contains(query, ignoreCase = true) ||
            transaction.date.contains(query, ignoreCase = true) ||
            transaction.amount.toString().contains(query)
        matchesType && matchesSearch
    }

    Scaffold(
        containerColor = TransactionsBg,
        topBar = {
            TopAppBar(
                title = { Text("المعاملات المالية", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("رجوع", color = TransactionsGreen) }
                },
                actions = {
                    Text(java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale("ar", "EG")).format(java.util.Date()),
                        modifier = Modifier.padding(end = 16.dp), color = TransactionsGreen,
                        style = MaterialTheme.typography.labelMedium)
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = TransactionsBg)
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            loadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                placeholder = { Text("ابحث عن معاملة...") },
                leadingIcon = { Text("⌕", style = MaterialTheme.typography.headlineSmall, color = TransactionsMuted) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        TextButton(onClick = { searchQuery = "" }) { Text("مسح") }
                    }
                }
            )

            Row(
                Modifier.fillMaxWidth().background(Color(0xFFEFF3F7), RoundedCornerShape(12.dp)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("الكل", "إيرادات", "مصروفات").forEach { filter ->
                    val selected = selectedFilter == filter
                    Surface(
                        modifier = Modifier.weight(1f),
                        onClick = { selectedFilter = filter },
                        shape = RoundedCornerShape(9.dp),
                        color = if (selected) Color.White else Color.Transparent,
                        shadowElevation = if (selected) 1.dp else 0.dp
                    ) {
                        Text(
                            filter, modifier = Modifier.padding(vertical = 10.dp),
                            color = if (selected) TransactionsGreen else TransactionsMuted,
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("كل المعاملات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${filteredTransactions.size} معاملة", color = TransactionsMuted, style = MaterialTheme.typography.labelMedium)
            }

            if (filteredTransactions.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("لا توجد معاملات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("جرّب تغيير البحث أو نوع المعاملة", color = TransactionsMuted)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(filteredTransactions, key = { it.transactionId }) { transaction ->
                        FinancialTransactionCard(transaction)
                    }
                }
            }
        }
    }
}

@Composable
private fun FinancialTransactionCard(transaction: ClinicFinancialTransaction) {
    val isIncome = transaction.type == FinanceTransactionType.INCOME
    val amountColor = if (isIncome) Color(0xFF166534) else Color(0xFF991B1B)
    val iconBackground = if (isIncome) Color(0xFFDCFCE7) else Color(0xFFFEE2E2)
    val sign = if (isIncome) "+" else "-"
    val formattedAmount = java.text.NumberFormat.getNumberInstance(java.util.Locale("ar", "EG"))
        .format(transaction.amount)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.size(42.dp).background(iconBackground, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(if (isIncome) "↓" else "↑", color = amountColor, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    transaction.description.ifBlank { transaction.category },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2
                )
                Text(
                    "${transaction.category} • ${transaction.date} • ${transaction.paymentMethod}",
                    color = TransactionsMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(
                "$sign$formattedAmount ج.م",
                color = amountColor,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
