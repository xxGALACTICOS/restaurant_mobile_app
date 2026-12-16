package com.example.myapplication.presentation.screens.clinic

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.ClinicFinanceMockRepository
import com.example.myapplication.data.repository.ClinicFinancialTransaction
import com.example.myapplication.data.repository.FinanceTransactionType
import com.example.myapplication.ui.theme.MyApplicationTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AddFinancialTransactionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initialType = if (intent.getStringExtra("transaction_type") == "EXPENSE")
            FinanceTransactionType.EXPENSE else FinanceTransactionType.INCOME
        setContent {
            MyApplicationTheme {
                AddFinancialTransactionScreen(
                    initialType = initialType,
                    onBack = { finish() },
                    onSave = { transaction ->
                        ClinicFinanceMockRepository.addTransaction(transaction)
                        Toast.makeText(this, "تم حفظ المعاملة بنجاح", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddFinancialTransactionScreen(
    initialType: FinanceTransactionType,
    onBack: () -> Unit,
    onSave: (ClinicFinancialTransaction) -> Unit
) {
    var type by remember { mutableStateOf(initialType) }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var paymentMethod by remember { mutableStateOf("نقداً") }
    var description by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var categoryExpanded by remember { mutableStateOf(false) }
    var dateError by remember { mutableStateOf<String?>(null) }
    var amountError by remember { mutableStateOf<String?>(null) }
    var categoryError by remember { mutableStateOf<String?>(null) }
    val incomeCategories = listOf("كشف طبي", "إجراء طبي / جلسة", "أخرى")
    val expenseCategories = listOf("مستلزمات طبية", "إيجار ومرافق", "أخرى")
    val categories = if (type == FinanceTransactionType.INCOME) incomeCategories else expenseCategories

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("إضافة معاملة مالية") },
                navigationIcon = { TextButton(onClick = onBack) { Text("رجوع") } }
            )
        },
        bottomBar = {
            Surface(
                modifier = Modifier.navigationBarsPadding(),
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Button(
                    onClick = {
                        val parsedAmount = amount.toDoubleOrNull()
                        amountError = if (parsedAmount == null || parsedAmount <= 0) "أدخل مبلغاً صحيحاً أكبر من صفر" else null
                        categoryError = if (category.isBlank()) "اختر التصنيف" else null
                        dateError = if (date.isBlank()) "أدخل التاريخ" else null
                        if (amountError == null && categoryError == null && dateError == null) {
                            onSave(
                                ClinicFinancialTransaction(
                                    type = type,
                                    amount = parsedAmount!!,
                                    category = category,
                                    date = date,
                                    paymentMethod = paymentMethod,
                                    description = description.trim(),
                                    notes = notes.trim()
                                )
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).height(52.dp),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("حفظ المعاملة") }
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("نوع المعاملة", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(FinanceTransactionType.INCOME, FinanceTransactionType.EXPENSE).forEach { option ->
                    FilterChip(
                        selected = type == option,
                        onClick = {
                            type = option
                            category = ""
                            categoryError = null
                        },
                        label = { Text(if (option == FinanceTransactionType.INCOME) "إيراد (+)" else "مصروف (-)") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            OutlinedTextField(
                value = amount, onValueChange = { amount = it; amountError = null },
                modifier = Modifier.fillMaxWidth(), label = { Text("المبلغ (ج.م)") },
                placeholder = { Text("أدخل المبلغ") }, singleLine = true,
                isError = amountError != null,
                supportingText = amountError?.let { { Text(it) } },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
                )
            )

            ExposedDropdownMenuBox(expanded = categoryExpanded, onExpandedChange = { categoryExpanded = it }) {
                OutlinedTextField(
                    value = category, onValueChange = {}, readOnly = true,
                    modifier = Modifier.fillMaxWidth().menuAnchor(),
                    label = { Text("التصنيف") }, placeholder = { Text("اختر التصنيف") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                    isError = categoryError != null,
                    supportingText = categoryError?.let { { Text(it) } }
                )
                ExposedDropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                    categories.forEach { item ->
                        DropdownMenuItem(text = { Text(item) }, onClick = {
                            category = item
                            categoryExpanded = false
                            categoryError = null
                        })
                    }
                }
            }

            OutlinedTextField(
                value = date, onValueChange = { date = it; dateError = null },
                modifier = Modifier.fillMaxWidth(), label = { Text("التاريخ") },
                placeholder = { Text("YYYY-MM-DD") }, singleLine = true,
                isError = dateError != null,
                supportingText = dateError?.let { { Text(it) } }
            )

            Text("طريقة الدفع", style = MaterialTheme.typography.titleMedium)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("نقداً", "بطاقة بنكية", "محفظة إلكترونية").forEach { method ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = paymentMethod == method, onClick = { paymentMethod = method })
                        Text(method)
                    }
                }
            }

            OutlinedTextField(
                value = description, onValueChange = { description = it },
                modifier = Modifier.fillMaxWidth(), label = { Text("الوصف") },
                placeholder = { Text("اكتب وصف المعاملة") }, singleLine = true
            )
            OutlinedTextField(
                value = notes, onValueChange = { notes = it },
                modifier = Modifier.fillMaxWidth(), label = { Text("ملاحظات (اختياري)") },
                placeholder = { Text("أضف أي تفاصيل إضافية") }, minLines = 3
            )
        }
    }
}
